package com.cameratest.multicam;

import com.cameratest.core.BandwidthCalculator;
import com.cameratest.core.BandwidthSample;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;

public final class BandwidthSummaryTest {
    @Test public void allCompressedChannelsShowPendingInsteadOfZero() {
        assertEquals("待测", CameraController.theoreticalSummary(BandwidthCalculator.aggregate(
                Arrays.asList(new BandwidthSample(1, null, 1_000_000L),
                        new BandwidthSample(2, null, 2_000_000L)), null)));
    }

    @Test public void emptyAggregateShowsPending() {
        assertEquals("待测", CameraController.theoreticalSummary(
                BandwidthCalculator.aggregate(Collections.<BandwidthSample>emptyList(), null)));
    }

    @Test public void mixedKnownAndUnknownMarksPartialSum() {
        assertEquals("995.33 Mbps（含待测）", CameraController.theoreticalSummary(BandwidthCalculator.aggregate(
                Arrays.asList(new BandwidthSample(1, 995_328_000L, null),
                        new BandwidthSample(2, null, null)), null)));
    }

    @Test public void fullyKnownAggregateHasNoPendingMarker() {
        assertEquals("995.33 Mbps", CameraController.theoreticalSummary(BandwidthCalculator.aggregate(
                Collections.singletonList(new BandwidthSample(1, 995_328_000L, null)), null)));
    }
}
