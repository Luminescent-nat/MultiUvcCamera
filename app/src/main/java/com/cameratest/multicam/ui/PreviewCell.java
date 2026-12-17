package com.cameratest.multicam.ui;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.cameratest.core.GridLayoutCalculator;
import com.cameratest.core.VideoMode;

import java.util.Locale;

/** One camera cell. Video stays on a native Surface; no frame is copied into the UI. */
public final class PreviewCell extends FrameLayout implements SurfaceHolder.Callback {
    public interface Listener {
        void onSurfaceReady(int channelId, boolean ready);
        void onSettings(int channelId);
        void onRetry(int channelId);
        void onStop(int channelId);
    }

    private final int channelId;
    private final Listener listener;
    private final SurfaceView surfaceView;
    private final TextView titleView;
    private final TextView statusView;
    private final TextView statsView;
    private int sourceWidth;
    private int sourceHeight;
    private boolean surfaceReady;

    public PreviewCell(Context context, int channelId, Listener listener) {
        super(context);
        this.channelId = channelId;
        this.listener = listener;
        setBackgroundColor(Color.rgb(16, 19, 24));

        surfaceView = new SurfaceView(context);
        FrameLayout.LayoutParams surfaceParams = new FrameLayout.LayoutParams(1, 1, Gravity.CENTER);
        addView(surfaceView, surfaceParams);
        surfaceView.getHolder().addCallback(this);

        titleView = text(context, 13, Color.WHITE);
        titleView.setText(String.format(Locale.CHINA, "通道 %d", channelId));
        titleView.setBackgroundColor(0x99000000);
        titleView.setGravity(Gravity.CENTER_VERTICAL);
        addView(titleView, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(32), Gravity.TOP));

        LinearLayout bottom = new LinearLayout(context);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackgroundColor(0x99000000);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        statusView = text(context, 11, Color.rgb(230, 230, 230));
        statusView.setText("未配置");
        statsView = text(context, 10, Color.rgb(190, 205, 220));
        statsView.setText("带宽：暂无");
        bottom.addView(statusView);
        bottom.addView(statsView);

        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        addAction(actions, "设置", new Runnable() { @Override public void run() { PreviewCell.this.listener.onSettings(PreviewCell.this.channelId); } });
        addAction(actions, "重试", new Runnable() { @Override public void run() { PreviewCell.this.listener.onRetry(PreviewCell.this.channelId); } });
        addAction(actions, "停止", new Runnable() { @Override public void run() { PreviewCell.this.listener.onStop(PreviewCell.this.channelId); } });
        bottom.addView(actions);
        FrameLayout.LayoutParams bottomParams = new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        addView(bottom, bottomParams);
    }

    private static TextView text(Context context, int sp, int color) {
        TextView view = new TextView(context);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(dp(6), 0, dp(6), 0);
        return view;
    }

    private void addAction(LinearLayout parent, String label, final Runnable action) {
        Button button = new Button(getContext());
        button.setText(label);
        button.setTextSize(10);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setMinHeight(0);
        button.setPadding(dp(4), 0, dp(4), 0);
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(34), 1f);
        parent.addView(button, params);
    }

    public int getChannelId() { return channelId; }
    public SurfaceView getSurfaceView() { return surfaceView; }
    public boolean isSurfaceReady() { return surfaceReady && surfaceView.getHolder().getSurface().isValid(); }

    public void setDeviceTitle(String title) {
        titleView.setText(String.format(Locale.CHINA, "通道 %d  %s", channelId, title == null ? "未分配" : title));
    }

    public void setStatus(String status) { statusView.setText(status == null ? "" : status); }
    public void setStats(String stats) { statsView.setText(stats == null ? "" : stats); }

    public void setSourceSize(int width, int height) {
        if (width <= 0 || height <= 0) return;
        if (sourceWidth != width || sourceHeight != height) {
            sourceWidth = width;
            sourceHeight = height;
            updateSurfaceSize();
        }
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        post(this::updateSurfaceSize);
    }

    private void updateSurfaceSize() {
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return;
        int sourceW = sourceWidth > 0 ? sourceWidth : 16;
        int sourceH = sourceHeight > 0 ? sourceHeight : 9;
        GridLayoutCalculator.FitRect fit = GridLayoutCalculator.fitCenter(width, height, sourceW, sourceH);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) surfaceView.getLayoutParams();
        if (params.width != fit.getWidthPx() || params.height != fit.getHeightPx()) {
            params.width = fit.getWidthPx();
            params.height = fit.getHeightPx();
            surfaceView.setLayoutParams(params);
        }
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {
        surfaceReady = true;
        updateSurfaceSize();
        listener.onSurfaceReady(channelId, true);
    }
    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        listener.onSurfaceReady(channelId, true);
    }
    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        surfaceReady = false;
        listener.onSurfaceReady(channelId, false);
    }

    private static int dp(int value) {
        return Math.round(value * android.content.res.Resources.getSystem().getDisplayMetrics().density);
    }
}
