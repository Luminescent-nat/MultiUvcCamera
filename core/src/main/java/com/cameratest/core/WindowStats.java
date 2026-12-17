package com.cameratest.core;

/** Immutable five-second window snapshot; null rates mean sampling or unavailable bytes. */
public final class WindowStats {
    private final long windowStartMonoNs;
    private final long windowEndMonoNs;
    private final long framesReceived;
    private final Long previewFpsMilli;
    private final Long averageFrameBytes;
    private final Long maxFrameBytes;
    private final Long measuredBitrateBps;
    private final boolean byteMeasurementValid;

    WindowStats(long windowStartMonoNs, long windowEndMonoNs, long framesReceived,
                Long previewFpsMilli, Long averageFrameBytes, Long maxFrameBytes,
                Long measuredBitrateBps, boolean byteMeasurementValid) {
        this.windowStartMonoNs = windowStartMonoNs;
        this.windowEndMonoNs = windowEndMonoNs;
        this.framesReceived = framesReceived;
        this.previewFpsMilli = previewFpsMilli;
        this.averageFrameBytes = averageFrameBytes;
        this.maxFrameBytes = maxFrameBytes;
        this.measuredBitrateBps = measuredBitrateBps;
        this.byteMeasurementValid = byteMeasurementValid;
    }

    public long getWindowStartMonoNs() {
        return windowStartMonoNs;
    }

    public long getWindowEndMonoNs() {
        return windowEndMonoNs;
    }

    public long getFramesReceived() {
        return framesReceived;
    }

    public Long getPreviewFpsMilli() {
        return previewFpsMilli;
    }

    public Long getAverageFrameBytes() {
        return averageFrameBytes;
    }

    public Long getMaxFrameBytes() {
        return maxFrameBytes;
    }

    public Long getMeasuredBitrateBps() {
        return measuredBitrateBps;
    }

    public boolean isByteMeasurementValid() {
        return byteMeasurementValid;
    }
}
