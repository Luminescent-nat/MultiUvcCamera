package com.cameratest.core;

import java.util.List;
import java.util.Objects;

/** Overflow-safe native frame memory arithmetic and all-channel budget decisions. */
public final class MemoryBudget {
    private MemoryBudget() {
    }

    public static long frameBytes(int widthPx, int heightPx, long bytesPerPixel) {
        if (widthPx <= 0 || heightPx <= 0 || bytesPerPixel <= 0) {
            throw new IllegalArgumentException("dimensions and bytesPerPixel must be positive");
        }
        long pixels = Math.multiplyExact((long) widthPx, (long) heightPx);
        return Math.multiplyExact(pixels, bytesPerPixel);
    }

    public static long yuy2FrameBytes(VideoMode mode) {
        Objects.requireNonNull(mode, "mode");
        if (mode.getFormat() != Format.YUY2) {
            throw new IllegalArgumentException("YUY2 frame size requires a YUY2 mode");
        }
        return frameBytes(mode.getWidthPx(), mode.getHeightPx(), 2L);
    }

    /** Decoded RGBX is required even when the source mode is MJPEG. */
    public static long rgbxFrameBytes(VideoMode mode) {
        Objects.requireNonNull(mode, "mode");
        return frameBytes(mode.getWidthPx(), mode.getHeightPx(), 4L);
    }

    /** Pure evaluation: a rejected channel never mutates another channel's allocation. */
    public static BudgetDecision evaluate(List<Long> channelRequirements,
                                          long perChannelLimitBytes,
                                          long totalLimitBytes) {
        Objects.requireNonNull(channelRequirements, "channelRequirements");
        if (perChannelLimitBytes < 0 || totalLimitBytes < 0) {
            throw new IllegalArgumentException("budget limits cannot be negative");
        }
        long total = 0L;
        int exceededChannelIndex = -1;
        boolean overflow = false;
        for (int index = 0; index < channelRequirements.size(); index++) {
            Long requirement = channelRequirements.get(index);
            if (requirement == null || requirement < 0) {
                throw new IllegalArgumentException("channel requirement must be non-negative");
            }
            if (exceededChannelIndex < 0 && requirement > perChannelLimitBytes) {
                exceededChannelIndex = index;
            }
            try {
                total = Math.addExact(total, requirement);
            } catch (ArithmeticException exception) {
                overflow = true;
                total = Long.MAX_VALUE;
            }
        }
        boolean totalExceeded = overflow || total > totalLimitBytes;
        return new BudgetDecision(exceededChannelIndex < 0 && !totalExceeded, total,
                exceededChannelIndex, totalExceeded, overflow);
    }

    public static final class BudgetDecision {
        private final boolean accepted;
        private final long totalRequiredBytes;
        private final int exceededChannelIndex;
        private final boolean totalExceeded;
        private final boolean overflow;

        private BudgetDecision(boolean accepted, long totalRequiredBytes,
                               int exceededChannelIndex, boolean totalExceeded,
                               boolean overflow) {
            this.accepted = accepted;
            this.totalRequiredBytes = totalRequiredBytes;
            this.exceededChannelIndex = exceededChannelIndex;
            this.totalExceeded = totalExceeded;
            this.overflow = overflow;
        }

        public boolean isAccepted() {
            return accepted;
        }

        public long getTotalRequiredBytes() {
            return totalRequiredBytes;
        }

        public int getExceededChannelIndex() {
            return exceededChannelIndex;
        }

        public boolean isTotalExceeded() {
            return totalExceeded;
        }

        public boolean isOverflow() {
            return overflow;
        }
    }
}
