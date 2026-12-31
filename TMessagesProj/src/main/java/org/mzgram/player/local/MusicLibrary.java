package org.mzgram.player.local;

import org.mzgram.player.online.OnlineTrack;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Device data plus hybrid playlist resolution (local files + saved online tracks). */
final class MusicLibrary {
    static final int TITLE = 0, ARTIST = 1, NEWEST = 2, ALBUM = 3, DURATION = 4;

    static final class Track {
        final long id, albumId, added, size;
        final String path, title, artist, album, folderPath, folderName, mime;
        final int seconds, trackNumber;
        final String onlineVideoId;
        final String onlineCoverUrl;

        Track(long id, String path, String title, String artist, String album,
              String mime, int seconds, long added, long size) {
            this(id, 0L, path, title, artist, album, "", "", mime, seconds, added, size, 0, "", "");
        }

        Track(long id, long albumId, String path, String title, String artist, String album,
              String folderPath, String folderName, String mime, int seconds, long added, long size, int trackNumber) {
            this(id, albumId, path, title, artist, album, folderPath, folderName, mime, seconds, added, size, trackNumber, "", "");
        }

        Track(long id, long albumId, String path, String title, String artist, String album,
              String folderPath, String folderName, String mime, int seconds, long added, long size, int trackNumber,
              String onlineVideoId, String onlineCoverUrl) {
            this.id = id;
            this.albumId = albumId;
            this.path = path;
            this.title = title;
            this.artist = artist;
            this.album = album;
            this.folderPath = folderPath;
            this.folderName = folderName;
            this.mime = mime;
            this.seconds = seconds;
            this.added = added;
            this.size = size;
            this.trackNumber = trackNumber;
            this.onlineVideoId = onlineVideoId == null ? "" : onlineVideoId;
            this.onlineCoverUrl = onlineCoverUrl == null ? "" : onlineCoverUrl;
        }

        boolean isOnline() {
            return !onlineVideoId.isEmpty();
        }

        static Track fromOnline(OnlineTrack ot) {
            String key = MusicPlaylists.onlineKey(ot);
            return new Track(
                    ot.id.hashCode() & 0x7fffffffL,
                    0L,
                    key,
                    ot.title,
                    ot.artist,
                    ot.album,
                    "",
                    "",
                    "audio/webm",
                    ot.seconds,
                    0L,
                    0L,
                    0,
                    ot.id,
                    ot.coverUrl
            );
        }

        OnlineTrack toOnlineTrack() {
            return new OnlineTrack(
                    OnlineTrack.SOURCE_YOUTUBE,
                    OnlineTrack.KIND_SONG,
                    onlineVideoId,
                    "",
                    title,
                    artist,
                    album,
                    seconds,
                    onlineCoverUrl,
                    null
            );
        }

        boolean matches(String query, Locale locale) {
            return query.isEmpty()
                    || title.toLowerCase(locale).contains(query)
                    || artist.toLowerCase(locale).contains(query)
                    || album.toLowerCase(locale).contains(query)
                    || folderName.toLowerCase(locale).contains(query);
        }
    }

    static final class Group {
        final String key;
        final String title;
        final String subtitle;
        final Track coverTrack;
        final ArrayList<Track> tracks;
        final int totalSeconds;

        Group(String key, String title, String subtitle, Track coverTrack, ArrayList<Track> tracks) {
            this.key = key;
            this.title = title;
            this.subtitle = subtitle;
            this.coverTrack = coverTrack;
            this.tracks = tracks;
            this.totalSeconds = sumSeconds(tracks);
        }
    }

    private final Map<String, Track> files = new HashMap<>();

    static MusicLibrary empty() {
        return new MusicLibrary(Collections.emptyList());
    }

    MusicLibrary(List<Track> tracks) {
        for (Track track : tracks) {
            files.put(track.path, track);
        }
    }

    int size() {
        return files.size();
    }

    int count(Iterable<String> playlist) {
        return count(playlist, (Map<String, OnlineTrack>) null);
    }

    int count(Iterable<String> playlist, MusicPlaylists playlists) {
        return count(playlist, playlists == null ? null : playlists.onlineMeta);
    }

