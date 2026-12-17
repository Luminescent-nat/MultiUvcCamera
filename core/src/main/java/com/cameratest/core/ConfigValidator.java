package com.cameratest.core;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Central configuration validation used by both construction and storage adapters. */
public final class ConfigValidator {
    public static final int MIN_CHANNELS = 1;
    public static final int MAX_CHANNELS = 6;

    private ConfigValidator() {
    }

    public static void validate(AppConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("config is required");
        }
        validateFields(config.getSchemaVersion(), config.getRevision(),
                config.getChannelCount(), config.getChannels(), config.getLinkReference());
    }

    static void validateFields(int schemaVersion, long revision, int channelCount,
                               List<ChannelConfig> channels, LinkReference linkReference) {
        if (schemaVersion <= 0) {
            throw new IllegalArgumentException("schemaVersion must be positive");
        }
        if (revision < 0) {
            throw new IllegalArgumentException("revision cannot be negative");
        }
        if (channelCount < MIN_CHANNELS || channelCount > MAX_CHANNELS) {
            throw new IllegalArgumentException("channelCount must be in 1..6");
        }
        if (channels == null) {
            throw new IllegalArgumentException("channels are required");
        }
        if (channels.size() != channelCount) {
            throw new IllegalArgumentException("channels size must equal channelCount");
        }
        if (linkReference == null || linkReference.getSource() == null) {
            throw new IllegalArgumentException("known linkReference source is required");
        }
        Set<Integer> ids = new HashSet<Integer>();
        for (ChannelConfig channel : channels) {
            if (channel == null) {
                throw new IllegalArgumentException("channel cannot be null");
            }
            int id = channel.getChannelId();
            if (id < MIN_CHANNELS || id > channelCount || !ids.add(id)) {
                throw new IllegalArgumentException("channel ids must be unique and contiguous from 1");
            }
        }
    }
}
