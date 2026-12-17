package com.cameratest.multicam;

import android.view.Surface;

import com.cameratest.core.CapabilitySet;
import com.cameratest.core.DeviceInfo;
import com.cameratest.core.VideoMode;

/** App-facing narrow UVC boundary; implementations perform no per-frame Java allocation. */
public interface CameraBackend {
    Inspection inspect(DeviceInfo device) throws CameraException;
    Session open(DeviceInfo device, VideoMode mode, Surface surface) throws CameraException;

    final class Inspection {
        private final DeviceInfo device;
        private final CapabilitySet capabilities;
        public Inspection(DeviceInfo device, CapabilitySet capabilities) {
            this.device = device; this.capabilities = capabilities;
        }
        public DeviceInfo getDevice() { return device; }
        public CapabilitySet getCapabilities() { return capabilities; }
    }

    interface Session {
        Stats readStats() throws CameraException;
        VideoMode getActualMode();
        void close();
    }

    final class Stats {
        private final long windowStartMonoNs;
        private final long windowEndMonoNs;
        private final long framesReceived;
        private final long framesRendered;
        private final long framesDropped;
        private final long actualBytesSum;
        private final boolean byteMeasurementValid;
        private final Long maxFrameBytes;
        private final long cumulativeFrames;
        private final long lastFrameMonoNs;
        private final long nativeErrorCount;

        public Stats(long windowStartMonoNs, long windowEndMonoNs, long framesReceived,
                     long framesRendered, long framesDropped, long actualBytesSum,
                     boolean byteMeasurementValid, Long maxFrameBytes, long cumulativeFrames,
                     long lastFrameMonoNs, long nativeErrorCount) {
            this.windowStartMonoNs = windowStartMonoNs;
            this.windowEndMonoNs = windowEndMonoNs;
            this.framesReceived = framesReceived;
            this.framesRendered = framesRendered;
            this.framesDropped = framesDropped;
            this.actualBytesSum = actualBytesSum;
            this.byteMeasurementValid = byteMeasurementValid;
            this.maxFrameBytes = maxFrameBytes;
            this.cumulativeFrames = cumulativeFrames;
            this.lastFrameMonoNs = lastFrameMonoNs;
            this.nativeErrorCount = nativeErrorCount;
        }
        public long getWindowStartMonoNs() { return windowStartMonoNs; }
        public long getWindowEndMonoNs() { return windowEndMonoNs; }
        public long getFramesReceived() { return framesReceived; }
        public long getFramesRendered() { return framesRendered; }
        public long getFramesDropped() { return framesDropped; }
        public long getActualBytesSum() { return actualBytesSum; }
        public boolean isByteMeasurementValid() { return byteMeasurementValid; }
        public Long getMaxFrameBytes() { return maxFrameBytes; }
        public long getCumulativeFrames() { return cumulativeFrames; }
        public long getLastFrameMonoNs() { return lastFrameMonoNs; }
        public long getNativeErrorCount() { return nativeErrorCount; }

        public Double measuredFps() {
            long elapsed = windowEndMonoNs - windowStartMonoNs;
            return framesReceived >= 2 && elapsed >= 500_000_000L
                    ? framesReceived * 1_000_000_000d / elapsed : null;
        }
        public Long measuredBitrateBps() {
            long elapsed = windowEndMonoNs - windowStartMonoNs;
            return byteMeasurementValid && framesReceived >= 2 && elapsed >= 500_000_000L
                    ? Math.round(actualBytesSum * 8d * 1_000_000_000d / elapsed) : null;
        }
    }

    final class CameraException extends Exception {
        private final String code;
        private final Integer nativeCode;
        public CameraException(String code, String message) { this(code, message, null, null); }
        public CameraException(String code, String message, Throwable cause) { this(code, message, null, cause); }
        public CameraException(String code, String message, Integer nativeCode, Throwable cause) {
            super(message, cause); this.code = code; this.nativeCode = nativeCode;
        }
        public String getCode() { return code; }
        public Integer getNativeCode() { return nativeCode; }
    }
}
