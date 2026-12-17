package com.cameratest.multicam;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Surface;

import com.cameratest.core.AggregateBandwidth;
import com.cameratest.core.AppConfig;
import com.cameratest.core.BandwidthCalculator;
import com.cameratest.core.BandwidthSample;
import com.cameratest.core.CapabilitySet;
import com.cameratest.core.ChannelConfig;
import com.cameratest.core.DefaultModeSelector;
import com.cameratest.core.DeviceBinding;
import com.cameratest.core.DeviceIdentity;
import com.cameratest.core.DeviceInfo;
import com.cameratest.core.Format;
import com.cameratest.core.MemoryBudget;
import com.cameratest.core.LinkReference;
import com.cameratest.core.VideoMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Coordinates independent channels. All mutable runtime state is confined to the main thread. */
public final class CameraController implements UsbDeviceRepository.Listener {
    public interface Listener {
        void onChannelChanged(int channelId);
        void onConfigChanged(AppConfig config);
        void onSummary(String summary);
        Surface getSurface(int channelId);
    }

    private static final long PER_CHANNEL_BUDGET = 80L * 1024 * 1024;
    private static final long TOTAL_BUDGET = 192L * 1024 * 1024;

    private final UsbDeviceRepository repository;
    private final CameraBackend backend;
    private final ConfigStore configStore;
    private final TestLog log;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService workers = Executors.newFixedThreadPool(6);
    private final Map<Integer, RuntimeChannel> channels = new HashMap<Integer, RuntimeChannel>();
    private final Set<Integer> statsInFlight = new HashSet<Integer>();
    private AppConfig config;
    private boolean started;
    private boolean destroyed;
    private boolean manualStartRequired;
    private long lastDetachMs;
    private int detachBatch;
    private int memoryTicker;

    private final Runnable statsTask = new Runnable() {
        @Override public void run() {
            if (!started || destroyed) return;
            sampleStats();
            main.postDelayed(this, 1000);
        }
    };

    public CameraController(UsbDeviceRepository repository, CameraBackend backend,
                            ConfigStore configStore, TestLog log, Listener listener) {
        this.repository = repository;
        this.backend = backend;
        this.configStore = configStore;
        this.log = log;
        this.listener = listener;
        config = configStore.load();
        rebuildRuntimes();
        if (configStore.getLastLoadError() != null) log.event(null, "CONFIG", configStore.getLastLoadError());
    }

    public AppConfig getConfig() { return config; }
    public ChannelState getState(int id) { return require(id).state; }
    public DeviceInfo getDevice(int id) { return require(id).device; }
    public CapabilitySet getCapabilities(int id) { return require(id).capabilities; }
    public VideoMode getMode(int id) { return require(id).mode; }
    public String getError(int id) { return require(id).error; }
    public CameraBackend.Stats getStats(int id) { return require(id).stats; }

    public void start() {
        if (started || destroyed) return;
        started = true;
        repository.start();
        main.post(statsTask);
    }

    public void setChannelCount(int count) {
        if (count < 1 || count > 6) return;
        if (count == config.getChannelCount()) return;
        for (int id = count + 1; id <= config.getChannelCount(); id++) stopInternal(id, "减少路数", false);
        List<ChannelConfig> updated = new ArrayList<ChannelConfig>(count);
        for (int id = 1; id <= count; id++) {
            RuntimeChannel old = channels.get(id);
            updated.add(new ChannelConfig(id, old == null ? null : old.binding,
                    old == null ? null : persistableMode(old.binding, old.mode), old == null || old.autoStart));
        }
        config = new AppConfig(1, config.getRevision(), count, updated, config.getLinkReference(), config.isLoggingEnabled());
        for (int id = count + 1; id <= 6; id++) channels.remove(id);
        rebuildRuntimes();
        saveConfig();
        listener.onConfigChanged(config);
        onDevicesChanged(repository.currentDevices());
    }