    int count(Iterable<String> playlist, Map<String, OnlineTrack> onlineMeta) {
        int n = 0;
        for (String path : playlist) {
            if (resolveOne(path, onlineMeta) != null) n++;
        }
        return n;
    }

    private Track resolveOne(String path, Map<String, OnlineTrack> onlineMeta) {
        if (path == null || path.isEmpty()) return null;
        if (MusicPlaylists.isOnlineKey(path)) {
            if (onlineMeta == null) return null;
            OnlineTrack ot = onlineMeta.get(path);
            return ot != null ? Track.fromOnline(ot) : null;
        }
        return files.get(path);
    }

    ArrayList<Track> resolve(Iterable<String> paths) {
        return resolve(paths, (Map<String, OnlineTrack>) null);
    }

    ArrayList<Track> resolve(Iterable<String> paths, MusicPlaylists playlists) {
        return resolve(paths, playlists == null ? null : playlists.onlineMeta);
    }

    ArrayList<Track> resolve(Iterable<String> paths, Map<String, OnlineTrack> onlineMeta) {
        ArrayList<Track> out = new ArrayList<>();
        for (String path : paths) {
            Track track = resolveOne(path, onlineMeta);
            if (track != null) out.add(track);
        }
        return out;
    }

    ArrayList<Track> select(Iterable<String> playlist, String query, int order, Locale locale) {
        return select(playlist, query, order, locale, (Map<String, OnlineTrack>) null);
    }

    ArrayList<Track> select(Iterable<String> playlist, String query, int order, Locale locale, MusicPlaylists playlists) {
        return select(playlist, query, order, locale, playlists == null ? null : playlists.onlineMeta);
    }

    ArrayList<Track> select(Iterable<String> playlist, String query, int order, Locale locale, Map<String, OnlineTrack> onlineMeta) {
        String needle = query == null ? "" : query.trim().toLowerCase(locale);
        ArrayList<Track> result = new ArrayList<>();
        if (playlist != null) {
            for (String path : playlist) {
                Track track = resolveOne(path, onlineMeta);
                if (track != null && track.matches(needle, locale)) result.add(track);
            }
            return result;
        }

        for (Track track : files.values()) {
            if (track.matches(needle, locale)) result.add(track);
        }
        sortTracks(result, order, locale);
        return result;
    }

    static void sortTracks(List<Track> result, int order, Locale locale) {
        Collator collator = Collator.getInstance(locale);
        collator.setStrength(Collator.PRIMARY);
        Comparator<Track> byTitle = Comparator.comparing(t -> t.title, collator);
        Comparator<Track> byArtist = Comparator.comparing(t -> t.artist, collator);
        Comparator<Track> byAlbum = Comparator.comparing(t -> t.album, collator);
        Comparator<Track> byTrackNum = Comparator.comparingInt(t -> t.trackNumber == 0 ? Integer.MAX_VALUE : t.trackNumber);
        Comparator<Track> sort;
        if (order == ARTIST) {
            sort = byArtist.thenComparing(byAlbum).thenComparing(byTrackNum).thenComparing(byTitle);
        } else if (order == ALBUM) {
            sort = byAlbum.thenComparing(byTrackNum).thenComparing(byTitle);
        } else if (order == NEWEST) {
            sort = Comparator.comparingLong((Track t) -> t.added).reversed().thenComparing(byTitle);
        } else if (order == DURATION) {
            sort = Comparator.comparingInt((Track t) -> t.seconds).reversed().thenComparing(byTitle);
        } else {
            sort = byTitle.thenComparing(byArtist);
        }
        result.sort(sort.thenComparing(t -> t.path));
    }

