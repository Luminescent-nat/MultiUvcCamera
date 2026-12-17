package com.cameratest.core;

import java.util.Objects;

/** Immutable USB endpoint diagnostics. Packet size is not treated as link speed. */
public final class EndpointInfo {
    public enum Direction {
        IN,
        OUT
    }

    public enum TransferType {
        BULK,
        ISOCHRONOUS,
        INTERRUPT,
        UNKNOWN
    }

    private final int address;
    private final Direction direction;
    private final TransferType transferType;
    private final int maxPacketSizeBytes;
    private final Integer interval;

    public EndpointInfo(int address, Direction direction, TransferType transferType,
                        int maxPacketSizeBytes, Integer interval) {
        if (address < 0 || address > 255) {
            throw new IllegalArgumentException("invalid endpoint address");
        }
        this.address = address;
        this.direction = Objects.requireNonNull(direction, "direction");
        this.transferType = Objects.requireNonNull(transferType, "transferType");
        if (maxPacketSizeBytes <= 0) {
            throw new IllegalArgumentException("maxPacketSizeBytes must be positive");
        }
        this.maxPacketSizeBytes = maxPacketSizeBytes;
        if (interval != null && interval < 0) {
            throw new IllegalArgumentException("interval cannot be negative");
        }
        this.interval = interval;
    }

    public int getAddress() {
        return address;
    }

    public Direction getDirection() {
        return direction;
    }

    public TransferType getTransferType() {
        return transferType;
    }

    public int getMaxPacketSizeBytes() {
        return maxPacketSizeBytes;
    }

    public Integer getInterval() {
        return interval;
    }
}
