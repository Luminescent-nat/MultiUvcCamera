package com.cameratest.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Rotation boundary and deterministic oldest-session/oldest-segment retention planning. */
public final class LogRotationPolicy {
    public static final long DEFAULT_SEGMENT_LIMIT_BYTES = 16L * 1024L * 1024L;
    public static final long DEFAULT_SESSION_LIMIT_BYTES = 128L * 1024L * 1024L;
    public static final long DEFAULT_GLOBAL_LIMIT_BYTES = 256L * 1024L * 1024L;

    private final long segmentLimitBytes;
    private final long sessionLimitBytes;
    private final long globalLimitBytes;

    public LogRotationPolicy() {
        this(DEFAULT_SEGMENT_LIMIT_BYTES, DEFAULT_SESSION_LIMIT_BYTES,
                DEFAULT_GLOBAL_LIMIT_BYTES);
    }

    public LogRotationPolicy(long segmentLimitBytes, long sessionLimitBytes,
                             long globalLimitBytes) {
        if (segmentLimitBytes <= 0 || sessionLimitBytes <= 0 || globalLimitBytes <= 0) {
            throw new IllegalArgumentException("log limits must be positive");
        }
        this.segmentLimitBytes = segmentLimitBytes;
        this.sessionLimitBytes = sessionLimitBytes;
        this.globalLimitBytes = globalLimitBytes;
    }

    /** Exactly at the limit is retained; a further positive write rotates. */
    public boolean shouldRotate(long currentSegmentBytes, long incomingBytes) {
        if (currentSegmentBytes < 0 || incomingBytes < 0) {
            throw new IllegalArgumentException("byte counts cannot be negative");
        }
        return currentSegmentBytes > 0
                && (currentSegmentBytes >= segmentLimitBytes
                || incomingBytes > segmentLimitBytes - currentSegmentBytes);
    }

    public List<LogSegment> planRetention(Collection<LogSegment> segments) {
        Objects.requireNonNull(segments, "segments");
        List<LogSegment> ordered = new ArrayList<LogSegment>(segments.size());
        for (LogSegment segment : segments) {
            ordered.add(Objects.requireNonNull(segment, "segment"));
        }
        Collections.sort(ordered, new Comparator<LogSegment>() {
            @Override
            public int compare(LogSegment left, LogSegment right) {
                int byTime = Long.compare(left.getSessionStartedWallMs(),
                        right.getSessionStartedWallMs());
                if (byTime != 0) {
                    return byTime;
                }
                int bySession = left.getSessionId().compareTo(right.getSessionId());
                if (bySession != 0) {
                    return bySession;
                }
                return Long.compare(left.getSequence(), right.getSequence());
            }
        });
        Map<String, Long> sessionBytes = new HashMap<String, Long>();
        long globalBytes = 0L;
        boolean globalOverflow = false;
        for (LogSegment segment : ordered) {
            Long old = sessionBytes.get(segment.getSessionId());
            long current = old == null ? 0L : old;
            long updated;
            try {
                updated = Math.addExact(current, segment.getByteCount());
            } catch (ArithmeticException exception) {
                updated = Long.MAX_VALUE;
            }
            sessionBytes.put(segment.getSessionId(), updated);
            try {
                globalBytes = Math.addExact(globalBytes, segment.getByteCount());
            } catch (ArithmeticException exception) {
                globalOverflow = true;
                globalBytes = Long.MAX_VALUE;
            }
        }

        List<LogSegment> retained = new ArrayList<LogSegment>(ordered);
        List<LogSegment> discarded = new ArrayList<LogSegment>();
        int index = 0;
        while (index < retained.size()
                && (globalOverflow || globalBytes > globalLimitBytes || anySessionOver(sessionBytes))) {
            LogSegment candidate = retained.get(index);
            long current = sessionBytes.get(candidate.getSessionId());
            if (globalOverflow || globalBytes > globalLimitBytes
                    || current > sessionLimitBytes) {
                discarded.add(candidate);
                retained.remove(index);
                sessionBytes.put(candidate.getSessionId(),
                        Math.max(0L, current - candidate.getByteCount()));
                if (!globalOverflow) {
                    globalBytes = Math.max(0L, globalBytes - candidate.getByteCount());
                }
                if (globalOverflow) {
                    globalOverflow = false;
                    globalBytes = 0L;
                    for (LogSegment left : retained) {
                        try {
                            globalBytes = Math.addExact(globalBytes, left.getByteCount());
                        } catch (ArithmeticException exception) {
                            globalOverflow = true;
                            globalBytes = Long.MAX_VALUE;
                            break;
                        }
                    }
                }
            } else {
                index++;
            }
        }
        return Collections.unmodifiableList(discarded);
    }

    private boolean anySessionOver(Map<String, Long> sessionBytes) {
        for (Long bytes : sessionBytes.values()) {
            if (bytes != null && bytes > sessionLimitBytes) {
                return true;
            }
        }
        return false;
    }
}
