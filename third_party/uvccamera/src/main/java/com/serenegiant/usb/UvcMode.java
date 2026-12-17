/*
 * Copyright (c) 2014-2017 saki t_saki@serenegiant.com
 * Licensed under the Apache License, Version 2.0.
 */
package com.serenegiant.usb;

import java.util.Arrays;

/** An immutable MJPEG/YUY2 capability or a precisely negotiated mode. */
public final class UvcMode {
    public static final int MAX_WIDTH = 3840;
    public static final int MAX_HEIGHT = 2160;
    public static final int PREVIEW_POOL_SLOTS = 4;

    public enum Format { YUY2, MJPEG }
    public enum IntervalKind { CONTINUOUS, DISCRETE }

    private final Format format;
    private final int formatIndex;
    private final int frameIndex;
    private final int widthPx;
    private final int heightPx;
    private final IntervalKind intervalKind;
    private final int interval100ns;
    private final Integer defaultInterval100ns;
    private final Integer minInterval100ns;
    private final Integer maxInterval100ns;
    private final Integer stepInterval100ns;
    private final int[] supportedIntervals100ns;
    private final Long maxFrameBufferBytes;

    /**
     * Constructor used by JNI and tests. Zero denotes an absent optional descriptor value.
     * format: 0=YUY2, 1=MJPEG; intervalKind: 0=continuous, 1=discrete.
     */
    public UvcMode(int format, int formatIndex, int frameIndex, int widthPx, int heightPx,
            int intervalKind, int interval100ns, int default100ns, int min100ns,
            int max100ns, int step100ns, int[] supported100ns, long maxFrameBufferBytes) {
        if (format == 0) {
            this.format = Format.YUY2;
        } else if (format == 1) {
            this.format = Format.MJPEG;
        } else {
            throw new IllegalArgumentException("unsupported format: " + format);
        }
        if (formatIndex < 1 || formatIndex > 255 || frameIndex < 1 || frameIndex > 255) {
            throw new IllegalArgumentException("format/frame index must be in 1..255");
        }
        if (widthPx <= 0 || heightPx <= 0 || widthPx > MAX_WIDTH || heightPx > MAX_HEIGHT) {
            throw new IllegalArgumentException("invalid or oversized frame dimensions");
        }
        if (interval100ns <= 0) {
            throw new IllegalArgumentException("interval100ns must be positive");
        }
        if (default100ns < 0 || min100ns < 0 || max100ns < 0 || step100ns < 0
                || maxFrameBufferBytes < 0) {
            throw new IllegalArgumentException("negative descriptor value");
        }
        this.formatIndex = formatIndex;
        this.frameIndex = frameIndex;
        this.widthPx = widthPx;
        this.heightPx = heightPx;
        this.interval100ns = interval100ns;
        this.defaultInterval100ns = default100ns > 0 ? default100ns : null;
        this.maxFrameBufferBytes = maxFrameBufferBytes > 0 ? maxFrameBufferBytes : null;

        if (intervalKind == 1) {
            if (supported100ns == null || supported100ns.length == 0) {
                throw new IllegalArgumentException("discrete mode requires intervals");
            }
            this.supportedIntervals100ns = supported100ns.clone();
            boolean selectedFound = false;
            for (int value : this.supportedIntervals100ns) {
                if (value <= 0) {
                    throw new IllegalArgumentException("discrete interval must be positive");
                }
                selectedFound |= value == interval100ns;
            }
            if (!selectedFound) {
                throw new IllegalArgumentException("selected interval is not advertised");
            }
            this.intervalKind = IntervalKind.DISCRETE;
            this.minInterval100ns = null;
            this.maxInterval100ns = null;
            this.stepInterval100ns = null;
        } else if (intervalKind == 0) {
            if ((supported100ns != null && supported100ns.length != 0)
                    || min100ns <= 0 || max100ns < min100ns) {
                throw new IllegalArgumentException("invalid continuous interval range");
            }
            if (interval100ns < min100ns || interval100ns > max100ns
                    || (step100ns > 0 && (interval100ns - min100ns) % step100ns != 0)) {
                throw new IllegalArgumentException("selected interval is outside the descriptor");
            }
            this.intervalKind = IntervalKind.CONTINUOUS;
            this.supportedIntervals100ns = new int[0];
            this.minInterval100ns = min100ns;
            this.maxInterval100ns = max100ns;
            this.stepInterval100ns = step100ns;
        } else {
            throw new IllegalArgumentException("unsupported interval kind: " + intervalKind);
        }
    }

