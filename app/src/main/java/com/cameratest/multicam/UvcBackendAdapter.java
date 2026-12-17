package com.cameratest.multicam;

import android.content.Context;
import android.hardware.usb.UsbDevice;
import android.view.Surface;

import com.cameratest.core.CapabilitySet;
import com.cameratest.core.DeviceInfo;
import com.cameratest.core.Format;
import com.cameratest.core.FrameInterval;
import com.cameratest.core.VideoMode;
import com.serenegiant.usb.USBMonitor;
import com.serenegiant.usb.UvcCameraEngine;
import com.serenegiant.usb.UvcException;
import com.serenegiant.usb.UvcMode;
import com.serenegiant.usb.UvcStats;
import com.serenegiant.usb.UvcTopology;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/** Real UVCCamera implementation of the app backend. */
public final class UvcBackendAdapter implements CameraBackend {
    private static final long POOL_BUDGET = 80L * 1024 * 1024;
    private final Context context;

    public UvcBackendAdapter(Context context) { this.context = context.getApplicationContext(); }

    @Override public Inspection inspect(DeviceInfo device) throws CameraException {
        UvcCameraEngine engine = new UvcCameraEngine();
        try {
            connect(engine, device);
            UvcTopology topology = engine.getTopology();
            if (!topology.isStable()) topology = SysfsTopologyReader.read(device.getDeviceName());
            DeviceInfo identified = topology.isStable() ? withTopology(device, topology) : device;
            List<VideoMode> modes = new ArrayList<VideoMode>();
            StringBuilder canonical = new StringBuilder();
            for (UvcMode mode : engine.getCapabilities()) {
                VideoMode converted = toCore(mode);
                modes.add(converted);
                canonical.append(converted.getFormat()).append(':').append(converted.getFormatIndex())
                        .append(':').append(converted.getFrameIndex()).append(':').append(converted.getWidthPx())
                        .append(':').append(converted.getHeightPx()).append(':')
                        .append(converted.getInterval().getSelected100ns()).append(';');
            }
            CapabilitySet capabilities = new CapabilitySet(device.getAttachmentKey(),
                    android.os.SystemClock.elapsedRealtimeNanos(), modes, digest(canonical.toString()));
            return new Inspection(identified, capabilities);
        } catch (UvcException error) {
            throw map(error);
        } catch (RuntimeException error) {
            throw new CameraException("E_NATIVE_IO", "UVC 能力读取失败", error);
        } finally {
            engine.destroy();
        }
    }

    @Override public Session open(DeviceInfo device, VideoMode mode, Surface surface) throws CameraException {
        UvcCameraEngine engine = new UvcCameraEngine();
        try {
            connect(engine, device);
            UvcMode selected = null;
            for (UvcMode capability : engine.getCapabilities()) {
                if (sameMode(capability, mode)) { selected = capability; break; }
            }
            if (selected == null) throw new CameraException("E_MODE_UNSUPPORTED", "设备未声明请求的精确模式");
            UvcMode actual = engine.open(selected, surface, POOL_BUDGET);
            return new AdapterSession(engine, toCore(actual));
        } catch (UvcException error) {
            engine.destroy();
            throw map(error);
        } catch (RuntimeException error) {
            engine.destroy();
            throw new CameraException("E_NATIVE_IO", "打开 UVC 预览失败", error);
        } catch (CameraException error) {
            engine.destroy();
            throw error;
        }
    }

    private void connect(UvcCameraEngine engine, DeviceInfo device) throws UvcException {
        USBMonitor monitor = new USBMonitor(context, NoOpMonitorListener.INSTANCE);
        USBMonitor.UsbControlBlock control = null;
        try {
            UsbDevice usbDevice = getUsbDevice(device);
            if (usbDevice == null) throw new UvcException("E_DEVICE_NOT_FOUND", "USB 设备已断开", 0);
            control = monitor.openDevice(usbDevice);
            engine.connect(control);
        } catch (SecurityException error) {
            throw new UvcException("E_PERMISSION_DENIED", "没有 USB 权限", error);
        } finally {
            if (control != null) control.close();
            monitor.destroy();
        }
    }

    private UsbDevice getUsbDevice(DeviceInfo device) {
        android.hardware.usb.UsbManager manager = (android.hardware.usb.UsbManager) context.getSystemService(Context.USB_SERVICE);
        return manager == null ? null : manager.getDeviceList().get(device.getDeviceName());
    }

    private static DeviceInfo withTopology(DeviceInfo device, UvcTopology topology) {
        List<Integer> ports = new ArrayList<Integer>();
        if (topology.isStable()) for (int port : topology.getPortNumbers()) ports.add(port);
        return new DeviceInfo(device.getAttachmentKey(), device.getDeviceId(), device.getDeviceName(),
                device.getAttachGeneration(), device.getVid(), device.getPid(), device.getSerial(), device.getProductName(),
                topology.getBusNumber(), ports, topology.getPath(), device.hasPermission(), device.getEndpoints());
    }

