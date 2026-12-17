package com.cameratest.core;

/** Immutable aggregate. Unknown counters make partial sums explicit. */
public final class AggregateBandwidth {
    private final long theoreticalBps;
    private final long measuredBps;
    private final int unknownTheoreticalCount;
    private final int unknownMeasuredCount;
    private final Long referenceRateBps;
    private final Double theoreticalRatio;
    private final Double measuredRatio;
    private final BandwidthRisk risk;

    AggregateBandwidth(long theoreticalBps, long measuredBps, int unknownTheoreticalCount,
                       int unknownMeasuredCount, Long referenceRateBps,
                       Double theoreticalRatio, Double measuredRatio, BandwidthRisk risk) {
        this.theoreticalBps = theoreticalBps;
        this.measuredBps = measuredBps;
        this.unknownTheoreticalCount = unknownTheoreticalCount;
        this.unknownMeasuredCount = unknownMeasuredCount;
        this.referenceRateBps = referenceRateBps;
        this.theoreticalRatio = theoreticalRatio;
        this.measuredRatio = measuredRatio;
        this.risk = risk;
    }

    public long getTheoreticalBps() {
        return theoreticalBps;
    }

    public long getMeasuredBps() {
        return measuredBps;
    }

    public int getUnknownTheoreticalCount() {
        return unknownTheoreticalCount;
    }

    public int getUnknownMeasuredCount() {
        return unknownMeasuredCount;
    }

    public Long getReferenceRateBps() {
        return referenceRateBps;
    }

    public Double getTheoreticalRatio() {
        return theoreticalRatio;
    }

    public Double getMeasuredRatio() {
        return measuredRatio;
    }

    public BandwidthRisk getRisk() {
        return risk;
    }
}
