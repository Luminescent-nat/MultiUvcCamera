package com.cameratest.multicam;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public final class CameraStatsTest {
    @Test public void computesMeasuredFpsAndCompressedBytes() {
        CameraBackend.Stats stats = new CameraBackend.Stats(1_000_000_000L, 2_000_000_000L,
                30, 28, 2, 300_000, true, 12_000L, 30, 2_000_000_000L, 0);
        assertEquals(30d, stats.measuredFps(), 0.0001d);
        assertEquals(Long.valueOf(2_400_000L), stats.measuredBitrateBps());
    }

    @Test public void invalidBytesNeverBecomeZeroBitrate() {
        CameraBackend.Stats stats = new CameraBackend.Stats(0, 1_000_000_000L,
                30, 0, 0, 0, false, null, 30, 0, 1);
        assertNull(stats.measuredBitrateBps());
        assertEquals(30d, stats.measuredFps(), 0.0001d);
    }

    @Test public void shortOrSingleFrameWindowStaysSampling() {
        CameraBackend.Stats stats = new CameraBackend.Stats(0, 400_000_000L,
                1, 0, 0, 1000, true, 1000L, 1, 0, 0);
        assertNull(stats.measuredFps());
        assertNull(stats.measuredBitrateBps());
    }

    @Test public void negativeElapsedCannotProduceRate() {
        CameraBackend.Stats stats = new CameraBackend.Stats(2_000_000_000L, 1_000_000_000L,
                30, 30, 0, 3000, true, 100L, 30, 0, 0);
        assertNull(stats.measuredFps());
        assertNull(stats.measuredBitrateBps());
    }
}
