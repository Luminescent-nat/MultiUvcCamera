package com.cameratest.multicam;

import com.cameratest.core.DeviceBinding;
import com.cameratest.core.DeviceIdentity;
import com.cameratest.core.DeviceInfo;
import com.cameratest.core.Format;
import com.cameratest.core.FrameInterval;
import com.cameratest.core.VideoMode;

import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public final class ControllerPersistenceTest {
    private static final VideoMode MODE = new VideoMode(Format.MJPEG, 1, 1, 640, 480,
            FrameInterval.discrete(333333, Collections.singletonList(333333)), 614400L);

    @Test public void unstableSessionModeIsNeverPersistedWithoutBinding() {
        assertNull(CameraController.persistableMode(null, MODE));
    }

    @Test public void stableTopologyBindingCanPersistMode() {
        DeviceInfo device = new DeviceInfo("usb#1", 3, "/dev/bus/usb/001/003", 1,
                0x1D6D, 0x0102, null, "camera", 1, Collections.singletonList(6), "6", true,
                Collections.emptyList());
        DeviceBinding binding = DeviceIdentity.bindingFor(device, "camera");
        assertSame(MODE, CameraController.persistableMode(binding, MODE));
    }
}