    public void assignDevice(int channelId, String attachmentKey) {
        RuntimeChannel runtime = require(channelId);
        DeviceInfo device = repository.find(attachmentKey);
        if (device == null) { setError(runtime, "E_DEVICE_NOT_FOUND", "设备已断开，请重新扫描"); return; }
        closeSession(runtime, "切换设备");
        runtime.operation++;
        runtime.device = device;
        runtime.binding = stableBinding(device);
        runtime.capabilities = null;
        runtime.mode = null;
        runtime.stats = null;
        runtime.error = null;
        runtime.autoStart = true;
        runtime.permissionRequested = false;
        runtime.state = ChannelState.READY;
        updateConfig(runtime);
        prepareChannel(channelId);
    }

    public void applyMode(int channelId, VideoMode selected) {
        RuntimeChannel runtime = require(channelId);
        if (runtime.capabilities == null || findMatchingMode(runtime.capabilities, selected) == null) {
            setError(runtime, "E_MODE_UNSUPPORTED", "所选模式不在当前摄像头真实能力列表中");
            return;
        }
        runtime.mode = findMatchingMode(runtime.capabilities, selected);
        runtime.error = null;
        runtime.autoStart = true;
        updateConfig(runtime);
        closeSession(runtime, "切换格式/分辨率/帧率");
        runtime.operation++;
        listener.onChannelChanged(channelId);
        startChannel(channelId);
    }

    public void retry(int channelId) {
        RuntimeChannel runtime = require(channelId);
        runtime.autoStart = true;
        runtime.error = null;
        runtime.permissionRequested = false;
        runtime.state = runtime.device == null ? ChannelState.NO_DEVICE : ChannelState.READY;
        manualStartRequired = false;
        prepareChannel(channelId);
    }

    public void stop(int channelId) {
        RuntimeChannel runtime = require(channelId);
        runtime.autoStart = false;
        updateConfig(runtime);
        stopInternal(channelId, "用户停止", false);
    }

    public void startAll() {
        manualStartRequired = false;
        for (int id = 1; id <= config.getChannelCount(); id++) {
            RuntimeChannel runtime = require(id);
            runtime.autoStart = true;
            runtime.error = null;
            prepareChannel(id);
        }
        saveConfig();
        log.event(null, "START_ALL", "channels=" + config.getChannelCount());
    }

    public void stopAll() {
        for (int id = 1; id <= config.getChannelCount(); id++) {
            RuntimeChannel runtime = require(id);
            runtime.autoStart = false;
            stopInternal(id, "停止全部", false);
        }
        saveConfig();
    }

    public void onSurfaceReady(int channelId, boolean ready) {
        if (!started || channelId > config.getChannelCount()) return;
        RuntimeChannel runtime = require(channelId);
        runtime.surfaceReady = ready;
        if (!ready) {
            if (runtime.session != null) closeSession(runtime, "Surface 已销毁");
        } else if (runtime.autoStart && !manualStartRequired) {
            prepareChannel(channelId);
        }
    }

    public void scan() { repository.scan(); }

    public void setLinkReference(LinkReference reference) {
        config = new AppConfig(1, config.getRevision(), config.getChannelCount(), config.getChannels(),
                reference, config.isLoggingEnabled());
        saveConfig();
        log.event(null, "LINK_REFERENCE", reference.getLabel());
        sampleStats();
    }

    public void pause() {
        if (!started) return;
        started = false;
        main.removeCallbacks(statsTask);
        repository.stop();
        for (RuntimeChannel runtime : channels.values()) {
            runtime.operation++;
            closeSession(runtime, "APP_BACKGROUND");
            if (runtime.device != null) runtime.state = ChannelState.READY;
            listener.onChannelChanged(runtime.id);
        }
    }

