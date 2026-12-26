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
    final LinkedHashSet<String> favorites = new LinkedHashSet<>();
    int order;

    MusicPlaylists(Context context) throws JSONException {
        preferences = context.getSharedPreferences("mzgram_device_music", Context.MODE_PRIVATE);
        order = preferences.getInt("order", MusicLibrary.TITLE);
        if (order < MusicLibrary.TITLE || order > MusicLibrary.DURATION) {
            order = MusicLibrary.TITLE;
        }
        JSONArray array = new JSONArray(preferences.getString("playlists", "[]"));
        for (int i = 0; i < array.length(); ++i) {
            JSONArray entry = array.getJSONArray(i);
            Playlist playlist = new Playlist(entry.getString(0));
            for (int j = 1; j < entry.length(); ++j) playlist.paths.add(entry.getString(j));
            lists.add(playlist);
        }
        JSONArray favArray = new JSONArray(preferences.getString("favorites", "[]"));
        for (int i = 0; i < favArray.length(); ++i) {
            String path = favArray.optString(i, "");
            if (!path.isEmpty()) favorites.add(path);
        }
    }

    void sortBy(int value) {
        order = value;
        preferences.edit().putInt("order", value).apply();
    }

    boolean isFavorite(String path) {
        return path != null && favorites.contains(path);
    }

    boolean toggleFavorite(String path) {
        if (path == null || path.isEmpty()) return false;
        boolean added;
        if (favorites.contains(path)) {
            favorites.remove(path);
            added = false;
        } else {
            favorites.add(path);
            added = true;
        }
        saveFavorites();
        return added;
    }

    boolean move(Playlist playlist, String path, int delta) {
        if (playlist == null || path == null || delta == 0) return false;
        ArrayList<String> ordered = new ArrayList<>(playlist.paths);
        int index = ordered.indexOf(path);
        int target = index + delta;
        if (index < 0 || target < 0 || target >= ordered.size()) return false;
        ordered.remove(index);
        ordered.add(target, path);
        playlist.paths.clear();
        playlist.paths.addAll(ordered);
        save();
        return true;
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

    private void saveFavorites() {
        JSONArray array = new JSONArray();
        for (String path : favorites) array.put(path);
        preferences.edit().putString("favorites", array.toString()).apply();
    }
}
