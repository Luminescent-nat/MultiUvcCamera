package com.cameratest.core;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class BandwidthCalculatorTest {
    @Test
    public void yuy2At1080p30IsExact995328000Bps() {
        Long bps = BandwidthCalculator.theoreticalBps(
                ModelTest.mode(Format.YUY2, 1920, 1080, 333333));
        assertEquals(Long.valueOf(995_328_000L), bps);
    }

    @Test
    public void yuy2At4K60DoesNotUseOverflowingIntArithmetic() {
        Long bps = BandwidthCalculator.theoreticalBps(
                ModelTest.mode(Format.YUY2, 3840, 2160, 166667));
        assertEquals(Long.valueOf(7_962_624_000L), bps);
    }

    @Test
    public void mjpegTheoreticalRateIsUnknown() {
        assertNull(BandwidthCalculator.theoreticalBps(
                ModelTest.mode(Format.MJPEG, 1920, 1080, 333333)));
    }

    @Test
    public void emptyWindowHasNoMeasurement() {
        WindowStats stats = new BandwidthCalculator.SlidingWindow().snapshot(1_000_000_000L);
        assertEquals(0L, stats.getFramesReceived());
        assertNull(stats.getMeasuredBitrateBps());
        assertNull(stats.getPreviewFpsMilli());
        assertTrue(stats.isByteMeasurementValid());
    }

    @Test
    public void singleFrameStaysSampling() {
        BandwidthCalculator.SlidingWindow window = new BandwidthCalculator.SlidingWindow();
        window.record(1_000_000_000L, 1000L);
        WindowStats stats = window.snapshot(2_000_000_000L);
        assertEquals(1L, stats.getFramesReceived());
        assertNull(stats.getMeasuredBitrateBps());
        assertNull(stats.getPreviewFpsMilli());
        assertEquals(Long.valueOf(1000L), stats.getAverageFrameBytes());
        assertEquals(Long.valueOf(1000L), stats.getMaxFrameBytes());
    }

    @Test
    public void lessThan500MsStaysSampling() {
        BandwidthCalculator.SlidingWindow window = new BandwidthCalculator.SlidingWindow();
        window.record(0L, 1000L);
        window.record(499_999_999L, 1000L);
        assertNull(window.snapshot(499_999_999L).getMeasuredBitrateBps());
    }

    @Test
    public void fiveSecondWindowComputesFpsBytesAndBitrate() {
        BandwidthCalculator.SlidingWindow window = new BandwidthCalculator.SlidingWindow();
        window.record(0L, 1000L);
        window.record(1_000_000_000L, 2000L);
        window.record(2_000_000_000L, 3000L);
        WindowStats stats = window.snapshot(2_000_000_000L);
        assertEquals(3L, stats.getFramesReceived());
        assertEquals(Long.valueOf(1500L), stats.getPreviewFpsMilli());
        assertEquals(Long.valueOf(24_000L), stats.getMeasuredBitrateBps());
        assertEquals(Long.valueOf(2000L), stats.getAverageFrameBytes());
        assertEquals(Long.valueOf(3000L), stats.getMaxFrameBytes());
        assertTrue(stats.isByteMeasurementValid());
    }

    @Test
    public void invalidBytesKeepFrameAndFpsButMakeBitrateUnknown() {
        BandwidthCalculator.SlidingWindow window = new BandwidthCalculator.SlidingWindow();
        window.record(0L, 1000L);
        window.record(1_000_000_000L, -1L);
        WindowStats stats = window.snapshot(1_000_000_000L);
        assertEquals(2L, stats.getFramesReceived());
        assertEquals(Long.valueOf(2000L), stats.getPreviewFpsMilli());
        assertNull(stats.getMeasuredBitrateBps());
        assertFalse(stats.isByteMeasurementValid());
        assertEquals(Long.valueOf(1000L), stats.getMaxFrameBytes());
    }

    @Test
    public void nullAndZeroBytesAreUnavailableNotZeroBitrate() {
        for (Long invalid : Arrays.asList(null, 0L)) {
            BandwidthCalculator.SlidingWindow window = new BandwidthCalculator.SlidingWindow();
            window.record(0L, 1000L);
            window.record(1_000_000_000L, invalid);
            WindowStats stats = window.snapshot(1_000_000_000L);
            assertNull(stats.getMeasuredBitrateBps());
            assertFalse(stats.isByteMeasurementValid());
        }
    }

    @Test
    public void framesOlderThanFiveSecondsAreRemoved() {
        BandwidthCalculator.SlidingWindow window = new BandwidthCalculator.SlidingWindow();
        window.record(0L, 1000L);
        window.record(1_000_000_000L, 1000L);
        window.record(6_000_000_000L, 1000L);
        WindowStats boundary = window.snapshot(6_000_000_000L);
        assertEquals(2L, boundary.getFramesReceived());
        assertEquals(Long.valueOf(3200L), boundary.getMeasuredBitrateBps());

        WindowStats crossed = window.snapshot(6_000_000_001L);
        assertEquals(1L, crossed.getFramesReceived());
        assertNull(crossed.getMeasuredBitrateBps());
    }

    @Test
    public void invalidByteFrameRecoveryAfterItLeavesWindow() {
        BandwidthCalculator.SlidingWindow window = new BandwidthCalculator.SlidingWindow();
        window.record(0L, null);
        window.record(1_000_000_000L, 1000L);
        window.record(6_000_000_000L, 1000L);
        WindowStats stats = window.snapshot(6_000_000_000L);
        assertTrue(stats.isByteMeasurementValid());
        assertEquals(2L, stats.getFramesReceived());
        assertEquals(Long.valueOf(3200L), stats.getMeasuredBitrateBps());
    }

    @Test(expected = IllegalArgumentException.class)
    public void outOfOrderFrameRejected() {
        BandwidthCalculator.SlidingWindow window = new BandwidthCalculator.SlidingWindow();
        window.record(2L, 100L);
        window.record(1L, 100L);
    }

    @Test(expected = IllegalArgumentException.class)
    public void negativeTimestampRejected() {
        new BandwidthCalculator.SlidingWindow().record(-1L, 100L);
    }

    @Test
    public void aggregateCountsUnknownAndOnlySumsKnownValues() {
        AggregateBandwidth aggregate = BandwidthCalculator.aggregate(Arrays.asList(
                new BandwidthSample(1, 100L, 50L),
                new BandwidthSample(2, null, null),
                new BandwidthSample(3, 200L, 25L)), null);
        assertEquals(300L, aggregate.getTheoreticalBps());
        assertEquals(75L, aggregate.getMeasuredBps());
        assertEquals(1, aggregate.getUnknownTheoreticalCount());
        assertEquals(1, aggregate.getUnknownMeasuredCount());
        assertNull(aggregate.getTheoreticalRatio());
        assertEquals(BandwidthRisk.Level.UNKNOWN, aggregate.getRisk().getLevel());
    }

    @Test
    public void riskThresholdsInclude70And90ButOverRequiresAbove100() {
        assertEquals(BandwidthRisk.Level.NOTICE,
                aggregateAt(70L).getRisk().getLevel());
        assertEquals(BandwidthRisk.Level.HIGH,
                aggregateAt(90L).getRisk().getLevel());
        assertEquals(BandwidthRisk.Level.HIGH,
                aggregateAt(100L).getRisk().getLevel());
        assertEquals(BandwidthRisk.Level.OVER_REFERENCE,
                aggregateAt(101L).getRisk().getLevel());
        assertEquals(BandwidthRisk.Level.NORMAL,
                aggregateAt(69L).getRisk().getLevel());
    }

    @Test
    public void riskIsNeverHardwareDiagnosis() {
        assertFalse(aggregateAt(200L).getRisk().isDiagnosis());
    }

    @Test
    public void allUnknownRatesHaveNullRatiosRatherThanFalseZeroLoad() {
        AggregateBandwidth result = BandwidthCalculator.aggregate(
                Collections.singletonList(new BandwidthSample(1, null, null)), 100L);
        assertNull(result.getTheoreticalRatio());
        assertNull(result.getMeasuredRatio());
        assertEquals(BandwidthRisk.Level.UNKNOWN, result.getRisk().getLevel());
    }

    @Test(expected = IllegalArgumentException.class)
    public void invalidReferenceRateRejected() {
        BandwidthCalculator.aggregate(Collections.<BandwidthSample>emptyList(), 0L);
    }

    private static AggregateBandwidth aggregateAt(long theoretical) {
        return BandwidthCalculator.aggregate(Collections.singletonList(
                new BandwidthSample(1, theoretical, null)), 100L);
    }
}
