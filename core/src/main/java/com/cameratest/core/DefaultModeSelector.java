package com.cameratest.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Conservative mode selection and real capability cascading. */
public final class DefaultModeSelector {
    public static final int DEFAULT_MAX_WIDTH_PX = 1280;
    public static final int DEFAULT_MAX_HEIGHT_PX = 720;
    public static final long DEFAULT_MAX_FPS_MILLI = 30_000L;

    /**
     * Selects only a declared MJPEG mode within the conservative bounds.
     * Returns null on no match; callers must report that state rather than silently degrade.
     */
    public VideoMode selectDefault(CapabilitySet capabilities) {
        Objects.requireNonNull(capabilities, "capabilities");
        List<VideoMode> candidates = new ArrayList<VideoMode>();
        for (VideoMode mode : capabilities.appSupportedModes()) {
            if (mode.getFormat() == Format.MJPEG
                    && mode.getWidthPx() <= DEFAULT_MAX_WIDTH_PX
                    && mode.getHeightPx() <= DEFAULT_MAX_HEIGHT_PX
                    && mode.getFpsMilli() <= DEFAULT_MAX_FPS_MILLI) {
                candidates.add(mode);
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        return Collections.min(candidates, new Comparator<VideoMode>() {
            @Override
            public int compare(VideoMode left, VideoMode right) {
                int byPixels = Long.compare((long) left.getWidthPx() * left.getHeightPx(),
                        (long) right.getWidthPx() * right.getHeightPx());
                if (byPixels != 0) {
                    return byPixels;
                }
                int byFps = Long.compare(left.getFpsMilli(), right.getFpsMilli());
                if (byFps != 0) {
                    return byFps;
                }
                int byWidth = Integer.compare(left.getWidthPx(), right.getWidthPx());
                if (byWidth != 0) {
                    return byWidth;
                }
                int byHeight = Integer.compare(left.getHeightPx(), right.getHeightPx());
                if (byHeight != 0) {
                    return byHeight;
                }
                return Integer.compare(left.getInterval().getSelected100ns(),
                        right.getInterval().getSelected100ns());
            }
        });
    }

    /** Frame rates always follow the exact currently selected format and resolution. */
    public List<FrameInterval> frameIntervalsFor(CapabilitySet capabilities, Format format,
                                                 int widthPx, int heightPx) {
        return Objects.requireNonNull(capabilities, "capabilities")
                .frameIntervalsFor(format, widthPx, heightPx);
    }
}