    private static VideoMode toCore(UvcMode mode) {
        List<Integer> supported = new ArrayList<Integer>();
        for (int value : mode.getSupportedIntervals100ns()) supported.add(value);
        Integer defaultInterval = mode.getDefaultInterval100ns();
        if (defaultInterval != null) {
            if (mode.getIntervalKind() == UvcMode.IntervalKind.DISCRETE && !supported.contains(defaultInterval)) defaultInterval = null;
            if (mode.getIntervalKind() == UvcMode.IntervalKind.CONTINUOUS
                    && (defaultInterval < mode.getMinInterval100ns() || defaultInterval > mode.getMaxInterval100ns())) defaultInterval = null;
        }
        FrameInterval interval = mode.getIntervalKind() == UvcMode.IntervalKind.DISCRETE
                ? FrameInterval.discrete(mode.getInterval100ns(), defaultInterval, supported)
                : FrameInterval.continuous(mode.getInterval100ns(), defaultInterval,
                        mode.getMinInterval100ns(), mode.getMaxInterval100ns(), mode.getStepInterval100ns());
        return new VideoMode(mode.getFormat() == UvcMode.Format.MJPEG ? Format.MJPEG : Format.YUY2,
                mode.getFormatIndex(), mode.getFrameIndex(), mode.getWidthPx(), mode.getHeightPx(), interval,
                mode.getMaxFrameBufferBytes());
    }

    private static boolean sameMode(UvcMode nativeMode, VideoMode requested) {
        return nativeMode.getFormatIndex() == requested.getFormatIndex()
                && nativeMode.getFrameIndex() == requested.getFrameIndex()
                && nativeMode.getWidthPx() == requested.getWidthPx()
                && nativeMode.getHeightPx() == requested.getHeightPx()
                && nativeMode.getInterval100ns() == requested.getInterval().getSelected100ns()
                && ((nativeMode.getFormat() == UvcMode.Format.MJPEG) == (requested.getFormat() == Format.MJPEG));
    }

    private static CameraException map(UvcException error) {
        return new CameraException(error.getCode(), error.getMessage(), error.getNativeCode(), error);
    }

    private static String digest(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            StringBuilder result = new StringBuilder();
            for (byte b : digest.digest(value.getBytes(StandardCharsets.UTF_8))) result.append(String.format(Locale.ROOT, "%02x", b & 0xff));
            return result.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private static final class AdapterSession implements Session {
        private final UvcCameraEngine engine;
        private final VideoMode actualMode;
        private final Deque<UvcStats> history = new ArrayDeque<UvcStats>();
        private boolean closed;

        AdapterSession(UvcCameraEngine engine, VideoMode actualMode) { this.engine = engine; this.actualMode = actualMode; }
        @Override public VideoMode getActualMode() { return actualMode; }

        @Override public synchronized Stats readStats() throws CameraException {
            if (closed) throw new CameraException("E_NOT_STREAMING", "会话已关闭");
            try {
                UvcStats latest = engine.readStats();
                history.addLast(latest);
                long cutoff = latest.getWindowEndMonoNs() - 5_000_000_000L;
                while (history.size() > 2 && history.getFirst().getWindowEndMonoNs() < cutoff) history.removeFirst();
                UvcStats first = history.getFirst();
                long frames = delta(latest.getFramesReceived(), first.getFramesReceived());
                long rendered = delta(latest.getFramesRendered(), first.getFramesRendered());
                long dropped = delta(latest.getFramesDropped(), first.getFramesDropped());
                long bytes = delta(latest.getActualBytesSum(), first.getActualBytesSum());
                boolean valid = latest.isByteMeasurementValid() && first.isByteMeasurementValid();
                return new Stats(first.getWindowEndMonoNs(), latest.getWindowEndMonoNs(), frames, rendered,
                        dropped, bytes, valid, latest.getMaxFrameBytes(), latest.getFramesReceived(),
                        latest.getLastFrameMonoNs(), latest.getNativeErrorCount());
            } catch (UvcException error) { throw map(error); }
        }

        @Override public synchronized void close() {
            if (closed) return;
            closed = true;
            history.clear();
            engine.destroy();
        }

        private static long delta(long latest, long first) { return Math.max(0, latest - first); }
    }

    private static final class NoOpMonitorListener implements USBMonitor.OnDeviceConnectListener {
        static final NoOpMonitorListener INSTANCE = new NoOpMonitorListener();
        @Override public void onAttach(UsbDevice device) { }
        @Override public void onDettach(UsbDevice device) { }
        @Override public void onConnect(UsbDevice device, USBMonitor.UsbControlBlock controlBlock, boolean createNew) { }
        @Override public void onDisconnect(UsbDevice device, USBMonitor.UsbControlBlock controlBlock) { }
        @Override public void onCancel(UsbDevice device) { }
    }
}
