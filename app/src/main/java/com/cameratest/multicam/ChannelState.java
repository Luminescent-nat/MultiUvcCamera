package com.cameratest.multicam;

/** UI-visible lifecycle for one independently failing/retrying channel. */
public enum ChannelState {
    UNCONFIGURED,
    NO_DEVICE,
    PERMISSION_REQUIRED,
    PERMISSION_DENIED,
    READY,
    OPENING,
    STREAMING,
    STALLED,
    DISCONNECTED,
    RECONNECT_WAIT,
    ERROR,
    STOPPING
}
