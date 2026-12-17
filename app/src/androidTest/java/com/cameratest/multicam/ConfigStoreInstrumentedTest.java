package com.cameratest.multicam;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.cameratest.core.AppConfig;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class ConfigStoreInstrumentedTest {
    private Context context;

    @Before public void clear() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        clearConfig();
    }

    @After public void restoreSafeDefault() {
        clearConfig();
    }

    private void clearConfig() {
        context.getSharedPreferences("camera_config", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test public void sixChannelConfigurationRoundTrips() {
        ConfigStore store = new ConfigStore(context);
        assertTrue(store.save(AppConfig.createDefault(6)));
        AppConfig loaded = new ConfigStore(context).load();
        assertEquals(6, loaded.getChannelCount());
        assertEquals(6, loaded.getChannels().size());
    }

    @Test public void invalidPersistedCountFallsBackToSafeDefault() {
        context.getSharedPreferences("camera_config", Context.MODE_PRIVATE).edit().putInt("channelCount", 7).commit();
        AppConfig loaded = new ConfigStore(context).load();
        assertEquals(2, loaded.getChannelCount());
    }

    @Test public void malformedModeDoesNotCrashLoad() {
        context.getSharedPreferences("camera_config", Context.MODE_PRIVATE).edit()
                .putInt("channelCount", 1).putString("channel.1.format", "MJPEG").commit();
        AppConfig loaded = new ConfigStore(context).load();
        assertEquals(1, loaded.getChannelCount());
        assertEquals(null, loaded.getChannels().get(0).getMode());
    }
}
