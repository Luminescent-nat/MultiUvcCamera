package com.cameratest.core;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MemoryBudgetTest {
    @Test
    public void fourKYuy2AndRgbxSizesAreExact() {
        VideoMode mode = ModelTest.mode(Format.YUY2, 3840, 2160, 333333);
        assertEquals(16_588_800L, MemoryBudget.yuy2FrameBytes(mode));
        assertEquals(33_177_600L, MemoryBudget.rgbxFrameBytes(mode));
    }

    @Test
    public void mjpegStillNeedsDecodedRgbxBudget() {
        VideoMode mode = ModelTest.mode(Format.MJPEG, 3840, 2160, 333333);
        assertEquals(33_177_600L, MemoryBudget.rgbxFrameBytes(mode));
    }

    @Test(expected = ArithmeticException.class)
    public void hugeFrameCalculationOverflowIsReported() {
        MemoryBudget.frameBytes(Integer.MAX_VALUE, Integer.MAX_VALUE, 4L);
    }

    @Test(expected = IllegalArgumentException.class)
    public void invalidDimensionsRejected() {
        MemoryBudget.frameBytes(0, 2160, 2L);
    }

    @Test(expected = IllegalArgumentException.class)
    public void yuy2CalculationRejectsMjpeg() {
        MemoryBudget.yuy2FrameBytes(ModelTest.mode(Format.MJPEG, 640, 480, 333333));
    }

    @Test
    public void exactlyAtPerChannelAndTotalBudgetAccepted() {
        MemoryBudget.BudgetDecision decision = MemoryBudget.evaluate(
                Arrays.asList(40L, 60L), 60L, 100L);
        assertTrue(decision.isAccepted());
        assertEquals(100L, decision.getTotalRequiredBytes());
        assertEquals(-1, decision.getExceededChannelIndex());
    }

    @Test
    public void oneByteOverPerChannelBudgetRejectedWithoutChangingOtherChannels() {
        MemoryBudget.BudgetDecision decision = MemoryBudget.evaluate(
                Arrays.asList(40L, 61L), 60L, 1000L);
        assertFalse(decision.isAccepted());
        assertEquals(1, decision.getExceededChannelIndex());
        assertFalse(decision.isTotalExceeded());
        assertEquals(101L, decision.getTotalRequiredBytes());
    }

    @Test
    public void oneByteOverTotalBudgetRejected() {
        MemoryBudget.BudgetDecision decision = MemoryBudget.evaluate(
                Arrays.asList(40L, 61L), 100L, 100L);
        assertFalse(decision.isAccepted());
        assertTrue(decision.isTotalExceeded());
    }

    @Test
    public void multipleChannelsAreSummedInLong() {
        MemoryBudget.BudgetDecision decision = MemoryBudget.evaluate(
                Arrays.asList(16_588_800L, 33_177_600L, 33_177_600L),
                80L * 1024L * 1024L, 192L * 1024L * 1024L);
        assertTrue(decision.isAccepted());
        assertEquals(82_944_000L, decision.getTotalRequiredBytes());
    }

    @Test
    public void aggregateLongOverflowIsSafeAndRejected() {
        MemoryBudget.BudgetDecision decision = MemoryBudget.evaluate(
                Arrays.asList(Long.MAX_VALUE, 1L), Long.MAX_VALUE, Long.MAX_VALUE);
        assertFalse(decision.isAccepted());
        assertTrue(decision.isOverflow());
        assertEquals(Long.MAX_VALUE, decision.getTotalRequiredBytes());
    }

    @Test(expected = IllegalArgumentException.class)
    public void negativeChannelRequirementRejected() {
        MemoryBudget.evaluate(Collections.singletonList(-1L), 10L, 10L);
    }
}
