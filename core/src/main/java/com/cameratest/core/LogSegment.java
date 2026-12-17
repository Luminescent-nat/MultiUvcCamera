package com.cameratest.core;

/** Metadata needed by pure retention planning; no java.io dependency. */
public final class LogSegment {
    private final String sessionId;
    private final String relativePath;
    private final long sessionStartedWallMs;
    private final long sequence;
    private final long byteCount;

    public LogSegment(String sessionId, String relativePath, long sessionStartedWallMs,
                      long sequence, long byteCount) {
        if (sessionId == null || sessionId.trim().isEmpty()
                || relativePath == null || relativePath.trim().isEmpty()) {
            throw new IllegalArgumentException("sessionId and relativePath are required");
        }
        if (sessionStartedWallMs < 0 || sequence < 0 || byteCount < 0) {
            throw new IllegalArgumentException("times, sequence and bytes cannot be negative");
        }
        this.sessionId = sessionId;
        this.relativePath = relativePath;
        this.sessionStartedWallMs = sessionStartedWallMs;
        this.sequence = sequence;
        this.byteCount = byteCount;
    }

    public String getSessionId() {
        return sessionId;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public long getSessionStartedWallMs() {
        return sessionStartedWallMs;
    }

    public long getSequence() {
        return sequence;
    }

    public long getByteCount() {
        return byteCount;
    }
}
