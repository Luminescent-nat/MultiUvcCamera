package com.cameratest.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Pure device identity and scan-snapshot reconciliation logic. */
public final class DeviceIdentity {
    private DeviceIdentity() {
    }

    public static String attachmentKey(String deviceName, long attachGeneration) {
        if (deviceName == null || deviceName.trim().isEmpty()) {
            throw new IllegalArgumentException("deviceName is required");
        }
        if (attachGeneration < 0) {
            throw new IllegalArgumentException("attachGeneration cannot be negative");
        }
        return deviceName + '#' + attachGeneration;
    }

    public static IdentityKind identityKind(String serial, String topologyPath) {
        if (serial != null && !serial.trim().isEmpty()) {
            return IdentityKind.SERIAL;
        }
        if (topologyPath != null && !topologyPath.trim().isEmpty()) {
            return IdentityKind.TOPOLOGY;
        }
        return IdentityKind.UNSTABLE;
    }

    /** Returns null rather than falling back to volatile deviceId/deviceName. */
    public static String stableKey(int vid, int pid, String serial, String topologyPath) {
        if (vid < 0 || vid > 0xFFFF || pid < 0 || pid > 0xFFFF) {
            throw new IllegalArgumentException("invalid USB id");
        }
        String ids = hex(vid) + ':' + hex(pid);
        if (serial != null && !serial.trim().isEmpty()) {
            return "serial:" + ids + ':' + escape(serial);
        }
        if (topologyPath != null && !topologyPath.trim().isEmpty()) {
            if (!topologyPath.matches("[0-9]+(\\.[0-9]+)*")) {
                throw new IllegalArgumentException("topologyPath must be root-relative port numbers");
            }
            return "topology:" + topologyPath + ':' + ids;
        }
        return null;
    }

    public static DeviceBinding bindingFor(DeviceInfo device, String displayName) {
        Objects.requireNonNull(device, "device");
        if (device.getIdentityKind() == IdentityKind.UNSTABLE || device.getStableKey() == null) {
            throw new IllegalStateException("unstable device cannot be persistently bound");
        }
        return new DeviceBinding(device.getStableKey(), device.getIdentityKind(),
                device.getVid(), device.getPid(), device.getSerial(), device.getTopologyPath(),
                displayName);
    }

    public static boolean matches(DeviceBinding binding, DeviceInfo device) {
        if (binding == null || device == null || device.getStableKey() == null) {
            return false;
        }
        return binding.getIdentityKind() == device.getIdentityKind()
                && binding.getStableKey().equals(device.getStableKey());
    }

    /** Rebuilds one snapshot by ephemeral attachment key, preserving first-seen order. */
    public static List<DeviceInfo> deduplicateScan(Collection<DeviceInfo> scanned) {
        Objects.requireNonNull(scanned, "scanned");
        Map<String, DeviceInfo> byAttachment = new LinkedHashMap<String, DeviceInfo>();
        for (DeviceInfo device : scanned) {
            Objects.requireNonNull(device, "device");
            if (!byAttachment.containsKey(device.getAttachmentKey())) {
                byAttachment.put(device.getAttachmentKey(), device);
            }
        }
        return Collections.unmodifiableList(
                new ArrayList<DeviceInfo>(byAttachment.values()));
    }

    private static String hex(int value) {
        return String.format(Locale.ROOT, "%04X", value);
    }

    private static String escape(String serial) {
        return serial.replace("%", "%25").replace(":", "%3A").replace("#", "%23");
    }
}