    @Override public void onDevicesChanged(List<DeviceInfo> devices) {
        if (destroyed) return;
        List<DeviceInfo> sorted = new ArrayList<DeviceInfo>(devices);
        Collections.sort(sorted, Comparator.comparing(DeviceInfo::getDeviceName));
        Set<String> usedAttachments = new HashSet<String>();
        for (int id = 1; id <= config.getChannelCount(); id++) {
            RuntimeChannel runtime = require(id);
            DeviceInfo match = null;
            if (runtime.binding != null) {
                for (DeviceInfo candidate : sorted) {
                    if (DeviceIdentity.matches(runtime.binding, candidate)) { match = candidate; break; }
                }
            } else if (runtime.device != null) {
                for (DeviceInfo candidate : sorted) {
                    if (candidate.getDeviceName().equals(runtime.device.getDeviceName())) { match = candidate; break; }
                }
            }
            if (match != null) {
                runtime.device = match;
                usedAttachments.add(match.getAttachmentKey());
                if (runtime.state == ChannelState.NO_DEVICE || runtime.state == ChannelState.DISCONNECTED) {
                    runtime.state = ChannelState.RECONNECT_WAIT;
                    runtime.reconnectCount++;
                }
            } else if (runtime.binding != null || runtime.device != null) {
                if (runtime.session != null) closeSession(runtime, "设备断开");
                runtime.device = null;
                runtime.state = ChannelState.NO_DEVICE;
                runtime.stats = null;
            }
        }
        for (DeviceInfo device : sorted) {
            if (usedAttachments.contains(device.getAttachmentKey())) continue;
            for (int id = 1; id <= config.getChannelCount(); id++) {
                RuntimeChannel runtime = require(id);
                if (runtime.device == null && runtime.binding == null && runtime.autoStart) {
                    runtime.device = device;
                    runtime.binding = stableBinding(device);
                    runtime.state = ChannelState.READY;
                    runtime.permissionRequested = false;
                    usedAttachments.add(device.getAttachmentKey());
                    if (runtime.binding != null) updateConfig(runtime);
                    break;
                }
            }
        }
        int available = 0;
        for (int id = 1; id <= config.getChannelCount(); id++) {
            RuntimeChannel runtime = require(id);
            if (runtime.device != null) {
                available++;
                if (runtime.autoStart && !manualStartRequired) prepareChannel(id);
            } else if (runtime.session == null) {
                runtime.state = ChannelState.NO_DEVICE;
            }
            listener.onChannelChanged(id);
        }
        log.event(null, "SCAN", "selected=" + config.getChannelCount() + ",available=" + available
                + ",actualUsb=" + devices.size() + ",manualStart=" + manualStartRequired);
        updateSummary();
    }

    @Override public void onPermissionResult(DeviceInfo device, boolean granted) {
        for (int id = 1; id <= config.getChannelCount(); id++) {
            RuntimeChannel runtime = require(id);
            if (runtime.device != null && runtime.device.getDeviceName().equals(device.getDeviceName())) {
                runtime.device = device;
                if (granted) {
                    runtime.state = ChannelState.READY;
                    log.event(id, "PERMISSION_GRANTED", device.getDeviceName());
                    prepareChannel(id);
                } else {
                    runtime.operation++;
                    runtime.state = ChannelState.PERMISSION_DENIED;
                    runtime.error = "E_PERMISSION_DENIED：USB 权限被拒绝，可点击重试重新授权";
                    log.event(id, "PERMISSION_DENIED", device.getDeviceName());
                }
                listener.onChannelChanged(id);
            }
        }
    }

    @Override public void onDeviceDetached(String deviceName) {
        long now = SystemClock.elapsedRealtime();
        detachBatch = now - lastDetachMs <= 500 ? detachBatch + 1 : 1;
        lastDetachMs = now;
        if (detachBatch > 1) manualStartRequired = true;
        for (int id = 1; id <= config.getChannelCount(); id++) {
            RuntimeChannel runtime = require(id);
            if (runtime.device != null && runtime.device.getDeviceName().equals(deviceName)) {
                runtime.operation++;
                closeSession(runtime, "USB 断开");
                runtime.state = ChannelState.DISCONNECTED;
                runtime.stats = null;
                log.event(id, "DISCONNECTED", deviceName + ",batch=" + detachBatch);
                listener.onChannelChanged(id);
            }
        }
    }

    private void prepareChannel(int channelId) {
        RuntimeChannel runtime = require(channelId);
        if (!started || destroyed || runtime.session != null || runtime.state == ChannelState.OPENING) return;
        if (runtime.device == null) { runtime.state = ChannelState.NO_DEVICE; listener.onChannelChanged(channelId); return; }
        if (!runtime.device.hasPermission()) {
            runtime.state = ChannelState.PERMISSION_REQUIRED;
            listener.onChannelChanged(channelId);
            if (!runtime.permissionRequested) {
                runtime.permissionRequested = true;
                repository.requestPermission(runtime.device);
            }
            return;
        }
        if (!runtime.surfaceReady) {
            runtime.state = ChannelState.READY;
            listener.onChannelChanged(channelId);
            return;
        }
        if (runtime.capabilities == null || runtime.mode == null) inspect(runtime);
        else startChannel(channelId);
    }