    ArrayList<Group> albums(String query, String unknownAlbum, String unknownArtist, Locale locale) {
        String needle = query == null ? "" : query.trim().toLowerCase(locale);
        LinkedHashMap<String, ArrayList<Track>> buckets = new LinkedHashMap<>();
        for (Track track : files.values()) {
            String albumName = track.album.isEmpty() ? unknownAlbum : track.album;
            String key = track.albumId > 0 ? ("id:" + track.albumId) : ("name:" + albumName.toLowerCase(locale));
            buckets.computeIfAbsent(key, k -> new ArrayList<>()).add(track);
        }
        Collator collator = Collator.getInstance(locale);
        collator.setStrength(Collator.PRIMARY);
        ArrayList<Group> groups = new ArrayList<>();
        for (Map.Entry<String, ArrayList<Track>> entry : buckets.entrySet()) {
            ArrayList<Track> list = entry.getValue();
            sortTracks(list, ALBUM, locale);
            Track first = list.get(0);
            String title = first.album.isEmpty() ? unknownAlbum : first.album;
            String artist = first.artist.isEmpty() ? unknownArtist : first.artist;
            if (!needle.isEmpty()
                    && !title.toLowerCase(locale).contains(needle)
                    && !artist.toLowerCase(locale).contains(needle)) {
                continue;
            }
            groups.add(new Group(entry.getKey(), title, artist, first, list));
        }
        groups.sort(Comparator.comparing((Group g) -> g.title, collator));
        return groups;
    }

    ArrayList<Group> artists(String query, String unknownArtist, Locale locale) {
        String needle = query == null ? "" : query.trim().toLowerCase(locale);
        LinkedHashMap<String, ArrayList<Track>> buckets = new LinkedHashMap<>();
        for (Track track : files.values()) {
            String name = track.artist.isEmpty() ? unknownArtist : track.artist;
            buckets.computeIfAbsent(name.toLowerCase(locale), k -> new ArrayList<>()).add(track);
        }
        Collator collator = Collator.getInstance(locale);
        collator.setStrength(Collator.PRIMARY);
        ArrayList<Group> groups = new ArrayList<>();
        for (Map.Entry<String, ArrayList<Track>> entry : buckets.entrySet()) {
            ArrayList<Track> list = entry.getValue();
            sortTracks(list, ALBUM, locale);
            Track first = list.get(0);
            String title = first.artist.isEmpty() ? unknownArtist : first.artist;
            if (!needle.isEmpty() && !title.toLowerCase(locale).contains(needle)) {
                continue;
            }
            groups.add(new Group(entry.getKey(), title, "", first, list));
        }
        groups.sort(Comparator.comparing((Group g) -> g.title, collator));
        return groups;
    }

    ArrayList<Group> folders(String query, Locale locale) {
        String needle = query == null ? "" : query.trim().toLowerCase(locale);
        LinkedHashMap<String, ArrayList<Track>> buckets = new LinkedHashMap<>();
        for (Track track : files.values()) {
            String key = track.folderPath.isEmpty() ? "/" : track.folderPath;
            buckets.computeIfAbsent(key, k -> new ArrayList<>()).add(track);
        }
        Collator collator = Collator.getInstance(locale);
        collator.setStrength(Collator.PRIMARY);
        ArrayList<Group> groups = new ArrayList<>();
        for (Map.Entry<String, ArrayList<Track>> entry : buckets.entrySet()) {
            ArrayList<Track> list = entry.getValue();
            sortTracks(list, TITLE, locale);
            Track first = list.get(0);
            String title = first.folderName.isEmpty() ? entry.getKey() : first.folderName;
            String shortPath = shortenPath(entry.getKey());
            if (!needle.isEmpty()
                    && !title.toLowerCase(locale).contains(needle)
                    && !shortPath.toLowerCase(locale).contains(needle)) {
                continue;
            }
            groups.add(new Group(entry.getKey(), title, shortPath, first, list));
        }
        groups.sort(Comparator.comparing((Group g) -> g.title, collator));
        return groups;
    }

    static String shortenPath(String path) {
        if (path == null) return "";
        String prefix = "/storage/emulated/0/";
        if (path.startsWith(prefix)) {
            return path.substring(prefix.length());
        }
        if (path.equals("/storage/emulated/0")) {
            return "Internal storage";
        }
        return path;
    }

    static int sumSeconds(Collection<Track> tracks) {
        int total = 0;
        for (Track t : tracks) total += Math.max(0, t.seconds);
        return total;
    }

    static String formatTrackTime(int seconds) {
        int safe = Math.max(0, seconds);
        int hours = safe / 3600;
        int minutes = (safe % 3600) / 60;
        int secs = safe % 60;
        if (hours > 0) {
            return String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, secs);
        }
        return String.format(Locale.ROOT, "%d:%02d", minutes, secs);
    }
}
