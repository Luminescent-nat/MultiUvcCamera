package com.cameratest.core;

/** Risk hint only; never a hardware diagnosis. */
public final class BandwidthRisk {
    public enum Level {
        UNKNOWN,
        NORMAL,
        NOTICE,
        HIGH,
        OVER_REFERENCE
    }

    private final Level level;
    private final String message;
    private final boolean diagnosis;

    public BandwidthRisk(Level level, String message) {
        if (level == null) {
            throw new IllegalArgumentException("level is required");
        }
        if (message == null || message.trim().isEmpty()) {
            throw new IllegalArgumentException("message is required");
        }
        this.level = level;
        this.message = message;
        this.diagnosis = false;
    }

    public Level getLevel() {
        return level;
    }

    public String getMessage() {
        return message;
    }

    public boolean isDiagnosis() {
        return diagnosis;
    }
}
