package org.mzgram.player.local;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.LinkedHashSet;

/** Private to this installation, separate from account settings and their cloud backup. */
final class MusicPlaylists {
    static final class Playlist {
        String name;
        final LinkedHashSet<String> paths = new LinkedHashSet<>();

        Playlist(String name) {
            this.name = name;
        }
    }

    private final SharedPreferences preferences;
    final ArrayList<Playlist> lists = new ArrayList<>();
    int order;

    MusicPlaylists(Context context) throws JSONException {
        preferences = context.getSharedPreferences("mzgram_device_music", Context.MODE_PRIVATE);
        order = preferences.getInt("order", MusicLibrary.TITLE);
        JSONArray array = new JSONArray(preferences.getString("playlists", "[]"));
        for (int i = 0; i < array.length(); ++i) {
            JSONArray entry = array.getJSONArray(i);
            Playlist playlist = new Playlist(entry.getString(0));
            for (int j = 1; j < entry.length(); ++j) playlist.paths.add(entry.getString(j));
            lists.add(playlist);
        }
    }

    void sortBy(int value) {
        order = value;
        preferences.edit().putInt("order", value).apply();
    }

    boolean nameUsed(String name, Playlist except) {
        for (Playlist playlist : lists) {
            if (playlist != except && playlist.name.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    void save() {
        JSONArray array = new JSONArray();
        for (Playlist playlist : lists) {
            JSONArray entry = new JSONArray().put(playlist.name);
            for (String path : playlist.paths) entry.put(path);
            array.put(entry);
        }
        preferences.edit().putString("playlists", array.toString()).apply();
    }
}
