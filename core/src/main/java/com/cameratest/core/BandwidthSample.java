package com.cameratest.core;

/** One channel's separately known or unknown theoretical/measured rates. */
public final class BandwidthSample {
    private final int channelId;
    private final Long theoreticalBps;
    private final Long measuredBps;

    public BandwidthSample(int channelId, Long theoreticalBps, Long measuredBps) {
        if (channelId < 1 || channelId > ConfigValidator.MAX_CHANNELS) {
            throw new IllegalArgumentException("channelId must be in 1..6");
        }
        if (theoreticalBps != null && theoreticalBps < 0
                || measuredBps != null && measuredBps < 0) {
            throw new IllegalArgumentException("rates cannot be negative");
        }
        this.channelId = channelId;
        this.theoreticalBps = theoreticalBps;
        this.measuredBps = measuredBps;
    }

    public int getChannelId() {
        return channelId;
    }

    public Long getTheoreticalBps() {
        return theoreticalBps;
    }

    public Long getMeasuredBps() {
        return measuredBps;
    }
}
