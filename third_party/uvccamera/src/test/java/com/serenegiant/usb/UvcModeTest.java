package com.serenegiant.usb;

import org.junit.Test;

import static org.junit.Assert.*;

public class UvcModeTest {
    private static UvcMode discrete(int selected) {
        return new UvcMode(1, 2, 3, 1920, 1080, 1, selected,
                333667, 0, 0, 0, new int[]{166833, 333667, 666667}, 4 * 1024 * 1024);
    }

    @Test
    public void discreteModePreservesDescriptorAnd2997Fps() {
        UvcMode mode = discrete(333667);
        assertEquals(UvcMode.Format.MJPEG, mode.getFormat());
        assertEquals(2, mode.getFormatIndex());
        assertEquals(3, mode.getFrameIndex());
        assertEquals(29970, mode.getFpsMilli());
        assertEquals(Integer.valueOf(333667), mode.getDefaultInterval100ns());
        assertNull(mode.getMinInterval100ns());
        assertArrayEquals(new int[]{166833, 333667, 666667}, mode.getSupportedIntervals100ns());
        assertEquals(Long.valueOf(4 * 1024 * 1024), mode.getMaxFrameBufferBytes());
    }

    @Test
    public void intervalsAreDefensivelyCopiedAndSelectionIsExact() {
        UvcMode mode = discrete(333667);
        int[] exposed = mode.getSupportedIntervals100ns();
        exposed[0] = 1;
        assertEquals(166833, mode.getSupportedIntervals100ns()[0]);
        assertEquals(discrete(166833), mode.withInterval100ns(166833));
    }

    @Test(expected = IllegalArgumentException.class)
    public void discreteModeRejectsUnadvertisedSelection() {
        discrete(12345);
    }

    @Test(expected = IllegalArgumentException.class)
    public void changingToUnadvertisedSelectionFails() {
        discrete(333667).withInterval100ns(12345);
    }

    @Test
    public void continuousModeWithZeroStepDoesNotInventDiscreteValues() {
        UvcMode mode = new UvcMode(0, 1, 1, 1280, 720, 0, 350000,
                333333, 333333, 666666, 0, null, 1280L * 720 * 2);
        assertEquals(UvcMode.IntervalKind.CONTINUOUS, mode.getIntervalKind());
        assertEquals(0, mode.getSupportedIntervals100ns().length);
        assertEquals(Integer.valueOf(0), mode.getStepInterval100ns());
        assertEquals(350000, mode.withInterval100ns(350000).getInterval100ns());
    }

    @Test(expected = IllegalArgumentException.class)
    public void continuousModeRejectsMisalignedInterval() {
        new UvcMode(0, 1, 1, 640, 480, 0, 340000,
                333333, 333333, 666666, 10000, null, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void continuousModeRejectsIntervalOutsideRange() {
        new UvcMode(0, 1, 1, 640, 480, 0, 700000,
                333333, 333333, 666666, 0, null, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsMoreThan4K() {
        new UvcMode(1, 1, 1, 4096, 2160, 1, 333667,
                333667, 0, 0, 0, new int[]{333667}, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsInvalidFormatIndex() {
        new UvcMode(1, 0, 1, 640, 480, 1, 333667,
                333667, 0, 0, 0, new int[]{333667}, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsZeroDiscreteInterval() {
        new UvcMode(1, 1, 1, 640, 480, 1, 333667,
                333667, 0, 0, 0, new int[]{0, 333667}, 0);
    }

    @Test
    public void poolEstimateIncludesRgbxAndAllFourSlots() {
        UvcMode mode = new UvcMode(1, 1, 1, 1280, 720, 1, 333667,
                333667, 0, 0, 0, new int[]{333667}, 1);
        assertEquals(14_745_600L, mode.estimatePreviewPoolBytes());
        UvcMode hugeDescriptor = new UvcMode(1, 1, 1, 640, 480, 1, 333667,
                333667, 0, 0, 0, new int[]{333667}, 10_000_000);
        assertEquals(40_000_000L, hugeDescriptor.estimatePreviewPoolBytes());
    }

    @Test
    public void fourKPoolBudgetIsReportedNotSilentlyReduced() {
        UvcMode mode = new UvcMode(0, 1, 1, 3840, 2160, 1, 333667,
                333667, 0, 0, 0, new int[]{333667}, 0);
        assertEquals(132_710_400L, mode.estimatePreviewPoolBytes());
    }
}
