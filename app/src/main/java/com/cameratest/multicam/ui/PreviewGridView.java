package com.cameratest.multicam.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import com.cameratest.core.GridLayoutCalculator;

import java.util.ArrayList;
import java.util.List;

/** Deterministic 1-6 cell grid with no horizontal scrolling. */
public final class PreviewGridView extends ViewGroup {
    private final List<PreviewCell> cells = new ArrayList<PreviewCell>();
    private final PreviewCell.Listener listener;
    private int channelCount = -1;
    private int gapPx = dp(3);

    public PreviewGridView(Context context, PreviewCell.Listener listener) {
        super(context);
        this.listener = listener;
    }

    public void setChannelCount(int count) {
        if (count < 1 || count > 6) throw new IllegalArgumentException("channelCount must be in 1..6");
        if (channelCount == count) return;
        channelCount = count;
        while (cells.size() > count) {
            PreviewCell removed = cells.remove(cells.size() - 1);
            removeView(removed);
        }
        while (cells.size() < count) {
            PreviewCell cell = new PreviewCell(getContext(), cells.size() + 1, listener);
            cells.add(cell);
            addView(cell);
        }
        requestLayout();
    }

    public PreviewCell getCell(int channelId) {
        if (channelId < 1 || channelId > cells.size()) throw new IllegalArgumentException("invalid channel");
        return cells.get(channelId - 1);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);
        if (width <= 0 || height <= 0 || channelCount < 1) {
            setMeasuredDimension(width, height);
            return;
        }
        GridLayoutCalculator.GridLayout grid = GridLayoutCalculator.calculate(channelCount, width, height);
        for (GridLayoutCalculator.Cell geometry : grid.getCells()) {
            PreviewCell child = cells.get(geometry.getChannelId() - 1);
            int childWidth = Math.max(1, geometry.getWidthPx() - gapPx);
            int childHeight = Math.max(1, geometry.getHeightPx() - gapPx);
            child.measure(MeasureSpec.makeMeasureSpec(childWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(childHeight, MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int width = right - left;
        int height = bottom - top;
        if (width <= 0 || height <= 0 || channelCount < 1) return;
        GridLayoutCalculator.GridLayout grid = GridLayoutCalculator.calculate(channelCount, width, height);
        for (GridLayoutCalculator.Cell geometry : grid.getCells()) {
            View child = cells.get(geometry.getChannelId() - 1);
            int x = geometry.getX() + gapPx / 2;
            int y = geometry.getY() + gapPx / 2;
            child.layout(x, y, x + child.getMeasuredWidth(), y + child.getMeasuredHeight());
        }
    }

    private static int dp(int value) {
        return Math.round(value * android.content.res.Resources.getSystem().getDisplayMetrics().density);
    }
}
