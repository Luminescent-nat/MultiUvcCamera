package com.cameratest.core;

import java.util.Objects;

/** Immutable mode backed by concrete UVC format/frame descriptor indices. */
public final class VideoMode {
    private final Format format;
    private final int formatIndex;
    private final int frameIndex;
    private final int widthPx;
    private final int heightPx;
    private final FrameInterval interval;
    private final Long maxFrameBufferBytes;

    public VideoMode(Format format, int formatIndex, int frameIndex, int widthPx,
                     int heightPx, FrameInterval interval, Long maxFrameBufferBytes) {
        if (format == null) {
            throw new IllegalArgumentException("format is required");
        }
        this.format = format;
        if (formatIndex < 0 || frameIndex < 0) {
            throw new IllegalArgumentException("descriptor indices cannot be negative");
        }
        if (widthPx <= 0 || heightPx <= 0) {
            throw new IllegalArgumentException("mode dimensions must be positive");
        }
        this.formatIndex = formatIndex;
        this.frameIndex = frameIndex;
        this.widthPx = widthPx;
        this.heightPx = heightPx;
        this.interval = Objects.requireNonNull(interval, "interval");
        if (maxFrameBufferBytes != null && maxFrameBufferBytes < 0) {
            throw new IllegalArgumentException("maxFrameBufferBytes cannot be negative");
        }
        this.maxFrameBufferBytes = maxFrameBufferBytes;
    }

    public Format getFormat() {
        return format;
    }

    public int getFormatIndex() {
        return formatIndex;
    }

    public int getFrameIndex() {
        return frameIndex;
    }

    public int getWidthPx() {
        return widthPx;
    }

    public int getHeightPx() {
        return heightPx;
    }

    public FrameInterval getInterval() {
        return interval;
    }

    public Long getMaxFrameBufferBytes() {
        return maxFrameBufferBytes;
    }

    public long getFpsMilli() {
        return interval.getFpsMilli();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof VideoMode)) {
            return false;
        }
        VideoMode that = (VideoMode) other;
        return formatIndex == that.formatIndex && frameIndex == that.frameIndex
                && widthPx == that.widthPx && heightPx == that.heightPx
                && format == that.format && interval.equals(that.interval)
                && Objects.equals(maxFrameBufferBytes, that.maxFrameBufferBytes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(format, formatIndex, frameIndex, widthPx, heightPx,
                interval, maxFrameBufferBytes);
    }

    @Override
    public String toString() {
        return "VideoMode{" + format + ", " + widthPx + 'x' + heightPx
                + ", fpsMilli=" + getFpsMilli() + '}';
    }
}
