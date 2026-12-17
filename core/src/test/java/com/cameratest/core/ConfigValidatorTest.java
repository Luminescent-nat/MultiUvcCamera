package com.cameratest.core;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ConfigValidatorTest {
    @Test
    public void oneAndSixChannelsAccepted() {
        assertEquals(1, AppConfig.createDefault(1).getChannels().size());
        AppConfig six = AppConfig.createDefault(6);
        assertEquals(6, six.getChannelCount());
        assertEquals(6, six.getChannels().get(5).getChannelId());
    }

    @Test(expected = IllegalArgumentException.class)
    public void zeroChannelsRejected() {
        AppConfig.createDefault(0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void sevenChannelsRejected() {
        AppConfig.createDefault(7);
    }

    @Test(expected = IllegalArgumentException.class)
    public void negativeChannelsRejected() {
        AppConfig.createDefault(-1);
    }

    @Test(expected = IllegalArgumentException.class)
    public void channelSevenRejected() {
        new ChannelConfig(7, null, null, true);
    }

    @Test(expected = IllegalArgumentException.class)
    public void negativeChannelRejected() {
        new ChannelConfig(-1, null, null, true);
    }

    @Test(expected = IllegalArgumentException.class)
    public void duplicateChannelIdsRejected() {
        new AppConfig(1, 0, 2,
                Arrays.asList(new ChannelConfig(1, null, null, true),
                        new ChannelConfig(1, null, null, true)),
                LinkReference.unknown(), true);
    }

    @Test(expected = IllegalArgumentException.class)
    public void outOfRangeChannelIdRejected() {
        new AppConfig(1, 0, 2,
                Arrays.asList(new ChannelConfig(1, null, null, true),
                        new ChannelConfig(3, null, null, true)),
                LinkReference.unknown(), true);
    }

    @Test(expected = IllegalArgumentException.class)
    public void channelListSizeMustMatchCount() {
        new AppConfig(1, 0, 2,
                Collections.singletonList(new ChannelConfig(1, null, null, true)),
                LinkReference.unknown(), true);
    }

    @Test(expected = IllegalArgumentException.class)
    public void nullLinkReferenceRejectedAsUnknownValue() {
        new AppConfig(1, 0, 1,
                Collections.singletonList(new ChannelConfig(1, null, null, true)),
                null, true);
    }

    @Test(expected = IllegalArgumentException.class)
    public void nullLinkSourceRejected() {
        new LinkReference(null, null, "unknown");
    }

    @Test(expected = IllegalArgumentException.class)
    public void unknownLinkCannotFabricateRate() {
        new LinkReference(LinkReference.Source.UNKNOWN, 480_000_000L, "unknown");
    }

    @Test(expected = IllegalArgumentException.class)
    public void customLinkRequiresPositiveRate() {
        new LinkReference(LinkReference.Source.USER_CUSTOM, 0L, "custom");
    }

    @Test(expected = IllegalArgumentException.class)
    public void negativeRevisionRejected() {
        new AppConfig(1, -1, 1,
                Collections.singletonList(new ChannelConfig(1, null, null, true)),
                LinkReference.unknown(), true);
    }

    @Test(expected = IllegalArgumentException.class)
    public void invalidSchemaVersionRejected() {
        new AppConfig(0, 0, 1,
                Collections.singletonList(new ChannelConfig(1, null, null, true)),
                LinkReference.unknown(), true);
    }

    @Test(expected = IllegalArgumentException.class)
    public void modeWithoutBindingRejected() {
        new ChannelConfig(1, null, ModelTest.mode(Format.MJPEG, 640, 480, 333333), true);
    }

    @Test
    public void channelListIsImmutableAndDefensivelyCopied() {
        List<ChannelConfig> source = new ArrayList<ChannelConfig>();
        source.add(new ChannelConfig(1, null, null, true));
        AppConfig config = new AppConfig(1, 0, 1, source, LinkReference.unknown(), true);
        source.clear();
        assertEquals(1, config.getChannels().size());
        assertTrue(config.isLoggingEnabled());
    }

    @Test(expected = UnsupportedOperationException.class)
    public void returnedChannelsCannotBeModified() {
        AppConfig.createDefault(1).getChannels().clear();
    }
}
