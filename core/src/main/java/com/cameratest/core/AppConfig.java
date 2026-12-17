package com.cameratest.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Validated immutable application configuration. */
public final class AppConfig {
    private final int schemaVersion;
    private final long revision;
    private final int channelCount;
    private final List<ChannelConfig> channels;
    private final LinkReference linkReference;
    private final boolean loggingEnabled;

    public AppConfig(int schemaVersion, long revision, int channelCount,
                     List<ChannelConfig> channels, LinkReference linkReference,
                     boolean loggingEnabled) {
        ConfigValidator.validateFields(schemaVersion, revision, channelCount, channels,
                linkReference);
        this.schemaVersion = schemaVersion;
        this.revision = revision;
        this.channelCount = channelCount;
        this.channels = Collections.unmodifiableList(
                new ArrayList<ChannelConfig>(channels));
        this.linkReference = linkReference;
        this.loggingEnabled = loggingEnabled;
    }

    public static AppConfig createDefault(int channelCount) {
        if (channelCount < ConfigValidator.MIN_CHANNELS
                || channelCount > ConfigValidator.MAX_CHANNELS) {
            throw new IllegalArgumentException("channelCount must be in 1..6");
        }
        List<ChannelConfig> channels = new ArrayList<ChannelConfig>(channelCount);
        for (int id = 1; id <= channelCount; id++) {
            channels.add(new ChannelConfig(id, null, null, true));
        }
        return new AppConfig(1, 0L, channelCount, channels, LinkReference.unknown(), true);
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public long getRevision() {
        return revision;
    }

    public int getChannelCount() {
        return channelCount;
    }

    public List<ChannelConfig> getChannels() {
        return channels;
    }

    public LinkReference getLinkReference() {
        return linkReference;
    }

    public boolean isLoggingEnabled() {
        return loggingEnabled;
    }
}
