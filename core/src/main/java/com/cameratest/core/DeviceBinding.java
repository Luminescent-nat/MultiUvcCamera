package com.cameratest.core;

import java.util.Objects;

/** Serializable stable binding. UNSTABLE devices deliberately cannot be bound. */
public final class DeviceBinding {
    private final String stableKey;
    private final IdentityKind identityKind;
    private final int vid;
    private final int pid;
    private final String serial;
    private final String topologyPath;
    private final String displayName;

    public DeviceBinding(String stableKey, IdentityKind identityKind, int vid, int pid,
                         String serial, String topologyPath, String displayName) {
        if (identityKind == null || identityKind == IdentityKind.UNSTABLE) {
            throw new IllegalArgumentException("a persistent binding requires serial or topology");
        }
        if (stableKey == null || stableKey.trim().isEmpty()) {
            throw new IllegalArgumentException("stableKey is required");
        }
        if (vid < 0 || vid > 0xFFFF || pid < 0 || pid > 0xFFFF) {
            throw new IllegalArgumentException("invalid USB id");
        }
        this.serial = serial == null || serial.trim().isEmpty() ? null : serial;
        this.topologyPath = topologyPath == null || topologyPath.trim().isEmpty()
                ? null : topologyPath;
        if (identityKind == IdentityKind.SERIAL && this.serial == null) {
            throw new IllegalArgumentException("SERIAL binding requires serial");
        }
        if (identityKind == IdentityKind.TOPOLOGY && this.topologyPath == null) {
            throw new IllegalArgumentException("TOPOLOGY binding requires topologyPath");
        }
        String expected = DeviceIdentity.stableKey(vid, pid,
                identityKind == IdentityKind.SERIAL ? this.serial : null, this.topologyPath);
        if (!stableKey.equals(expected)) {
            throw new IllegalArgumentException("stableKey does not match binding fields");
        }
        if (displayName == null || displayName.trim().isEmpty()) {
            throw new IllegalArgumentException("displayName is required");
        }
        this.stableKey = stableKey;
        this.identityKind = identityKind;
        this.vid = vid;
        this.pid = pid;
        this.displayName = displayName;
    }

    public String getStableKey() {
        return stableKey;
    }

    public IdentityKind getIdentityKind() {
        return identityKind;
    }

    public int getVid() {
        return vid;
    }

    public int getPid() {
        return pid;
    }

    public String getSerial() {
        return serial;
    }

    public String getTopologyPath() {
        return topologyPath;
    }

    public String getDisplayName() {
        return displayName;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof DeviceBinding)) {
            return false;
        }
        DeviceBinding that = (DeviceBinding) other;
        return vid == that.vid && pid == that.pid && identityKind == that.identityKind
                && stableKey.equals(that.stableKey) && Objects.equals(serial, that.serial)
                && Objects.equals(topologyPath, that.topologyPath)
                && displayName.equals(that.displayName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(stableKey, identityKind, vid, pid, serial, topologyPath, displayName);
    }
}