    private void inspect(RuntimeChannel runtime) {
        final long operation = ++runtime.operation;
        final DeviceInfo device = runtime.device;
        runtime.state = ChannelState.OPENING;
        runtime.error = null;
        listener.onChannelChanged(runtime.id);
        workers.execute(() -> {
            try {
                CameraBackend.Inspection result = backend.inspect(device);
                main.post(() -> {
                    if (!isCurrent(runtime, operation, device)) return;
                    runtime.device = result.getDevice();
                    runtime.capabilities = result.getCapabilities();
                    DeviceBinding newBinding = stableBinding(result.getDevice());
                    if (newBinding != null) runtime.binding = newBinding;
                    if (runtime.mode != null) {
                        VideoMode actual = findMatchingMode(runtime.capabilities, runtime.mode);
                        if (actual == null) {
                            updateConfig(runtime);
                            setError(runtime, "E_MODE_UNSUPPORTED", "保存的模式已不受当前摄像头支持，请重新选择");
                            return;
                        }
                        runtime.mode = actual;
                    } else {
                        runtime.mode = new DefaultModeSelector().selectDefault(runtime.capabilities);
                        if (runtime.mode == null) {
                            updateConfig(runtime);
                            setError(runtime, "E_MODE_UNSUPPORTED", "没有符合保守默认条件的 MJPEG 模式，请手动选择格式和分辨率");
                            return;
                        }
                    }
                    updateConfig(runtime);
                    runtime.state = ChannelState.READY;
                    log.event(runtime.id, "CAPABILITIES", "modes=" + runtime.capabilities.getModes().size()
                            + ",digest=" + runtime.capabilities.getDescriptorDigest()
                            + ",topology=" + runtime.device.getTopologyPath());
                    startChannel(runtime.id);
                });
            } catch (CameraBackend.CameraException error) {
                main.post(() -> { if (isCurrent(runtime, operation, device)) setError(runtime, error.getCode(), error.getMessage()); });
            } catch (RuntimeException error) {
                main.post(() -> { if (isCurrent(runtime, operation, device)) setError(runtime, "E_INTERNAL", error.toString()); });
            }
        });
    }

    private void startChannel(int channelId) {
        RuntimeChannel runtime = require(channelId);
        if (!started || destroyed || runtime.device == null || runtime.mode == null || runtime.session != null) return;
        if (!runtime.surfaceReady) { runtime.state = ChannelState.READY; listener.onChannelChanged(channelId); return; }
        Surface surface = listener.getSurface(channelId);
        if (surface == null || !surface.isValid()) {
            runtime.state = ChannelState.READY;
            runtime.error = "E_SURFACE_UNAVAILABLE：预览区域尚未就绪";
            listener.onChannelChanged(channelId);
            return;
        }
        if (!withinMemoryBudget(runtime)) return;
        final long operation = ++runtime.operation;
        final DeviceInfo device = runtime.device;
        final VideoMode requestedMode = runtime.mode;
        runtime.state = ChannelState.OPENING;
        runtime.error = null;
        listener.onChannelChanged(channelId);
        log.event(channelId, "OPEN_REQUEST", requestedMode.toString());
        workers.execute(() -> {
            try {
                CameraBackend.Session session = backend.open(device, requestedMode, surface);
                main.post(() -> {
                    if (!isCurrent(runtime, operation, device) || !runtime.surfaceReady) {
                        closeOnWorker(session, "过期打开结果");
                        return;
                    }
                    runtime.session = session;
                    runtime.mode = session.getActualMode();
                    runtime.state = ChannelState.OPENING;
                    runtime.lastFrameMonoNs = 0;
                    listener.onChannelChanged(channelId);
                    log.event(channelId, "OPENED", "actual=" + runtime.mode);
                });
            } catch (CameraBackend.CameraException error) {
                main.post(() -> { if (isCurrent(runtime, operation, device)) {
                    runtime.openFailureCount++;
                    setError(runtime, error.getCode(), error.getMessage() + nativeSuffix(error));
                } });
            } catch (RuntimeException error) {
                main.post(() -> { if (isCurrent(runtime, operation, device)) {
                    runtime.openFailureCount++;
                    setError(runtime, "E_INTERNAL", error.toString());
                } });
            }
        });
        main.postDelayed(() -> {
            if (isCurrent(runtime, operation, device) && runtime.session == null && runtime.state == ChannelState.OPENING) {
                runtime.operation++;
                setError(runtime, "E_OPEN_TIMEOUT", "打开超过 10 秒；其他通道不受影响，可重试或降低负载");
            }
        }, 10_000);
    }

