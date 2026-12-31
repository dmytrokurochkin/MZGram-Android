package org.mzgram.player.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputFilter;
import android.widget.EditText;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.mzgram.player.online.OnlineTrack;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;

/** Private to this installation, separate from account settings and their cloud backup. */
public final class MusicPlaylists {
    static final String ONLINE_PREFIX = "yt:";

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
    final LinkedHashMap<String, OnlineTrack> onlineMeta = new LinkedHashMap<>();
    int order;

    static boolean isOnlineKey(String key) {
        return key != null && key.startsWith(ONLINE_PREFIX) && key.length() > ONLINE_PREFIX.length();
    }

    static String onlineKey(OnlineTrack track) {
        if (track == null || !track.isYouTube() || track.id.isEmpty()) return "";
        return ONLINE_PREFIX + track.id;
    }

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
        String metaJson = preferences.getString("online_tracks", "{}");
        if (!metaJson.isEmpty()) {
            try {
                JSONObject obj = new JSONObject(metaJson);
                Iterator<String> keys = obj.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    JSONObject o = obj.optJSONObject(key);
                    if (o == null) continue;
                    String id = o.optString("id", "");
                    String title = o.optString("title", "");
                    if (id.isEmpty() || title.isEmpty()) continue;
                    onlineMeta.put(key, new OnlineTrack(
                            OnlineTrack.SOURCE_YOUTUBE,
                            OnlineTrack.KIND_SONG,
                            id,
                            "",
                            title,
                            o.optString("artist", ""),
                            o.optString("album", ""),
                            o.optInt("seconds", 0),
                            o.optString("coverUrl", ""),
                            null
                    ));
                }
            } catch (JSONException ignored) {
            }
        }
    }

    OnlineTrack getOnlineTrack(String key) {
        return key == null ? null : onlineMeta.get(key);
    }

    void rememberOnline(OnlineTrack track) {
        String key = onlineKey(track);
        if (key.isEmpty()) return;
        onlineMeta.put(key, track);
        saveOnlineMeta();
    }

    boolean isOnlineFavorite(OnlineTrack track) {
        String key = onlineKey(track);
        return !key.isEmpty() && favorites.contains(key);
    }

    boolean toggleOnlineFavorite(OnlineTrack track) {
        String key = onlineKey(track);
        if (key.isEmpty()) return false;
        rememberOnline(track);
        return toggleFavorite(key);
    }

    boolean addOnlineToPlaylist(Playlist playlist, OnlineTrack track) {
        if (playlist == null) return false;
        String key = onlineKey(track);
        if (key.isEmpty()) return false;
        rememberOnline(track);
        boolean added = playlist.paths.add(key);
        if (added) save();
        return added;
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

    private void saveOnlineMeta() {
        JSONObject obj = new JSONObject();
        for (String key : onlineMeta.keySet()) {
            OnlineTrack t = onlineMeta.get(key);
            if (t == null) continue;
            try {
                JSONObject o = new JSONObject();
                o.put("id", t.id);
                o.put("title", t.title);
                o.put("artist", t.artist);
                o.put("album", t.album);
                o.put("seconds", t.seconds);
                o.put("coverUrl", t.coverUrl);
                obj.put(key, o);
            } catch (JSONException ignored) {
            }
        }
        preferences.edit().putString("online_tracks", obj.toString()).apply();
    }

    private static String keyForMessage(MessageObject mo) {
        if (mo == null) return "";
        if (DeviceMusic.isOnlineYouTube(mo)) {
            String vid = DeviceMusic.onlineVideoId(mo);
            return vid.isEmpty() ? "" : ONLINE_PREFIX + vid;
        }
        if (DeviceMusic.isLocal(mo) && mo.messageOwner != null && mo.messageOwner.attachPath != null) {
            return mo.messageOwner.attachPath;
        }
        return "";
    }

    private static OnlineTrack onlineTrackFromMessage(MessageObject mo) {
        if (mo == null || !DeviceMusic.isOnlineYouTube(mo)) return null;
        String vid = DeviceMusic.onlineVideoId(mo);
        if (vid.isEmpty()) return null;
        String title = mo.getMusicTitle();
        String artist = mo.getMusicAuthor();
        int dur = (int) Math.max(0, mo.getDuration());
        String cover = DeviceMusic.onlineCoverUrl(mo);
        return new OnlineTrack(OnlineTrack.SOURCE_YOUTUBE, OnlineTrack.KIND_SONG, vid, "",
                title == null ? "" : title, artist == null ? "" : artist, "", dur, cover, null);
    }

    public static boolean isFavoriteMessage(Context context, MessageObject mo) {
        String key = keyForMessage(mo);
        if (context == null || key.isEmpty()) return false;
        try {
            return new MusicPlaylists(context).isFavorite(key);
        } catch (JSONException e) {
            return false;
        }
    }

    public static boolean toggleFavoriteMessage(Context context, MessageObject mo) {
        String key = keyForMessage(mo);
        if (context == null || key.isEmpty()) return false;
        try {
            MusicPlaylists pl = new MusicPlaylists(context);
            OnlineTrack ot = onlineTrackFromMessage(mo);
            if (ot != null) pl.rememberOnline(ot);
            return pl.toggleFavorite(key);
        } catch (JSONException e) {
            return false;
        }
    }

    public static void showAddToPlaylistForMessage(Context context, MessageObject mo,
                                                   Theme.ResourcesProvider rp,
                                                   Utilities.Callback<Integer> onResultRes) {
        String key = keyForMessage(mo);
        if (context == null || key.isEmpty()) return;
        MusicPlaylists pl;
        try {
            pl = new MusicPlaylists(context);
        } catch (JSONException e) {
            return;
        }
        OnlineTrack ot = onlineTrackFromMessage(mo);
        CharSequence[] items = new CharSequence[pl.lists.size() + 1];
        items[0] = "+ " + LocaleController.getString(R.string.MZMusicNewList);
        for (int i = 0; i < pl.lists.size(); i++) {
            Playlist p = pl.lists.get(i);
            items[i + 1] = p.name + "  (" + p.paths.size() + ")";
        }
        new AlertDialog.Builder(context, rp)
                .setTitle(LocaleController.getString(R.string.MZMusicAdd))
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        EditText input = new EditText(context);
                        input.setSingleLine();
                        input.setHint(LocaleController.getString(R.string.MZMusicName));
                        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(64)});
                        FrameLayout wrap = new FrameLayout(context);
                        int pad = AndroidUtilities.dp(20);
                        wrap.setPadding(pad, AndroidUtilities.dp(8), pad, 0);
                        wrap.addView(input);
                        AlertDialog createDlg = new AlertDialog.Builder(context, rp)
                                .setTitle(LocaleController.getString(R.string.MZMusicNewList))
                                .setView(wrap)
                                .setNegativeButton(LocaleController.getString(R.string.MZMusicCancel), null)
                                .setPositiveButton(LocaleController.getString(R.string.MZChatsMenuSave), null)
                                .create();
                        createDlg.show();
                        createDlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                            String name = input.getText().toString().trim();
                            if (name.isEmpty() || pl.nameUsed(name, null)) {
                                input.setError(LocaleController.getString(name.isEmpty() ? R.string.MZMusicName : R.string.MZMusicDuplicate));
                                return;
                            }
                            Playlist np = new Playlist(name);
                            if (ot != null) pl.rememberOnline(ot);
                            np.paths.add(key);
                            pl.lists.add(np);
                            pl.save();
                            createDlg.dismiss();
                            if (onResultRes != null) onResultRes.run(R.string.MZMusicAdded);
                        });
                    } else {
                        if (ot != null) pl.rememberOnline(ot);
                        boolean added = pl.lists.get(which - 1).paths.add(key);
                        if (added) pl.save();
                        if (onResultRes != null) {
                            onResultRes.run(added ? R.string.MZMusicAdded : R.string.MZMusicAlready);
                        }
                    }
                })
                .show();
    }
}
