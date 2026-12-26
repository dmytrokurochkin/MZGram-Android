package org.mzgram.player.online;

import android.content.Context;
import android.content.SharedPreferences;

/** Preferences for online music search source and YouTube network consent. */
public final class OnlineMusicPreferences {
    public static final int SOURCE_ALL = 0;
    public static final int SOURCE_YOUTUBE = 1;
    public static final int SOURCE_TELEGRAM = 2;

    private static final String PREFS = "mzgram_device_music";
    private static final String KEY_SOURCE = "online_source";
    private static final String KEY_YT_CONSENT = "online_yt_consent";

    private final SharedPreferences prefs;

    public OnlineMusicPreferences(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public int getSource() {
        int v = prefs.getInt(KEY_SOURCE, SOURCE_ALL);
        return (v >= SOURCE_ALL && v <= SOURCE_TELEGRAM) ? v : SOURCE_ALL;
    }

    public void setSource(int source) {
        prefs.edit().putInt(KEY_SOURCE, source).apply();
    }

    public boolean isYouTubeConsented() {
        return prefs.getBoolean(KEY_YT_CONSENT, false);
    }

    public void setYouTubeConsented(boolean consented) {
        prefs.edit().putBoolean(KEY_YT_CONSENT, consented).apply();
    }

    public boolean includesYouTube() {
        int s = getSource();
        return s == SOURCE_ALL || s == SOURCE_YOUTUBE;
    }

    public boolean includesTelegram() {
        int s = getSource();
        return s == SOURCE_ALL || s == SOURCE_TELEGRAM;
    }
}
