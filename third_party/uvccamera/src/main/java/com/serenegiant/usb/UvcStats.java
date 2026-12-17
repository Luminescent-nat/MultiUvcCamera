/*
 * Copyright (c) 2014-2017 saki t_saki@serenegiant.com
 * Licensed under the Apache License, Version 2.0.
 */
package com.serenegiant.usb;

/** Immutable cumulative native statistics. No image buffer crosses JNI. */
public final class UvcStats {
    private final long windowStartMonoNs;
    private final long windowEndMonoNs;
    private final long framesReceived;
    private final long framesRendered;
    private final long framesDropped;
    private final long actualBytesSum;
    private final boolean byteMeasurementValid;
    private final Long maxFrameBytes;
    private final long nativeErrorCount;
    private final long lastFrameMonoNs;

    /** Constructor used by JNI and tests. maxFrameBytes=0 means unavailable. */
    public UvcStats(long windowStartMonoNs, long windowEndMonoNs, long framesReceived,
            long framesRendered, long framesDropped, long actualBytesSum,
            boolean byteMeasurementValid, long maxFrameBytes, long nativeErrorCount,
            long lastFrameMonoNs) {
        if (windowStartMonoNs < 0 || windowEndMonoNs < windowStartMonoNs
                || framesReceived < 0 || framesRendered < 0 || framesDropped < 0
                || actualBytesSum < 0 || maxFrameBytes < 0 || nativeErrorCount < 0
                || lastFrameMonoNs < 0) {
            throw new IllegalArgumentException("invalid native statistics");
        }
        this.windowStartMonoNs = windowStartMonoNs;
        this.windowEndMonoNs = windowEndMonoNs;
        this.framesReceived = framesReceived;
        this.framesRendered = framesRendered;
        this.framesDropped = framesDropped;
        this.actualBytesSum = actualBytesSum;
        this.byteMeasurementValid = byteMeasurementValid;
        this.maxFrameBytes = maxFrameBytes > 0 ? maxFrameBytes : null;
        this.nativeErrorCount = nativeErrorCount;
        this.lastFrameMonoNs = lastFrameMonoNs;
    }

    public long getWindowStartMonoNs() { return windowStartMonoNs; }
    public long getWindowEndMonoNs() { return windowEndMonoNs; }
    public long getFramesReceived() { return framesReceived; }
    public long getFramesRendered() { return framesRendered; }
    public long getFramesDropped() { return framesDropped; }
    public long getActualBytesSum() { return actualBytesSum; }
    public boolean isByteMeasurementValid() { return byteMeasurementValid; }
    public Long getMaxFrameBytes() { return maxFrameBytes; }
    public long getNativeErrorCount() { return nativeErrorCount; }
    public long getLastFrameMonoNs() { return lastFrameMonoNs; }
}