    private boolean withinMemoryBudget(RuntimeChannel runtime) {
        List<Long> requirements = new ArrayList<Long>();
        for (int id = 1; id <= config.getChannelCount(); id++) {
            RuntimeChannel channel = require(id);
            if (channel.session != null || channel.id == runtime.id) {
                if (channel.mode != null) requirements.add(requirement(channel.mode));
            }
        }
        MemoryBudget.BudgetDecision decision = MemoryBudget.evaluate(requirements, PER_CHANNEL_BUDGET, TOTAL_BUDGET);
        if (!decision.isAccepted()) {
            setError(runtime, "E_MEMORY_BUDGET", "预计帧缓冲 " + decision.getTotalRequiredBytes() / 1024 / 1024
                    + " MiB 超出安全预算，请降低分辨率或改用 MJPEG");
            return false;
        }
        return true;
    }

    private static long requirement(VideoMode mode) {
        long decoded = MemoryBudget.rgbxFrameBytes(mode);
        long yuy2 = MemoryBudget.frameBytes(mode.getWidthPx(), mode.getHeightPx(), 2L);
        long descriptor = mode.getMaxFrameBufferBytes() == null ? 0 : mode.getMaxFrameBufferBytes();
        long slot = Math.max(decoded, Math.max(yuy2, descriptor));
        long previewPool = Math.multiplyExact(slot, 4L);
        long fixedLibUvcBuffers = 32L * 1024 * 1024;
        return Math.addExact(previewPool, fixedLibUvcBuffers);
    }

    private void sampleStats() {
        List<BandwidthSample> samples = new ArrayList<BandwidthSample>();
        int active = 0;
        for (int id = 1; id <= config.getChannelCount(); id++) {
            RuntimeChannel runtime = require(id);
            Long theoretical = runtime.mode == null ? null : BandwidthCalculator.theoreticalBps(runtime.mode);
            Long measured = runtime.stats == null ? null : runtime.stats.measuredBitrateBps();
            if (runtime.session != null) {
                active++;
                samples.add(new BandwidthSample(id, theoretical, measured));
                if (!statsInFlight.contains(id)) readStats(runtime);
            } else if (runtime.state == ChannelState.STREAMING || runtime.state == ChannelState.STALLED) {
                runtime.state = ChannelState.READY;
            }
            listener.onChannelChanged(id);
        }
        AggregateBandwidth aggregate = BandwidthCalculator.aggregate(samples,
                config.getLinkReference().getReferenceRateBps());
        String summary = "已选 " + config.getChannelCount() + " 路，预览 " + active + " 路  |  实测合计 "
                + mbps(aggregate.getMeasuredBps()) + (aggregate.getUnknownMeasuredCount() > 0 ? "（不完整）" : "")
                + "  |  理论 " + theoreticalSummary(aggregate);
        if (aggregate.getReferenceRateBps() != null) {
            summary += "  |  参考 " + config.getLinkReference().getLabel() + "：" + aggregate.getRisk().getMessage();
        }
        listener.onSummary(summary);
        if (++memoryTicker >= 5) {
            memoryTicker = 0;
            log.memory(active, config.getChannelCount());
        }
        updateSummary();
    }

