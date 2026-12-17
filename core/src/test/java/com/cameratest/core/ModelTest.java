package com.cameratest.core;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ModelTest {
    @Test
    public void discreteIntervalPreserves2997Fps() {
        FrameInterval interval = FrameInterval.discrete(333667, Arrays.asList(333667, 666667));
        assertEquals(FrameInterval.Kind.DISCRETE, interval.getKind());
        assertEquals(29970L, interval.getFpsMilli());
        assertEquals(2, interval.getSupported100ns().size());
    }

    @Test
    public void continuousStepZeroDoesNotInventDiscreteValues() {
        FrameInterval interval = FrameInterval.continuous(333667, 333667,
                333667, 666667, 0);
        assertEquals(FrameInterval.Kind.CONTINUOUS, interval.getKind());
        assertTrue(interval.getSupported100ns().isEmpty());
        assertEquals(Integer.valueOf(0), interval.getStep100ns());
    }

    @Test
    public void intervalListIsDefensivelyCopiedAndImmutable() {
        List<Integer> source = new ArrayList<Integer>(Arrays.asList(333667));
        FrameInterval interval = FrameInterval.discrete(333667, source);
        source.clear();
        assertEquals(1, interval.getSupported100ns().size());
        assertTrue(interval.getSupported100ns() instanceof List);
    }

    @Test(expected = UnsupportedOperationException.class)
    public void intervalListCannotBeModified() {
        FrameInterval.discrete(333667, Arrays.asList(333667)).getSupported100ns().add(1);
    }

    @Test(expected = IllegalArgumentException.class)
    public void discreteSelectionMustBeDeclared() {
        FrameInterval.discrete(333667, Arrays.asList(666667));
    }

    @Test(expected = IllegalArgumentException.class)
    public void nonPositiveIntervalRejected() {
        FrameInterval.discrete(0, Arrays.asList(0));
    }

    @Test(expected = IllegalArgumentException.class)
    public void continuousSelectionOutsideRangeRejected() {
        FrameInterval.continuous(100, 100, 200, 300, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void negativeContinuousStepRejected() {
        FrameInterval.continuous(200, 200, 100, 300, -1);
    }

    @Test(expected = IllegalArgumentException.class)
    public void invalidVideoDimensionsRejected() {
        new VideoMode(Format.MJPEG, 1, 1, 0, 720,
                FrameInterval.discrete(333333, Arrays.asList(333333)), null);
    }

    @Test(expected = IllegalArgumentException.class)
    public void nullFormatRejected() {
        new VideoMode(null, 1, 1, 640, 480,
                FrameInterval.discrete(333333, Arrays.asList(333333)), null);
    }

    @Test
    public void capabilityFiltersOver4KAndCascadesOnlyExactMode() {
        VideoMode mjpeg30 = mode(Format.MJPEG, 1280, 720, 333333);
        VideoMode mjpeg60 = mode(Format.MJPEG, 1280, 720, 166667);
        VideoMode yuy30 = mode(Format.YUY2, 1280, 720, 333333);
        VideoMode otherSize = mode(Format.MJPEG, 640, 480, 333333);
        VideoMode over4K = mode(Format.MJPEG, 4096, 2160, 333333);
        CapabilitySet set = new CapabilitySet("device#1", 0,
                Arrays.asList(mjpeg30, mjpeg60, yuy30, otherSize, over4K), "digest");

        assertEquals(4, set.appSupportedModes().size());
        List<FrameInterval> intervals = set.frameIntervalsFor(Format.MJPEG, 1280, 720);
        assertEquals(2, intervals.size());
        assertEquals(166667, intervals.get(0).getSelected100ns());
        assertEquals(333333, intervals.get(1).getSelected100ns());
        assertTrue(set.frameIntervalsFor(Format.MJPEG, 1920, 1080).isEmpty());
    }

    @Test(expected = IllegalArgumentException.class)
    public void emptyDescriptorDigestRejected() {
        new CapabilitySet("device#1", 0, Collections.<VideoMode>emptyList(), " ");
    }

    static VideoMode mode(Format format, int width, int height, int interval100ns) {
        return new VideoMode(format, 1, 1, width, height,
                FrameInterval.discrete(interval100ns, Arrays.asList(interval100ns)), null);
    }
}
