package com.cameratest.multicam;

import com.serenegiant.usb.UvcTopology;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class SysfsTopologyReaderTest {
    @Rule public TemporaryFolder root = new TemporaryFolder();

    @Test public void mapsCurrentBusAddressToPhysicalPortPath() throws IOException {
        device("1-1.4", 1, 3);
        device("1-1.6", 1, 4);
        UvcTopology topology = SysfsTopologyReader.read(root.getRoot(), "/dev/bus/usb/001/003");
        assertTrue(topology.isStable());
        assertEquals("1.4", topology.getPath());
        assertArrayEquals(new int[]{1, 4}, topology.getPortNumbers());
        assertEquals(Integer.valueOf(1), topology.getBusNumber());
    }

    @Test public void supportsDeeperHubPaths() throws IOException {
        device("2-1.4.2", 2, 9);
        UvcTopology topology = SysfsTopologyReader.read(root.getRoot(), "/dev/bus/usb/002/009");
        assertEquals("1.4.2", topology.getPath());
        assertArrayEquals(new int[]{1, 4, 2}, topology.getPortNumbers());
    }

    @Test public void ignoresRootHubsAndNonDeviceEntries() throws IOException {
        device("usb1", 1, 1);
        root.newFolder("1-1.4-config");
        assertFalse(SysfsTopologyReader.read(root.getRoot(), "/dev/bus/usb/001/003").isStable());
    }

    @Test public void ignoresInterfaceEntriesOnPosix() throws IOException {
        org.junit.Assume.assumeTrue(File.separatorChar == '/');
        device("1-1.4:1.0", 1, 3);
        assertFalse(SysfsTopologyReader.read(root.getRoot(), "/dev/bus/usb/001/003").isStable());
    }

    @Test public void addressMismatchDoesNotCreateBinding() throws IOException {
        device("1-1.4", 1, 3);
        assertFalse(SysfsTopologyReader.read(root.getRoot(), "/dev/bus/usb/001/004").isStable());
    }

    @Test public void ambiguousAddressIsUnstable() throws IOException {
        device("1-1.4", 1, 3);
        device("1-1.6", 1, 3);
        assertFalse(SysfsTopologyReader.read(root.getRoot(), "/dev/bus/usb/001/003").isStable());
    }

    @Test public void invalidPortOrMissingFilesAreUnstable() throws IOException {
        device("1-0", 1, 3);
        assertFalse(SysfsTopologyReader.read(root.getRoot(), "/dev/bus/usb/001/003").isStable());
        File missing = root.newFolder("1-1.5");
        assertFalse(SysfsTopologyReader.read(root.getRoot(), "/dev/bus/usb/001/003").isStable());
        assertFalse(SysfsTopologyReader.read(root.getRoot(), "not-a-device-path").isStable());
        assertFalse(SysfsTopologyReader.read(new File(root.getRoot(), "absent"), "/dev/bus/usb/001/003").isStable());
    }

    private void device(String name, int bus, int dev) throws IOException {
        File dir = root.newFolder(name);
        Files.write(new File(dir, "busnum").toPath(), String.valueOf(bus).getBytes(StandardCharsets.UTF_8));
        Files.write(new File(dir, "devnum").toPath(), String.valueOf(dev).getBytes(StandardCharsets.UTF_8));
    }
}