    private void readStats(RuntimeChannel runtime) {
        final CameraBackend.Session session = runtime.session;
        if (session == null) return;
        statsInFlight.add(runtime.id);
        workers.execute(() -> {
            try {
                CameraBackend.Stats value = session.readStats();
                main.post(() -> {
                    statsInFlight.remove(runtime.id);
                    if (runtime.session != session || destroyed) return;
                    runtime.stats = value;
                    runtime.lastFrameMonoNs = value.getLastFrameMonoNs();
                    long now = SystemClock.elapsedRealtimeNanos();
                    if (value.getCumulativeFrames() > 0) {
                        long ageMs = value.getLastFrameMonoNs() <= 0 ? 0 : (now - value.getLastFrameMonoNs()) / 1_000_000;
                        ChannelState old = runtime.state;
                        runtime.state = ageMs > 2000 ? ChannelState.STALLED : ChannelState.STREAMING;
                        if (old != runtime.state) log.event(runtime.id, runtime.state.name(), "lastFrameAgeMs=" + ageMs);
                    }
                    Long theoretical = BandwidthCalculator.theoreticalBps(runtime.mode);
                    Long age = runtime.lastFrameMonoNs <= 0 ? null : (now - runtime.lastFrameMonoNs) / 1_000_000;
                    log.stats(runtime.id, runtime.state.name(), runtime.mode.getFormat().name(),
                            runtime.mode.getWidthPx(), runtime.mode.getHeightPx(), runtime.mode.getFpsMilli() / 1000d,
                            value.measuredFps(), theoretical, value.measuredBitrateBps(), value.getCumulativeFrames(),
                            value.getFramesDropped(), value.getFramesRendered(), value.getNativeErrorCount(), age);
                    listener.onChannelChanged(runtime.id);
                });
            } catch (CameraBackend.CameraException error) {
                main.post(() -> {
                    statsInFlight.remove(runtime.id);
                    if (runtime.session == session) setError(runtime, error.getCode(), error.getMessage());
                });
            } catch (RuntimeException error) {
                main.post(() -> {
                    statsInFlight.remove(runtime.id);
                    if (runtime.session == session) setError(runtime, "E_NATIVE_IO", error.toString());
                });
            }
        });
    }

    private void stopInternal(int channelId, String reason, boolean keepAutoStart) {
        RuntimeChannel runtime = require(channelId);
        if (!keepAutoStart) runtime.autoStart = false;
        runtime.operation++;
        runtime.state = runtime.device == null ? ChannelState.NO_DEVICE : ChannelState.READY;
        runtime.stats = null;
        closeSession(runtime, reason);
        log.event(channelId, "STOP", reason);
        listener.onChannelChanged(channelId);
    }

    private void closeSession(RuntimeChannel runtime, String reason) {
        final CameraBackend.Session session = runtime.session;
        runtime.session = null;
        runtime.stats = null;
        if (session != null) closeOnWorker(session, reason);
    }

    private void closeOnWorker(CameraBackend.Session session, String reason) {
        try {
            workers.execute(() -> {
                try { session.close(); log.event(null, "SESSION_CLOSED", reason); }
                catch (RuntimeException error) { log.error(null, "E_CLOSE", error); }
            });
        } catch (java.util.concurrent.RejectedExecutionException rejected) {
            Thread cleanup = new Thread(() -> {
                try { session.close(); } catch (RuntimeException ignored) { }
            }, "late-camera-close");
            cleanup.start();
        }
    }

    private void setError(RuntimeChannel runtime, String code, String message) {
        runtime.state = ChannelState.ERROR;
        runtime.error = code + "：" + message;
        closeSession(runtime, code);
        log.event(runtime.id, "ERROR", runtime.error);
        listener.onChannelChanged(runtime.id);
    }

    private boolean isCurrent(RuntimeChannel runtime, long operation, DeviceInfo device) {
        return !destroyed && runtime.operation == operation && runtime.device != null
                && runtime.device.getAttachmentKey().equals(device.getAttachmentKey());
    }