    /** Returns the same real frame descriptor with another advertised interval. */
    public UvcMode withInterval100ns(int value) {
        return new UvcMode(format == Format.MJPEG ? 1 : 0, formatIndex, frameIndex,
                widthPx, heightPx, intervalKind == IntervalKind.DISCRETE ? 1 : 0,
                value, defaultInterval100ns != null ? defaultInterval100ns : 0,
                minInterval100ns != null ? minInterval100ns : 0,
                maxInterval100ns != null ? maxInterval100ns : 0,
                stepInterval100ns != null ? stepInterval100ns : 0,
                supportedIntervals100ns, maxFrameBufferBytes != null ? maxFrameBufferBytes : 0);
    }

    /** Conservative bytes for four preview slots; libuvc and Surface allocations are excluded. */
    public long estimatePreviewPoolBytes() {
        long pixels = (long) widthPx * heightPx;
        long slotBytes = Math.max(maxFrameBufferBytes != null ? maxFrameBufferBytes : 0L,
                Math.max(pixels * 2L, pixels * 4L));
        return Math.multiplyExact(slotBytes, (long) PREVIEW_POOL_SLOTS);
    }

    public Format getFormat() { return format; }
    public int getFormatIndex() { return formatIndex; }
    public int getFrameIndex() { return frameIndex; }
    public int getWidthPx() { return widthPx; }
    public int getHeightPx() { return heightPx; }
    public IntervalKind getIntervalKind() { return intervalKind; }
    public int getInterval100ns() { return interval100ns; }
    public Integer getDefaultInterval100ns() { return defaultInterval100ns; }
    public Integer getMinInterval100ns() { return minInterval100ns; }
    public Integer getMaxInterval100ns() { return maxInterval100ns; }
    public Integer getStepInterval100ns() { return stepInterval100ns; }
    public int[] getSupportedIntervals100ns() { return supportedIntervals100ns.clone(); }
    public Long getMaxFrameBufferBytes() { return maxFrameBufferBytes; }
    public long getFpsMilli() { return 10_000_000_000L / interval100ns; }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof UvcMode)) return false;
        UvcMode that = (UvcMode) other;
        return format == that.format && formatIndex == that.formatIndex
                && frameIndex == that.frameIndex && widthPx == that.widthPx
                && heightPx == that.heightPx && intervalKind == that.intervalKind
                && interval100ns == that.interval100ns
                && equalObjects(defaultInterval100ns, that.defaultInterval100ns)
                && equalObjects(minInterval100ns, that.minInterval100ns)
                && equalObjects(maxInterval100ns, that.maxInterval100ns)
                && equalObjects(stepInterval100ns, that.stepInterval100ns)
                && Arrays.equals(supportedIntervals100ns, that.supportedIntervals100ns)
                && equalObjects(maxFrameBufferBytes, that.maxFrameBufferBytes);
    }

    private static boolean equalObjects(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }

    @Override
    public int hashCode() {
        int result = format.hashCode();
        result = 31 * result + formatIndex;
        result = 31 * result + frameIndex;
        result = 31 * result + widthPx;
        result = 31 * result + heightPx;
        result = 31 * result + intervalKind.hashCode();
        result = 31 * result + interval100ns;
        result = 31 * result + Arrays.hashCode(supportedIntervals100ns);
        result = 31 * result + (maxFrameBufferBytes != null ? maxFrameBufferBytes.hashCode() : 0);
        return result;
    }

    @Override
    public String toString() {
        return format + " " + widthPx + "x" + heightPx + " interval100ns=" + interval100ns
                + " formatIndex=" + formatIndex + " frameIndex=" + frameIndex;
    }
}
