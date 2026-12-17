package com.cameratest.multicam;

import com.serenegiant.usb.UvcTopology;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the physical USB port path from sysfs when the bundled Android libusb
 * cannot derive topology from usbfs. The volatile bus/device address is used
 * only to locate the current sysfs entry; the persisted identity is the port path.
 */
final class SysfsTopologyReader {
    private static final File SYSFS_ROOT = new File("/sys/bus/usb/devices");
    private static final Pattern DEVICE_NAME = Pattern.compile("^/dev/bus/usb/(\\d{1,3})/(\\d{1,3})$");
    private static final Pattern SYSFS_DEVICE = Pattern.compile("^(\\d+)-(\\d+(?:\\.\\d+)*)$");

    private SysfsTopologyReader() { }

    static UvcTopology read(String deviceName) {
        return read(SYSFS_ROOT, deviceName);
    }

    static UvcTopology read(File root, String deviceName) {
        int[] address = parseDeviceName(deviceName);
        if (address == null || root == null || !root.isDirectory()) return UvcTopology.unstable();
        File[] entries = root.listFiles();
        if (entries == null) return UvcTopology.unstable();
        UvcTopology match = null;
        for (File entry : entries) {
            Matcher name = SYSFS_DEVICE.matcher(entry.getName());
            if (!name.matches() || !entry.isDirectory()) continue;
            Integer bus = readInt(new File(entry, "busnum"));
            Integer device = readInt(new File(entry, "devnum"));
            if (bus == null || device == null || bus != address[0] || device != address[1]) continue;
            UvcTopology candidate = fromSysfsName(name.group(2), bus);
            if (candidate == null) continue;
            if (match != null && !match.equals(candidate)) return UvcTopology.unstable();
            match = candidate;
        }
        return match == null ? UvcTopology.unstable() : match;
    }

    private static int[] parseDeviceName(String deviceName) {
        if (deviceName == null) return null;
        Matcher matcher = DEVICE_NAME.matcher(deviceName);
        if (!matcher.matches()) return null;
        try {
            int bus = Integer.parseInt(matcher.group(1));
            int device = Integer.parseInt(matcher.group(2));
            if (bus > 255 || device > 255 || device == 0) return null;
            return new int[]{bus, device};
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    private static UvcTopology fromSysfsName(String portPath, int bus) {
        String[] parts = portPath.split("\\.");
        int[] ports = new int[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) {
                ports[i] = Integer.parseInt(parts[i]);
                if (ports[i] <= 0 || ports[i] > 255) return null;
            }
            return UvcTopology.fromLibUsbPortNumbers(bus, ports);
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private static Integer readInt(File file) {
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line = reader.readLine();
            if (line == null) return null;
            int value = Integer.parseInt(line.trim());
            return value >= 0 && value <= 255 ? value : null;
        } catch (IOException | NumberFormatException | SecurityException unavailable) {
            return null;
        }
    }
}
