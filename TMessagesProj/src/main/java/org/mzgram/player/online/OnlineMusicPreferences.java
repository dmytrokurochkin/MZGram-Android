package org.mzgram.player.online;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Preferences for online music search source, YouTube consent, and cached quick-picks for instant startup. */
public final class OnlineMusicPreferences {
    public static final int SOURCE_ALL = 0;
    public static final int SOURCE_YOUTUBE = 1;
    public static final int SOURCE_TELEGRAM = 2;

    private static final String PREFS = "mzgram_device_music";
    private static final String KEY_SOURCE = "online_source";
    private static final String KEY_YT_CONSENT = "online_yt_consent";
    private static final String KEY_HOME_CACHE = "online_home_cache_v2";
    private static final String KEY_HOME_CACHE_TS = "online_home_cache_ts_v2";
    public static final long HOME_CACHE_TTL_MS = 6L * 60L * 60L * 1000L; // 6 hours stability window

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

    public boolean isHomeCacheFresh() {
        long ts = prefs.getLong(KEY_HOME_CACHE_TS, 0L);
        return ts > 0L && (System.currentTimeMillis() - ts) < HOME_CACHE_TTL_MS;
    }

    public void clearHomeCache() {
        prefs.edit().remove(KEY_HOME_CACHE).remove(KEY_HOME_CACHE_TS).apply();
    }

    public void saveHomeCache(List<OnlineTrack> tracks) {
        if (tracks == null || tracks.isEmpty()) return;
        try {
            JSONArray arr = new JSONArray();
            int cap = Math.min(36, tracks.size());
            for (int i = 0; i < cap; i++) {
                OnlineTrack t = tracks.get(i);
                if (!t.isYouTube() || t.title.isEmpty()) continue;
                if (t.isSong() && t.id.length() != 11) continue;
                if (!t.isSong() && t.browseId.isEmpty()) continue;
                arr.put(new JSONObject()
                        .put("k", t.kind)
                        .put("id", t.id)
                        .put("bid", t.browseId)
                        .put("t", t.title)
                        .put("a", t.artist)
                        .put("al", t.album)
                        .put("s", t.seconds)
                        .put("c", t.coverUrl));
            }
            if (arr.length() > 0) {
                prefs.edit()
                        .putString(KEY_HOME_CACHE, arr.toString())
                        .putLong(KEY_HOME_CACHE_TS, System.currentTimeMillis())
                        .apply();
            }
        } catch (Throwable ignored) {
        }
    }

    public ArrayList<OnlineTrack> loadHomeCache() {
        ArrayList<OnlineTrack> out = new ArrayList<>();
        try {
            String raw = prefs.getString(KEY_HOME_CACHE, "");
            if (raw == null || raw.isEmpty()) return out;
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                int kind = o.optInt("k", OnlineTrack.KIND_SONG);
                String id = o.optString("id", "");
                String bid = o.optString("bid", "");
                String title = o.optString("t", "");
                if (title.isEmpty()) continue;
                if (kind == OnlineTrack.KIND_SONG && id.length() != 11) continue;
                if (kind != OnlineTrack.KIND_SONG && bid.isEmpty()) continue;
                out.add(new OnlineTrack(
                        OnlineTrack.SOURCE_YOUTUBE,
                        kind,
                        id,
                        bid,
                        title,
                        o.optString("a", ""),
                        o.optString("al", ""),
                        o.optInt("s", 0),
                        o.optString("c", ""),
                        null
                ));
            }
        } catch (Throwable ignored) {
        }
        return out;
    }
}
