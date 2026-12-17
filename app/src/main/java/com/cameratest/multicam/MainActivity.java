package com.cameratest.multicam;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.cameratest.core.AppConfig;
import com.cameratest.core.CapabilitySet;
import com.cameratest.core.DeviceInfo;
import com.cameratest.core.LinkReference;
import com.cameratest.core.VideoMode;
import com.cameratest.multicam.ui.PreviewCell;
import com.cameratest.multicam.ui.PreviewGridView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity implements PreviewCell.Listener, CameraController.Listener {
    private static final int EXPORT_REQUEST = 41;
    private PreviewGridView grid;
    private TextView summaryView;
    private Spinner channelSpinner;
    private UsbDeviceRepository repository;
    private CameraController controller;
    private TestLog log;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            log = new TestLog(this);
        } catch (IOException error) {
            setContentView(errorView("日志初始化失败：" + error.getMessage()));
            return;
        }
        installCrashHandler(log);
        buildUi();
        repository = new UsbDeviceRepository(this, new UsbDeviceRepository.Listener() {
            @Override public void onDevicesChanged(List<DeviceInfo> devices) { if (controller != null) controller.onDevicesChanged(devices); }
            @Override public void onPermissionResult(DeviceInfo device, boolean granted) { if (controller != null) controller.onPermissionResult(device, granted); }
            @Override public void onDeviceDetached(String deviceName) { if (controller != null) controller.onDeviceDetached(deviceName); }
        });
        try {
            controller = new CameraController(repository, new UvcBackendAdapter(this), new ConfigStore(this), log, this);
            grid.setChannelCount(controller.getConfig().getChannelCount());
            channelSpinner.setSelection(controller.getConfig().getChannelCount() - 1);
            for (int id = 1; id <= controller.getConfig().getChannelCount(); id++) renderChannel(id);
        } catch (RuntimeException error) {
            log.error(null, "APP_INIT", error);
            setContentView(errorView("初始化失败：" + error));
        }
    }

    private static void installCrashHandler(TestLog log) {
        Thread.UncaughtExceptionHandler current = Thread.getDefaultUncaughtExceptionHandler();
        if (current instanceof CrashHandler) {
            ((CrashHandler) current).log = log;
        } else {
            Thread.setDefaultUncaughtExceptionHandler(new CrashHandler(log, current));
        }
    }

    private static final class CrashHandler implements Thread.UncaughtExceptionHandler {
        private volatile TestLog log;
        private final Thread.UncaughtExceptionHandler previous;
        CrashHandler(TestLog log, Thread.UncaughtExceptionHandler previous) {
            this.log = log; this.previous = previous;
        }
        @Override public void uncaughtException(Thread thread, Throwable error) {
            TestLog target = log;
            if (target != null) {
                try { target.crash(thread, error); } catch (RuntimeException ignored) { }
            }
            if (previous != null) previous.uncaughtException(thread, error);
        }
    }

    private View errorView(String message) {
        TextView view = new TextView(this);
        view.setText(message);
        view.setTextColor(Color.WHITE);
        view.setPadding(24, 24, 24, 24);
        view.setGravity(Gravity.CENTER);
        return view;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(11, 14, 19));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        channelSpinner = new Spinner(this);
        channelSpinner.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"1 路", "2 路", "3 路", "4 路", "5 路", "6 路"}));
        channelSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (controller != null) controller.setChannelCount(position + 1);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        controls.addView(channelSpinner, new LinearLayout.LayoutParams(dp(84), dp(48)));
        addButton(controls, "扫描", () -> controller.scan());
        addButton(controls, "启动全部", () -> controller.startAll());
        addButton(controls, "停止全部", () -> controller.stopAll());
        addButton(controls, "链路", this::showLinkReference);
        addButton(controls, "导出日志", this::startExport);
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.addView(controls);
        root.addView(scroller, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        summaryView = new TextView(this);
        summaryView.setTextColor(Color.rgb(210, 220, 230));
        summaryView.setTextSize(12);
        summaryView.setPadding(dp(8), dp(3), dp(8), dp(3));
        summaryView.setText("正在扫描 USB 摄像头");
        root.addView(summaryView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));

        grid = new PreviewGridView(this, this);
        root.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private void addButton(LinearLayout parent, String text, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(12);
        button.setOnClickListener(v -> action.run());
        parent.addView(button, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(46)));
    }

    @Override protected void onStart() { super.onStart(); if (controller != null) controller.start(); }
    @Override protected void onStop() { if (controller != null) controller.pause(); super.onStop(); }
    @Override protected void onDestroy() { if (controller != null) controller.close(); else if (log != null) log.close(); super.onDestroy(); }

    @Override public void onSurfaceReady(int channelId, boolean ready) { if (controller != null) controller.onSurfaceReady(channelId, ready); }
    @Override public void onSettings(int channelId) { showSettings(channelId); }
    @Override public void onRetry(int channelId) { controller.retry(channelId); }
    @Override public void onStop(int channelId) { controller.stop(channelId); }
    @Override public Surface getSurface(int channelId) {
        if (channelId > grid.getChildCount()) return null;
        PreviewCell cell = grid.getCell(channelId);
        return cell.isSurfaceReady() ? cell.getSurfaceView().getHolder().getSurface() : null;
    }

    @Override public void onChannelChanged(int channelId) { renderChannel(channelId); }
    @Override public void onConfigChanged(AppConfig config) {
        grid.setChannelCount(config.getChannelCount());
        if (channelSpinner.getSelectedItemPosition() != config.getChannelCount() - 1) channelSpinner.setSelection(config.getChannelCount() - 1);
    }
    @Override public void onSummary(String summary) { summaryView.setText(summary); }

    private void renderChannel(int channelId) {
        if (grid.getChildCount() < channelId) return;
        PreviewCell cell = grid.getCell(channelId);
        DeviceInfo device = controller.getDevice(channelId);
        VideoMode mode = controller.getMode(channelId);
        CameraBackend.Stats stats = controller.getStats(channelId);
        String title = "未分配";
        if (device != null) {
            title = (device.getProductName() == null ? "USB Camera" : device.getProductName())
                    + (device.getTopologyPath() != null ? "  端口 " + device.getTopologyPath() : "  " + device.getDeviceName());
        }
        cell.setDeviceTitle(title);
        if (mode != null) cell.setSourceSize(mode.getWidthPx(), mode.getHeightPx());
        String status = stateText(controller.getState(channelId));
        if (mode != null) status += "  " + mode.getFormat() + " " + mode.getWidthPx() + "×" + mode.getHeightPx()
                + " " + String.format(Locale.CHINA, "%.2f fps", mode.getFpsMilli() / 1000d);
        if (controller.getError(channelId) != null) status += "\n" + controller.getError(channelId);
        cell.setStatus(status);
        if (stats == null) {
            cell.setStats(mode == null ? "带宽：暂无" : "理论 " + CameraController.mbps(com.cameratest.core.BandwidthCalculator.theoreticalBps(mode)) + "；实测等待画面");
        } else {
            long now = SystemClock.elapsedRealtimeNanos();
            long age = stats.getLastFrameMonoNs() <= 0 ? -1 : (now - stats.getLastFrameMonoNs()) / 1_000_000;
            cell.setStats("实测 " + (stats.measuredFps() == null ? "采样中" : String.format(Locale.CHINA, "%.2f fps", stats.measuredFps()))
                    + " / " + CameraController.mbps(stats.measuredBitrateBps())
                    + "；总帧 " + stats.getCumulativeFrames() + "；渲染 " + stats.getFramesRendered()
                    + "；丢帧 " + stats.getFramesDropped()
                    + (stats.getNativeErrorCount() > 0 ? "；native错误 " + stats.getNativeErrorCount() : "")
                    + (age >= 0 ? "；末帧 " + age + " ms" : ""));
        }
    }

    private static String stateText(ChannelState state) {
        switch (state) {
            case UNCONFIGURED: return "未配置";
            case NO_DEVICE: return "无设备";
            case PERMISSION_REQUIRED: return "等待 USB 授权";
            case PERMISSION_DENIED: return "授权被拒绝";
            case READY: return "已就绪";
            case OPENING: return "正在打开";
            case STREAMING: return "实时预览";
            case STALLED: return "画面停滞";
            case DISCONNECTED: return "已断开";
            case RECONNECT_WAIT: return "等待重连";
            case ERROR: return "打开/运行失败";
            case STOPPING: return "正在停止";
            default: return state.name();
        }
    }

    private void showSettings(int channelId) {
        new AlertDialog.Builder(this).setTitle("通道 " + channelId + " 设置")
                .setItems(new String[]{"选择摄像头", "选择格式 / 分辨率 / 帧率"}, (dialog, which) -> {
                    if (which == 0) showDevicePicker(channelId); else showModePicker(channelId);
                }).show();
    }

    private void showDevicePicker(int channelId) {
        List<DeviceInfo> devices = repository.currentDevices();
        if (devices.isEmpty()) { Toast.makeText(this, "未发现 USB UVC 摄像头", Toast.LENGTH_SHORT).show(); return; }
        String[] labels = new String[devices.size()];
        for (int i = 0; i < devices.size(); i++) {
            DeviceInfo device = devices.get(i);
            labels[i] = (device.getProductName() == null ? "USB Camera" : device.getProductName())
                    + "\n" + device.getDeviceName() + (device.getTopologyPath() == null ? "  拓扑待授权读取" : "  端口 " + device.getTopologyPath());
        }
        new AlertDialog.Builder(this).setTitle("选择真实 USB 设备").setItems(labels, (dialog, which) ->
                controller.assignDevice(channelId, devices.get(which).getAttachmentKey())).show();
    }

    private void showModePicker(int channelId) {
        CapabilitySet capabilities = controller.getCapabilities(channelId);
        if (capabilities == null) { Toast.makeText(this, "正在读取真实能力，请稍后重试", Toast.LENGTH_SHORT).show(); return; }
        List<VideoMode> modes = capabilities.appSupportedModes();
        if (modes.isEmpty()) { Toast.makeText(this, "摄像头未声明不超过 4K 的 MJPEG/YUY2 模式", Toast.LENGTH_LONG).show(); return; }
        String[] labels = new String[modes.size()];
        for (int i = 0; i < modes.size(); i++) {
            VideoMode mode = modes.get(i);
            labels[i] = String.format(Locale.CHINA, "%s  %d×%d  %.3f fps  [%d/%d/%d]",
                    mode.getFormat(), mode.getWidthPx(), mode.getHeightPx(), mode.getFpsMilli() / 1000d,
                    mode.getFormatIndex(), mode.getFrameIndex(), mode.getInterval().getSelected100ns());
        }
        new AlertDialog.Builder(this).setTitle("仅显示摄像头声明的真实模式").setItems(labels, (dialog, which) ->
                controller.applyMode(channelId, modes.get(which))).show();
    }

    private void showLinkReference() {
        new AlertDialog.Builder(this).setTitle("共享链路参考速率（仅用于负载提示）")
                .setItems(new String[]{"未知 / 不评估比例", "USB 1.1 Full Speed：12 Mbps", "USB 2.0 High Speed：480 Mbps", "USB 3.0：5000 Mbps", "自定义 Mbps"}, (dialog, which) -> {
                    switch (which) {
                        case 0: controller.setLinkReference(LinkReference.unknown()); break;
                        case 1: controller.setLinkReference(new LinkReference(LinkReference.Source.USER_PRESET, 12_000_000L, "USB 1.1")); break;
                        case 2: controller.setLinkReference(new LinkReference(LinkReference.Source.USER_PRESET, 480_000_000L, "USB 2.0")); break;
                        case 3: controller.setLinkReference(new LinkReference(LinkReference.Source.USER_PRESET, 5_000_000_000L, "USB 3.0")); break;
                        case 4: showCustomLink(); break;
                    }
                }).show();
    }

    private void showCustomLink() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setHint("正数，单位 Mbps");
        new AlertDialog.Builder(this).setTitle("自定义参考速率").setView(input)
                .setPositiveButton("确定", (dialog, which) -> {
                    try {
                        double mbps = Double.parseDouble(input.getText().toString());
                        long bps = Math.round(mbps * 1_000_000d);
                        if (bps <= 0) throw new NumberFormatException("non-positive");
                        controller.setLinkReference(new LinkReference(LinkReference.Source.USER_CUSTOM, bps, "自定义 " + mbps + " Mbps"));
                    } catch (RuntimeException error) { Toast.makeText(this, "请输入有效正数", Toast.LENGTH_SHORT).show(); }
                }).setNegativeButton("取消", null).show();
    }

    private void startExport() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        intent.putExtra(Intent.EXTRA_TITLE, "uvc-camera-" + System.currentTimeMillis() + ".zip");
        startActivityForResult(intent, EXPORT_REQUEST);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != EXPORT_REQUEST || resultCode != RESULT_OK || data == null) return;
        Uri destination = data.getData();
        Toast.makeText(this, "正在导出日志", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                log.export(this, destination);
                runOnUiThread(() -> Toast.makeText(this, "日志导出完成", Toast.LENGTH_LONG).show());
            } catch (Exception error) {
                log.error(null, "E_EXPORT_IO", error);
                runOnUiThread(() -> Toast.makeText(this, "导出失败：" + error.getMessage(), Toast.LENGTH_LONG).show());
            }
        }, "log-export-request").start();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
