package com.serenegiant.usb;

import org.junit.Test;

import static org.junit.Assert.*;

public class UvcTopologyTest {
    @Test
    public void stableTopologyUsesOnlyRootRelativePortPath() {
        UvcTopology topology = UvcTopology.fromLibUsbPortNumbers(1, new int[]{2, 3});
        assertTrue(topology.isStable());
        assertEquals("2.3", topology.getPath());
        assertEquals(Integer.valueOf(1), topology.getBusNumber());
        assertArrayEquals(new int[]{2, 3}, topology.getPortNumbers());
    }

    @Test
    public void identicalDevicesOnDifferentPortsHaveDifferentIdentity() {
        UvcTopology first = UvcTopology.fromLibUsbPortNumbers(1, new int[]{2, 3});
        UvcTopology second = UvcTopology.fromLibUsbPortNumbers(1, new int[]{2, 4});
        assertNotEquals(first, second);
        assertNotEquals(first.getPath(), second.getPath());
    }

    @Test
    public void unstableDoesNotFallBackToBusAddressOrDeviceName() {
        UvcTopology unstable = UvcTopology.unstable();
        assertFalse(unstable.isStable());
        assertNull(unstable.getPath());
        assertNull(unstable.getBusNumber());
        assertEquals(0, unstable.getPortNumbers().length);
        assertEquals(UvcTopology.unstable(), unstable);
    }

    @Test
    public void portsAreDefensivelyCopied() {
        int[] source = {2, 3};
        UvcTopology topology = UvcTopology.fromLibUsbPortNumbers(1, source);
        source[1] = 9;
        int[] exposed = topology.getPortNumbers();
        exposed[0] = 8;
        assertEquals("2.3", topology.getPath());
        assertArrayEquals(new int[]{2, 3}, topology.getPortNumbers());
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsEmptyPath() {
        UvcTopology.fromLibUsbPortNumbers(1, new int[0]);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsZeroPort() {
        UvcTopology.fromLibUsbPortNumbers(1, new int[]{2, 0});
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsInvalidBus() {
        UvcTopology.fromLibUsbPortNumbers(256, new int[]{2});
    }
}