    private void rebuildRuntimes() {
        for (ChannelConfig channel : config.getChannels()) {
            RuntimeChannel runtime = channels.get(channel.getChannelId());
            if (runtime == null) {
                runtime = new RuntimeChannel(channel.getChannelId());
                channels.put(channel.getChannelId(), runtime);
            }
            runtime.binding = channel.getBinding();
            runtime.mode = channel.getMode();
            runtime.autoStart = channel.isAutoStart();
            runtime.state = runtime.binding == null ? ChannelState.UNCONFIGURED : ChannelState.NO_DEVICE;
        }
    }

    private void updateConfig(RuntimeChannel runtime) {
        List<ChannelConfig> updated = new ArrayList<ChannelConfig>(config.getChannelCount());
        for (int id = 1; id <= config.getChannelCount(); id++) {
            RuntimeChannel channel = require(id);
            updated.add(new ChannelConfig(id, channel.binding, persistableMode(channel.binding, channel.mode), channel.autoStart));
        }
        config = new AppConfig(1, config.getRevision(), config.getChannelCount(), updated,
                config.getLinkReference(), config.isLoggingEnabled());
        saveConfig();
    }

    private void saveConfig() {
        config = new AppConfig(1, config.getRevision() + 1, config.getChannelCount(), config.getChannels(),
                config.getLinkReference(), config.isLoggingEnabled());
        boolean success = configStore.save(config);
        log.event(null, success ? "CONFIG_SAVED" : "E_CONFIG_IO", "revision=" + config.getRevision());
    }

    static VideoMode persistableMode(DeviceBinding binding, VideoMode mode) {
        return binding == null ? null : mode;
    }

    private static DeviceBinding stableBinding(DeviceInfo device) {
        return device.getStableKey() == null ? null : DeviceIdentity.bindingFor(device,
                device.getProductName() == null ? "USB Camera" : device.getProductName());
    }

    private static VideoMode findMatchingMode(CapabilitySet capabilities, VideoMode selected) {
        for (VideoMode mode : capabilities.appSupportedModes()) {
            if (mode.getFormat() == selected.getFormat()
                    && mode.getFormatIndex() == selected.getFormatIndex()
                    && mode.getFrameIndex() == selected.getFrameIndex()
                    && mode.getWidthPx() == selected.getWidthPx()
                    && mode.getHeightPx() == selected.getHeightPx()
                    && mode.getInterval().getSelected100ns() == selected.getInterval().getSelected100ns()) return mode;
        }
        return null;
    }

    private RuntimeChannel require(int id) {
        RuntimeChannel runtime = channels.get(id);
        if (runtime == null) throw new IllegalArgumentException("invalid channel " + id);
        return runtime;
    }

    private void updateSummary() {
        // Per-channel and aggregate updates are emitted by the one-second sampler.
    }

    private static String nativeSuffix(CameraBackend.CameraException error) {
        return error.getNativeCode() == null ? "" : "（nativeCode=" + error.getNativeCode() + "）";
    }

    public static String mbps(long bps) { return String.format(Locale.CHINA, "%.2f Mbps", bps / 1_000_000d); }
    public static String mbps(Long bps) { return bps == null ? "待测" : mbps(bps.longValue()); }

    static String theoreticalSummary(AggregateBandwidth aggregate) {
        if (aggregate.getTheoreticalBps() == 0) return "待测";
        return mbps(aggregate.getTheoreticalBps())
                + (aggregate.getUnknownTheoreticalCount() > 0 ? "（含待测）" : "");
    }

    public void close() {
        if (destroyed) return;
        destroyed = true;
        started = false;
        main.removeCallbacks(statsTask);
        repository.stop();
        for (RuntimeChannel runtime : channels.values()) {
            runtime.operation++;
            closeSession(runtime, "APP_DESTROY");
        }
        workers.execute(log::close);
        workers.shutdown();
    }

    private static final class RuntimeChannel {
        final int id;
        ChannelState state = ChannelState.UNCONFIGURED;
        DeviceInfo device;
        DeviceBinding binding;
        CapabilitySet capabilities;
        VideoMode mode;
        CameraBackend.Session session;
        CameraBackend.Stats stats;
        long operation;
        long lastFrameMonoNs;
        String error;
        boolean autoStart = true;
        boolean surfaceReady;
        boolean permissionRequested;
        int reconnectCount;
        int openFailureCount;
        RuntimeChannel(int id) { this.id = id; }
    }
}
