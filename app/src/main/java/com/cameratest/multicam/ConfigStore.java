package com.cameratest.multicam;

import android.content.Context;
import android.content.SharedPreferences;

import com.cameratest.core.AppConfig;
import com.cameratest.core.ChannelConfig;
import com.cameratest.core.DeviceBinding;
import com.cameratest.core.Format;
import com.cameratest.core.FrameInterval;
import com.cameratest.core.IdentityKind;
import com.cameratest.core.LinkReference;
import com.cameratest.core.VideoMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Small, atomic SharedPreferences store. Native capability inspection remains authoritative. */
public final class ConfigStore {
    private static final String NAME = "camera_config";
    private final SharedPreferences preferences;
    private volatile String lastLoadError;

    public ConfigStore(Context context) {
        preferences = context.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public String getLastLoadError() { return lastLoadError; }

    public AppConfig load() {
        try {
            int count = preferences.getInt("channelCount", 2);
            if (count < 1 || count > 6) count = 2;
            long revision = preferences.getLong("revision", 0L);
            List<ChannelConfig> channels = new ArrayList<ChannelConfig>(count);
            for (int id = 1; id <= count; id++) {
                String prefix = "channel." + id + ".";
                DeviceBinding binding = null;
                String stableKey = preferences.getString(prefix + "stableKey", null);
                if (stableKey != null) {
                    String kindValue = preferences.getString(prefix + "identityKind", "");
                    IdentityKind kind = IdentityKind.valueOf(kindValue);
                    binding = new DeviceBinding(stableKey, kind,
                            preferences.getInt(prefix + "vid", 0),
                            preferences.getInt(prefix + "pid", 0),
                            preferences.getString(prefix + "serial", null),
                            preferences.getString(prefix + "topology", null),
                            preferences.getString(prefix + "displayName", "USB Camera"));
                }
                VideoMode mode = null;
                String formatValue = preferences.getString(prefix + "format", null);
                if (binding != null && formatValue != null) {
                    int interval = preferences.getInt(prefix + "interval", 0);
                    mode = new VideoMode(Format.valueOf(formatValue),
                            preferences.getInt(prefix + "formatIndex", -1),
                            preferences.getInt(prefix + "frameIndex", -1),
                            preferences.getInt(prefix + "width", 0),
                            preferences.getInt(prefix + "height", 0),
                            FrameInterval.discrete(interval, Collections.singletonList(interval)),
                            nullableLong(preferences, prefix + "maxBuffer", -1L));
                }
                channels.add(new ChannelConfig(id, binding, mode,
                        preferences.getBoolean(prefix + "autoStart", true)));
            }
            LinkReference link = loadLink();
            AppConfig config = new AppConfig(1, revision, count, channels, link,
                    preferences.getBoolean("loggingEnabled", true));
            lastLoadError = null;
            return config;
        } catch (RuntimeException exception) {
            lastLoadError = "配置损坏，已使用安全默认：" + exception.getClass().getSimpleName();
            return AppConfig.createDefault(2);
        }
    }

    private LinkReference loadLink() {
        String sourceValue = preferences.getString("link.source", LinkReference.Source.UNKNOWN.name());
        LinkReference.Source source = LinkReference.Source.valueOf(sourceValue);
        long rate = preferences.getLong("link.rate", -1L);
        return new LinkReference(source, rate > 0 ? rate : null,
                preferences.getString("link.label", "UNKNOWN"));
    }

    public boolean save(AppConfig config) {
        SharedPreferences.Editor editor = preferences.edit().clear();
        editor.putInt("channelCount", config.getChannelCount());
        editor.putLong("revision", config.getRevision());
        editor.putBoolean("loggingEnabled", config.isLoggingEnabled());
        LinkReference link = config.getLinkReference();
        editor.putString("link.source", link.getSource().name());
        editor.putString("link.label", link.getLabel());
        if (link.getReferenceRateBps() != null) editor.putLong("link.rate", link.getReferenceRateBps());
        for (ChannelConfig channel : config.getChannels()) {
            String prefix = "channel." + channel.getChannelId() + ".";
            editor.putBoolean(prefix + "autoStart", channel.isAutoStart());
            DeviceBinding binding = channel.getBinding();
            if (binding != null) {
                editor.putString(prefix + "stableKey", binding.getStableKey());
                editor.putString(prefix + "identityKind", binding.getIdentityKind().name());
                editor.putInt(prefix + "vid", binding.getVid());
                editor.putInt(prefix + "pid", binding.getPid());
                editor.putString(prefix + "serial", binding.getSerial());
                editor.putString(prefix + "topology", binding.getTopologyPath());
                editor.putString(prefix + "displayName", binding.getDisplayName());
            }
            VideoMode mode = channel.getMode();
            if (mode != null) {
                editor.putString(prefix + "format", mode.getFormat().name());
                editor.putInt(prefix + "formatIndex", mode.getFormatIndex());
                editor.putInt(prefix + "frameIndex", mode.getFrameIndex());
                editor.putInt(prefix + "width", mode.getWidthPx());
                editor.putInt(prefix + "height", mode.getHeightPx());
                editor.putInt(prefix + "interval", mode.getInterval().getSelected100ns());
                if (mode.getMaxFrameBufferBytes() != null) {
                    editor.putLong(prefix + "maxBuffer", mode.getMaxFrameBufferBytes());
                }
            }
        }
        return editor.commit();
    }

    private static Long nullableLong(SharedPreferences preferences, String key, long absent) {
        long value = preferences.getLong(key, absent);
        return value == absent ? null : value;
    }
}
