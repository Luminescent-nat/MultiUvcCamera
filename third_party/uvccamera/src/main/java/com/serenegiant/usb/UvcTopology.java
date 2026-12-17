/*
 * Copyright (c) 2014-2017 saki t_saki@serenegiant.com
 * Licensed under the Apache License, Version 2.0.
 */
package com.serenegiant.usb;

import java.util.Arrays;

/** Root-relative libusb port path. No Android device name or address is used as topology. */
public final class UvcTopology {
    private static final UvcTopology UNSTABLE = new UvcTopology();

    private final Integer busNumber;
    private final int[] portNumbers;
    private final String path;

    private UvcTopology() {
        busNumber = null;
        portNumbers = new int[0];
        path = null;
    }

    private UvcTopology(int busNumber, int[] ports) {
        if (busNumber < 0 || busNumber > 255) {
            throw new IllegalArgumentException("invalid bus number");
        }
        if (ports == null || ports.length == 0) {
            throw new IllegalArgumentException("port path is empty");
        }
        StringBuilder value = new StringBuilder();
        for (int port : ports) {
            if (port <= 0 || port > 255) {
                throw new IllegalArgumentException("invalid libusb port number");
            }
            if (value.length() > 0) value.append('.');
            value.append(port);
        }
        this.busNumber = busNumber;
        this.portNumbers = ports.clone();
        this.path = value.toString();
    }

    /** Creates a stable path only from actual libusb port numbers. */
    public static UvcTopology fromLibUsbPortNumbers(int busNumber, int[] portNumbers) {
        return new UvcTopology(busNumber, portNumbers);
    }

    /** Explicit unstable identity for a failed or unavailable topology read. */
    public static UvcTopology unstable() { return UNSTABLE; }

    public boolean isStable() { return path != null; }
    public Integer getBusNumber() { return busNumber; }
    public int[] getPortNumbers() { return portNumbers.clone(); }
    public String getPath() { return path; }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof UvcTopology)) return false;
        UvcTopology that = (UvcTopology) other;
        return path == null ? that.path == null : path.equals(that.path);
    }

    @Override
    public int hashCode() { return path != null ? path.hashCode() : 0; }

    @Override
    public String toString() {
        return path != null ? path + " ports=" + Arrays.toString(portNumbers) : "UNSTABLE";
    }
}
