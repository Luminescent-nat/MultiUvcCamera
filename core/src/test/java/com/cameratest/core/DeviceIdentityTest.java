package com.cameratest.core;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class DeviceIdentityTest {
    @Test
    public void serialHasPriorityOverTopologyAndVolatileNames() {
        DeviceInfo first = device("/dev/bus/usb/001/003", 3, 1, "A:B", "1.2");
        DeviceInfo reopened = device("/dev/bus/usb/009/099", 99, 8, "A:B", "9.9");
        assertEquals(IdentityKind.SERIAL, first.getIdentityKind());
        assertEquals(first.getStableKey(), reopened.getStableKey());
        assertTrue(first.getStableKey().contains("A%3AB"));
    }

    @Test
    public void sameModelWithoutSerialUsesDistinctTopology() {
        DeviceInfo a = device("/dev/bus/usb/001/003", 3, 1, null, "1.2");
        DeviceInfo b = device("/dev/bus/usb/001/004", 4, 1, null, "1.3");
        DeviceBinding bindingA = DeviceIdentity.bindingFor(a, "camera A");
        DeviceBinding bindingB = DeviceIdentity.bindingFor(b, "camera B");

        assertEquals(IdentityKind.TOPOLOGY, a.getIdentityKind());
        assertNotEquals(a.getStableKey(), b.getStableKey());
        assertTrue(DeviceIdentity.matches(bindingA, a));
        assertFalse(DeviceIdentity.matches(bindingA, b));
        assertTrue(DeviceIdentity.matches(bindingB, b));
    }

    @Test
    public void topologyBindingSurvivesDeviceIdAndNameChanges() {
        DeviceInfo before = device("/dev/bus/usb/001/003", 3, 1, null, "1.2");
        DeviceInfo after = device("/dev/bus/usb/002/010", 10, 2, null, "1.2");
        DeviceBinding binding = DeviceIdentity.bindingFor(before, "camera");
        assertTrue(DeviceIdentity.matches(binding, after));
    }

    @Test
    public void changedPortDoesNotMatch() {
        DeviceBinding binding = DeviceIdentity.bindingFor(
                device("old#1", 3, 1, null, "1.2"), "camera");
        assertFalse(DeviceIdentity.matches(binding,
                device("new#2", 4, 2, null, "1.3")));
    }

    @Test
    public void missingSerialAndTopologyIsUnstableAndNeverMatches() {
        DeviceInfo unstable = device("device#1", 3, 1, null, null);
        assertEquals(IdentityKind.UNSTABLE, unstable.getIdentityKind());
        assertNull(unstable.getStableKey());
        assertFalse(DeviceIdentity.matches(null, unstable));
    }

    @Test(expected = IllegalStateException.class)
    public void unstableDeviceCannotBePersisted() {
        DeviceIdentity.bindingFor(device("device#1", 3, 1, null, null), "camera");
    }

    @Test
    public void rescanDeduplicatesAttachmentKeysWithoutDroppingDistinctPorts() {
        DeviceInfo a = device("a#1", 3, 1, null, "1.2");
        DeviceInfo duplicateA = device("a#1", 3, 1, null, "1.2");
        DeviceInfo b = device("b#1", 4, 1, null, "1.3");
        assertEquals(2, DeviceIdentity.deduplicateScan(Arrays.asList(a, duplicateA, b)).size());
    }

    @Test(expected = IllegalArgumentException.class)
    public void malformedTopologyCannotBecomeStableIdentity() {
        device("device#1", 3, 1, null, "/001/003");
    }

    @Test(expected = IllegalArgumentException.class)
    public void inconsistentBindingKeyRejected() {
        new DeviceBinding("made-up", IdentityKind.TOPOLOGY, 0x1D6D, 0x0102,
                null, "1.2", "camera");
    }

    @Test
    public void blankSerialIsTreatedAsMissing() {
        DeviceInfo device = device("device#1", 3, 1, "  ", "1.2");
        assertNull(device.getSerial());
        assertEquals(IdentityKind.TOPOLOGY, device.getIdentityKind());
    }

    private static DeviceInfo device(String name, int id, long generation,
                                     String serial, String topology) {
        return new DeviceInfo(name + "#" + generation, id, name, generation,
                0x1D6D, 0x0102, serial, "UGREEN Camera 4K", 1,
                topology == null ? Collections.<Integer>emptyList() : Arrays.asList(1, 2),
                topology, true, Collections.<EndpointInfo>emptyList());
    }
}
