package com.cameratest.core;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

/** Pure bandwidth calculations and an injectable-clock-friendly frame sliding window. */
public final class BandwidthCalculator {
    public static final long DEFAULT_WINDOW_NS = 5_000_000_000L;
    public static final long MIN_SAMPLE_NS = 500_000_000L;

    private BandwidthCalculator() {
    }

    /** YUY2 = width * height * 2 * fps * 8. MJPEG remains unknown until measured. */
    public static Long theoreticalBps(VideoMode mode) {
        Objects.requireNonNull(mode, "mode");
        if (mode.getFormat() == Format.MJPEG) {
            return null;
        }
        double pixels = (double) mode.getWidthPx() * (double) mode.getHeightPx();
        double bps = pixels * 2d * 8d * (mode.getFpsMilli() / 1000d);
        if (!Double.isFinite(bps) || bps > Long.MAX_VALUE) {
            throw new ArithmeticException("theoretical bitrate exceeds Long range");
        }
        return Math.round(bps);
    }

    public static AggregateBandwidth aggregate(List<BandwidthSample> samples,
                                               Long referenceRateBps) {
        Objects.requireNonNull(samples, "samples");
        if (referenceRateBps != null && referenceRateBps <= 0) {
            throw new IllegalArgumentException("referenceRateBps must be positive");
        }
        long theoretical = 0L;
        long measured = 0L;
        int unknownTheoretical = 0;
        int unknownMeasured = 0;
        int knownTheoretical = 0;
        int knownMeasured = 0;
        for (BandwidthSample sample : samples) {
            Objects.requireNonNull(sample, "sample");
            if (sample.getTheoreticalBps() == null) {
                unknownTheoretical++;
            } else {
                theoretical = Math.addExact(theoretical, sample.getTheoreticalBps());
                knownTheoretical++;
            }
            if (sample.getMeasuredBps() == null) {
                unknownMeasured++;
            } else {
                measured = Math.addExact(measured, sample.getMeasuredBps());
                knownMeasured++;
            }
        }
        Double theoreticalRatio = referenceRateBps == null || knownTheoretical == 0
                ? null : (double) theoretical / referenceRateBps;
        Double measuredRatio = referenceRateBps == null || knownMeasured == 0
                ? null : (double) measured / referenceRateBps;
        return new AggregateBandwidth(theoretical, measured, unknownTheoretical,
                unknownMeasured, referenceRateBps, theoreticalRatio, measuredRatio,
                riskFor(theoreticalRatio, measuredRatio));
    }

    private static BandwidthRisk riskFor(Double theoreticalRatio, Double measuredRatio) {
        if (theoreticalRatio == null && measuredRatio == null) {
            return new BandwidthRisk(BandwidthRisk.Level.UNKNOWN,
                    "没有有效参考速率或已知带宽，无法评估负载比例");
        }
        double ratio = 0d;
        if (theoreticalRatio != null) {
            ratio = Math.max(ratio, theoreticalRatio);
        }
        if (measuredRatio != null) {
            ratio = Math.max(ratio, measuredRatio);
        }
        String possibleCauses = "；可能受共享带宽、主机调度、供电、摄像头或性能影响";
        if (ratio > 1d) {
            return new BandwidthRisk(BandwidthRisk.Level.OVER_REFERENCE,
                    "超过参考线速率" + possibleCauses);
        }
        if (ratio >= 0.9d) {
            return new BandwidthRisk(BandwidthRisk.Level.HIGH, "高风险" + possibleCauses);
        }
        if (ratio >= 0.7d) {
            return new BandwidthRisk(BandwidthRisk.Level.NOTICE, "注意" + possibleCauses);
        }
        return new BandwidthRisk(BandwidthRisk.Level.NORMAL,
                "已知带宽低于参考链路速率的70%，仅作负载提示");
    }

    /** A per-channel window. Frames with null or non-positive bytes still count as frames. */
    public static final class SlidingWindow {
        private static final class Frame {
            private final long atMonoNs;
            private final Long validBytes;

            private Frame(long atMonoNs, Long validBytes) {
                this.atMonoNs = atMonoNs;
                this.validBytes = validBytes;
            }
        }

        private final long windowNs;
        private final Deque<Frame> frames = new ArrayDeque<Frame>();
        private long lastRecordedMonoNs = -1L;

        public SlidingWindow() {
            this(DEFAULT_WINDOW_NS);
        }

        public SlidingWindow(long windowNs) {
            if (windowNs <= 0) {
                throw new IllegalArgumentException("windowNs must be positive");
            }
            this.windowNs = windowNs;
        }

        public synchronized void record(long atMonoNs, Long actualFrameBytes) {
            if (atMonoNs < 0) {
                throw new IllegalArgumentException("atMonoNs cannot be negative");
            }
            if (lastRecordedMonoNs >= 0 && atMonoNs < lastRecordedMonoNs) {
                throw new IllegalArgumentException("frame timestamps must be monotonic");
            }
            Long validBytes = actualFrameBytes != null && actualFrameBytes > 0
                    ? actualFrameBytes : null;
            frames.addLast(new Frame(atMonoNs, validBytes));
            lastRecordedMonoNs = atMonoNs;
            prune(atMonoNs);
        }

        public synchronized WindowStats snapshot(long atMonoNs) {
            if (atMonoNs < 0) {
                throw new IllegalArgumentException("atMonoNs cannot be negative");
            }
            if (lastRecordedMonoNs >= 0 && atMonoNs < lastRecordedMonoNs) {
                throw new IllegalArgumentException("snapshot cannot precede the latest frame");
            }
            prune(atMonoNs);
            if (frames.isEmpty()) {
                return new WindowStats(Math.max(0L, atMonoNs - windowNs), atMonoNs,
                        0L, null, null, null, null, true);
            }
            long elapsed = frames.getLast().atMonoNs - frames.getFirst().atMonoNs;
            long byteSum = 0L;
            long validByteFrames = 0L;
            long maxBytes = 0L;
            boolean bytesValid = true;
            for (Frame frame : frames) {
                if (frame.validBytes == null) {
                    bytesValid = false;
                } else {
                    try {
                        byteSum = Math.addExact(byteSum, frame.validBytes);
                    } catch (ArithmeticException overflow) {
                        bytesValid = false;
                    }
                    validByteFrames++;
                    maxBytes = Math.max(maxBytes, frame.validBytes);
                }
            }
            Long fpsMilli = null;
            Long bitrate = null;
            Long average = bytesValid && validByteFrames > 0
                    ? byteSum / validByteFrames : null;
            if (frames.size() >= 2 && elapsed >= MIN_SAMPLE_NS) {
                fpsMilli = Math.round(frames.size() * 1000d * 1_000_000_000d / elapsed);
                if (bytesValid) {
                    bitrate = Math.round(byteSum * 8d * 1_000_000_000d / elapsed);
                }
            }
            return new WindowStats(frames.getFirst().atMonoNs, frames.getLast().atMonoNs,
                    frames.size(), fpsMilli, average, maxBytes == 0L ? null : maxBytes,
                    bitrate, bytesValid);
        }

        private void prune(long atMonoNs) {
            long cutoff = atMonoNs - windowNs;
            while (!frames.isEmpty() && frames.getFirst().atMonoNs < cutoff) {
                frames.removeFirst();
            }
        }
    }
}
