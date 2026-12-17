package com.cameratest.core;

/** Immutable per-channel persisted selection. */
public final class ChannelConfig {
    private final int channelId;
    private final DeviceBinding binding;
    private final VideoMode mode;
    private final boolean autoStart;

    public ChannelConfig(int channelId, DeviceBinding binding, VideoMode mode,
                         boolean autoStart) {
        if (channelId < 1 || channelId > ConfigValidator.MAX_CHANNELS) {
            throw new IllegalArgumentException("channelId must be in 1..6");
        }
        if (binding == null && mode != null) {
            throw new IllegalArgumentException("a mode requires a device binding");
        }
        this.channelId = channelId;
        this.binding = binding;
        this.mode = mode;
        this.autoStart = autoStart;
    }

    public int getChannelId() {
        return channelId;
    }

    public DeviceBinding getBinding() {
        return binding;
    }

    public VideoMode getMode() {
        return mode;
    }

    public boolean isAutoStart() {
        return autoStart;
    }
}
