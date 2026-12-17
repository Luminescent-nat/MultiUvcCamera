package com.serenegiant.usb;

import org.junit.Test;

import static org.junit.Assert.*;

public class UvcStatsTest {
    @Test
    public void validCumulativeSnapshotPreservesRawByteMeasurements() {
        UvcStats stats = new UvcStats(10, 20, 6, 4, 2, 123456,
                true, 30000, 1, 19);
        assertEquals(10, stats.getWindowStartMonoNs());
        assertEquals(20, stats.getWindowEndMonoNs());
        assertEquals(6, stats.getFramesReceived());
        assertEquals(4, stats.getFramesRendered());
        assertEquals(2, stats.getFramesDropped());
        assertEquals(123456, stats.getActualBytesSum());
        assertTrue(stats.isByteMeasurementValid());
        assertEquals(Long.valueOf(30000), stats.getMaxFrameBytes());
        assertEquals(1, stats.getNativeErrorCount());
        assertEquals(19, stats.getLastFrameMonoNs());
    }

    @Test
    public void invalidMeasurementIsExplicitAndZeroMaximumIsUnavailable() {
        UvcStats stats = new UvcStats(0, 1, 1, 0, 0, 0, false, 0, 1, 1);
        assertFalse(stats.isByteMeasurementValid());
        assertNull(stats.getMaxFrameBytes());
    }

    @Test
    public void acceptsCounterUpperBoundWithoutOverflow() {
        UvcStats stats = new UvcStats(0, Long.MAX_VALUE, Long.MAX_VALUE,
                Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, true,
                Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE);
        assertEquals(Long.MAX_VALUE, stats.getActualBytesSum());
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsBackwardsWindow() {
        new UvcStats(2, 1, 0, 0, 0, 0, true, 0, 0, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNegativeFrames() {
        new UvcStats(0, 1, -1, 0, 0, 0, true, 0, 0, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNegativeBytes() {
        new UvcStats(0, 1, 0, 0, 0, -1, true, 0, 0, 0);
    }
}
