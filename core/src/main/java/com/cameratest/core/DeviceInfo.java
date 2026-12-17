package com.cameratest.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** One attach snapshot. attachmentKey is ephemeral; stableKey may be null. */
public final class DeviceInfo {
    private final String attachmentKey;
    private final int deviceId;
    private final String deviceName;
    private final long attachGeneration;
    private final int vid;
    private final int pid;
    private final String serial;
    private final String productName;
    private final Integer busNumber;
    private final List<Integer> portNumbers;
    private final String topologyPath;
    private final IdentityKind identityKind;
    private final String stableKey;
    private final boolean hasPermission;
    private final List<EndpointInfo> endpoints;

    public DeviceInfo(String attachmentKey, int deviceId, String deviceName,
                      long attachGeneration, int vid, int pid, String serial,
                      String productName, Integer busNumber, List<Integer> portNumbers,
                      String topologyPath, boolean hasPermission,
                      List<EndpointInfo> endpoints) {
        if (attachmentKey == null || attachmentKey.trim().isEmpty()) {
            throw new IllegalArgumentException("attachmentKey is required");
        }
        if (deviceName == null || deviceName.trim().isEmpty()) {
            throw new IllegalArgumentException("deviceName is required");
        }
        if (attachGeneration < 0) {
            throw new IllegalArgumentException("attachGeneration cannot be negative");
        }
        validateUsbId(vid, "vid");
        validateUsbId(pid, "pid");
        if (busNumber != null && busNumber < 0) {
            throw new IllegalArgumentException("busNumber cannot be negative");
        }
        Objects.requireNonNull(portNumbers, "portNumbers");
        List<Integer> ports = new ArrayList<Integer>(portNumbers.size());
        for (Integer port : portNumbers) {
            if (port == null || port <= 0) {
                throw new IllegalArgumentException("port numbers must be positive");
            }
            ports.add(port);
        }
        Objects.requireNonNull(endpoints, "endpoints");
        List<EndpointInfo> endpointCopy = new ArrayList<EndpointInfo>(endpoints.size());
        for (EndpointInfo endpoint : endpoints) {
            endpointCopy.add(Objects.requireNonNull(endpoint, "endpoint"));
        }

        this.attachmentKey = attachmentKey;
        this.deviceId = deviceId;
        this.deviceName = deviceName;
        this.attachGeneration = attachGeneration;
        this.vid = vid;
        this.pid = pid;
        this.serial = normalizeAbsent(serial);
        this.productName = productName;
        this.busNumber = busNumber;
        this.portNumbers = Collections.unmodifiableList(ports);
        this.topologyPath = normalizeAbsent(topologyPath);
        this.identityKind = DeviceIdentity.identityKind(this.serial, this.topologyPath);
        this.stableKey = DeviceIdentity.stableKey(vid, pid, this.serial, this.topologyPath);
        this.hasPermission = hasPermission;
        this.endpoints = Collections.unmodifiableList(endpointCopy);
    }

    private static void validateUsbId(int value, String name) {
        if (value < 0 || value > 0xFFFF) {
            throw new IllegalArgumentException(name + " must fit an unsigned 16-bit USB id");
        }
    }

    private static String normalizeAbsent(String value) {
        return value == null || value.trim().isEmpty() ? null : value;
    }

    public String getAttachmentKey() {
        return attachmentKey;
    }

    public int getDeviceId() {
        return deviceId;
    }

    public String getDeviceName() {
        return deviceName;
    }

    public long getAttachGeneration() {
        return attachGeneration;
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

    public String getProductName() {
        return productName;
    }

    public Integer getBusNumber() {
        return busNumber;
    }

    public List<Integer> getPortNumbers() {
        return portNumbers;
    }

    public String getTopologyPath() {
        return topologyPath;
    }

    public IdentityKind getIdentityKind() {
        return identityKind;
    }

    public String getStableKey() {
        return stableKey;
    }

    public boolean hasPermission() {
        return hasPermission;
    }

    public List<EndpointInfo> getEndpoints() {
        return endpoints;
    }
}
