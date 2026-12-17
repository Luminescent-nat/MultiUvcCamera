package com.cameratest.core;

/** Optional user/sysfs link reference. UNKNOWN must not carry a fabricated rate. */
public final class LinkReference {
    public enum Source {
        UNKNOWN,
        USER_PRESET,
        USER_CUSTOM,
        SYSFS
    }

    private final Source source;
    private final Long referenceRateBps;
    private final String label;

    public LinkReference(Source source, Long referenceRateBps, String label) {
        if (source == null) {
            throw new IllegalArgumentException("source is required");
        }
        this.source = source;
        if (source == Source.UNKNOWN) {
            if (referenceRateBps != null) {
                throw new IllegalArgumentException("UNKNOWN reference cannot have a rate");
            }
        } else if (referenceRateBps == null || referenceRateBps <= 0) {
            throw new IllegalArgumentException("a known reference requires a positive rate");
        }
        if (label == null || label.trim().isEmpty()) {
            throw new IllegalArgumentException("label is required");
        }
        this.referenceRateBps = referenceRateBps;
        this.label = label;
    }

    public static LinkReference unknown() {
        return new LinkReference(Source.UNKNOWN, null, "UNKNOWN");
    }

    public Source getSource() {
        return source;
    }

    public Long getReferenceRateBps() {
        return referenceRateBps;
    }

    public String getLabel() {
        return label;
    }
}
