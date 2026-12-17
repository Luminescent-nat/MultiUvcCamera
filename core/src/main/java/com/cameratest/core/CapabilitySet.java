package com.cameratest.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Immutable snapshot of modes actually declared by one attached device. */
public final class CapabilitySet {
    public static final int MAX_WIDTH_PX = 3840;
    public static final int MAX_HEIGHT_PX = 2160;

    private final String attachmentKey;
    private final long capturedAtMonoNs;
    private final List<VideoMode> modes;
    private final String descriptorDigest;

    public CapabilitySet(String attachmentKey, long capturedAtMonoNs,
                         List<VideoMode> modes, String descriptorDigest) {
        if (attachmentKey == null || attachmentKey.trim().isEmpty()) {
            throw new IllegalArgumentException("attachmentKey is required");
        }
        if (capturedAtMonoNs < 0) {
            throw new IllegalArgumentException("capturedAtMonoNs cannot be negative");
        }
        Objects.requireNonNull(modes, "modes");
        List<VideoMode> copy = new ArrayList<VideoMode>(modes.size());
        for (VideoMode mode : modes) {
            copy.add(Objects.requireNonNull(mode, "mode"));
        }
        this.attachmentKey = attachmentKey;
        this.capturedAtMonoNs = capturedAtMonoNs;
        this.modes = Collections.unmodifiableList(copy);
        if (descriptorDigest == null || descriptorDigest.trim().isEmpty()) {
            throw new IllegalArgumentException("descriptorDigest is required");
        }
        this.descriptorDigest = descriptorDigest;
    }

    public String getAttachmentKey() {
        return attachmentKey;
    }

    public long getCapturedAtMonoNs() {
        return capturedAtMonoNs;
    }

    public List<VideoMode> getModes() {
        return modes;
    }

    public String getDescriptorDigest() {
        return descriptorDigest;
    }

    /** Modes exposed by the app, enforcing the 3840x2160 application ceiling. */
    public List<VideoMode> appSupportedModes() {
        List<VideoMode> result = new ArrayList<VideoMode>();
        for (VideoMode mode : modes) {
            if (mode.getWidthPx() <= MAX_WIDTH_PX && mode.getHeightPx() <= MAX_HEIGHT_PX) {
                result.add(mode);
            }
        }
        return Collections.unmodifiableList(result);
    }

    /** Exact format/size cascade; no interval is invented for a descriptor. */
    public List<FrameInterval> frameIntervalsFor(Format format, int widthPx, int heightPx) {
        Objects.requireNonNull(format, "format");
        Set<FrameInterval> unique = new LinkedHashSet<FrameInterval>();
        for (VideoMode mode : appSupportedModes()) {
            if (mode.getFormat() == format && mode.getWidthPx() == widthPx
                    && mode.getHeightPx() == heightPx) {
                unique.add(mode.getInterval());
            }
        }
        List<FrameInterval> result = new ArrayList<FrameInterval>(unique);
        Collections.sort(result, new Comparator<FrameInterval>() {
            @Override
            public int compare(FrameInterval left, FrameInterval right) {
                return Integer.compare(left.getSelected100ns(), right.getSelected100ns());
            }
        });
        return Collections.unmodifiableList(result);
    }
}
