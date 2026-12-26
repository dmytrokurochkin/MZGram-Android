package org.mzgram.player.local;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Device data only. A playlist is an ordered set of paths, never a copy of the files. */
final class MusicLibrary {
    static final int TITLE = 0, ARTIST = 1, NEWEST = 2;

    static final class Track {
        final long id, added, size;
        final String path, title, artist, album, mime;
        final int seconds;

        Track(long id, String path, String title, String artist, String album,
              String mime, int seconds, long added, long size) {
            this.id = id;
            this.path = path;
            this.title = title;
            this.artist = artist;
            this.album = album;
            this.mime = mime;
            this.seconds = seconds;
            this.added = added;
            this.size = size;
        }

        boolean matches(String query, Locale locale) {
            return query.isEmpty() || title.toLowerCase(locale).contains(query)
                    || artist.toLowerCase(locale).contains(query) || album.toLowerCase(locale).contains(query);
        }
    }

    private final Map<String, Track> files = new HashMap<>();

    MusicLibrary(List<Track> tracks) {
        for (Track track : tracks) {
            files.put(track.path, track);
        }
    }

    int count(Iterable<String> playlist) {
        int n = 0;
        for (String path : playlist) {
            if (files.containsKey(path)) n++;
        }
        return n;
    }

    ArrayList<Track> select(Iterable<String> playlist, String query, int order, Locale locale) {
        String needle = query.trim().toLowerCase(locale);
        ArrayList<Track> result = new ArrayList<>();
        if (playlist != null) {
            for (String path : playlist) {
                Track track = files.get(path);
                if (track != null && track.matches(needle, locale)) result.add(track);
            }
            return result;
        }

        for (Track track : files.values()) {
            if (track.matches(needle, locale)) result.add(track);
        }
        Collator collator = Collator.getInstance(locale);
        collator.setStrength(Collator.PRIMARY);
        Comparator<Track> byTitle = Comparator.comparing(t -> t.title, collator);
        Comparator<Track> byArtist = Comparator.comparing(t -> t.artist, collator);
        Comparator<Track> sort = order == ARTIST ? byArtist.thenComparing(byTitle) : byTitle.thenComparing(byArtist);
        if (order == NEWEST) {
            sort = Comparator.comparingLong((Track t) -> t.added).reversed().thenComparing(sort);
        }
        result.sort(sort.thenComparing(t -> t.path));
        return result;
    }
}
