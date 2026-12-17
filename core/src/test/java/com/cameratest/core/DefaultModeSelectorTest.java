package com.cameratest.core;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class DefaultModeSelectorTest {
    private final DefaultModeSelector selector = new DefaultModeSelector();

    @Test
    public void selectsRealConservativeMjpegMode() {
        VideoMode small = ModelTest.mode(Format.MJPEG, 640, 480, 333333);
        VideoMode large = ModelTest.mode(Format.MJPEG, 1280, 720, 333333);
        VideoMode yuy2 = ModelTest.mode(Format.YUY2, 320, 240, 333333);
        CapabilitySet capabilities = capabilities(Arrays.asList(large, yuy2, small));
        assertSame(small, selector.selectDefault(capabilities));
    }

    @Test
    public void sameSizeChoosesLowerRealFrameRate() {
        VideoMode fps60 = ModelTest.mode(Format.MJPEG, 640, 480, 166667);
        VideoMode fps30 = ModelTest.mode(Format.MJPEG, 640, 480, 333333);
        assertSame(fps30, selector.selectDefault(capabilities(Arrays.asList(fps60, fps30))));
    }

    @Test
    public void noMjpegDoesNotFallBackToYuy2() {
        assertNull(selector.selectDefault(capabilities(Collections.singletonList(
                ModelTest.mode(Format.YUY2, 640, 480, 333333)))));
    }

    @Test
    public void over720pDoesNotSilentlySelectIt() {
        assertNull(selector.selectDefault(capabilities(Collections.singletonList(
                ModelTest.mode(Format.MJPEG, 1920, 1080, 333333)))));
    }

    @Test
    public void over30FpsOnlyDoesNotSilentlySelectIt() {
        assertNull(selector.selectDefault(capabilities(Collections.singletonList(
                ModelTest.mode(Format.MJPEG, 640, 480, 166667)))));
    }

    @Test
    public void emptyCapabilitiesReturnExplicitNoMatch() {
        assertNull(selector.selectDefault(capabilities(Collections.<VideoMode>emptyList())));
    }

    @Test
    public void frameRatesCascadeByFormatAndSizeWithoutThirtyFpsCap() {
        VideoMode mjpeg30 = ModelTest.mode(Format.MJPEG, 1280, 720, 333333);
        VideoMode mjpeg60 = ModelTest.mode(Format.MJPEG, 1280, 720, 166667);
        VideoMode yuy15 = ModelTest.mode(Format.YUY2, 1280, 720, 666667);
        VideoMode otherSize = ModelTest.mode(Format.MJPEG, 640, 480, 100000);
        CapabilitySet capabilities = capabilities(
                Arrays.asList(mjpeg30, mjpeg60, yuy15, otherSize));

        List<FrameInterval> mjpeg = selector.frameIntervalsFor(
                capabilities, Format.MJPEG, 1280, 720);
        assertEquals(2, mjpeg.size());
        assertEquals(60000L, mjpeg.get(0).getFpsMilli());
        assertEquals(30000L, mjpeg.get(1).getFpsMilli());
        assertEquals(1, selector.frameIntervalsFor(
                capabilities, Format.YUY2, 1280, 720).size());
    }

    @Test
    public void exactSizeCascadeReturnsEmptyForUndeclaredCombination() {
        CapabilitySet capabilities = capabilities(Collections.singletonList(
                ModelTest.mode(Format.MJPEG, 640, 480, 333333)));
        assertTrue(selector.frameIntervalsFor(capabilities, Format.MJPEG, 800, 600).isEmpty());
    }

    @Test
    public void continuousStepZeroIsPassedThroughWithoutFabricatedFpsList() {
        FrameInterval continuous = FrameInterval.continuous(333667, 333667,
                166667, 666667, 0);
        VideoMode mode = new VideoMode(Format.MJPEG, 1, 1, 640, 480, continuous, null);
        List<FrameInterval> intervals = selector.frameIntervalsFor(
                capabilities(Collections.singletonList(mode)), Format.MJPEG, 640, 480);
        assertEquals(1, intervals.size());
        assertTrue(intervals.get(0).getSupported100ns().isEmpty());
        assertEquals(Integer.valueOf(0), intervals.get(0).getStep100ns());
    }

    @Test
    public void defaultSelectionDoesNotModifyCapabilityList() {
        CapabilitySet capabilities = capabilities(Collections.singletonList(
                ModelTest.mode(Format.MJPEG, 640, 480, 333333)));
        int before = capabilities.getModes().size();
        selector.selectDefault(capabilities);
        assertEquals(before, capabilities.getModes().size());
    }

    private static CapabilitySet capabilities(List<VideoMode> modes) {
        return new CapabilitySet("device#1", 0L, modes, "digest");
    }
}
