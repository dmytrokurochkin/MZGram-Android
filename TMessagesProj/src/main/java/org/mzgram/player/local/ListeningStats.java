package org.mzgram.player.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mzgram.player.PlayerColors;
import org.telegram.messenger.R;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Private on-device listening statistics and Material 3 Recap engine.
 * Stores timestamped play events locally in filesDir so users can generate
 * Day / Week / Month / Season (3 months) / Year recaps anytime without any server.
 */
public final class ListeningStats {
    private static final String PREFS = "mzgram_listening_stats";
    private static final String KEY_PLAYS = "total_plays";
    private static final String KEY_SECONDS = "total_seconds";
    private static final String KEY_ARTISTS = "artists_json";
    private static final String KEY_TRACKS = "tracks_json";
    private static final String KEY_LAST_ARTIST = "last_artist";
    private static final String KEY_RECENT_YT_IDS = "recent_yt_ids";
    private static final String EVENTS_FILE = "mzgram_listening_events.jsonl";
    private static final int MAX_EVENTS = 6000;

    public enum Period {
        DAY(1),
        WEEK(7),
        MONTH(30),
        SEASON(90),
        YEAR(365);

        public final int days;

        Period(int days) {
            this.days = days;
        }
    }

    public static final class Entry {
        public final String label;
        public final int count;

        Entry(String label, int count) {
            this.label = label;
            this.count = count;
        }
    }

    public static final class PlayEvent {
        public final long timestampMs;
        public final String dayKey; // YYYY-MM-DD
        public final String title;
        public final String artist;
        public final String album;
        public final String genre;
        public final int seconds;
        public final String coverRef;
        public final String youtubeId;

        public PlayEvent(long timestampMs, String dayKey, String title, String artist,
                         String album, String genre, int seconds, String coverRef, String youtubeId) {
            this.timestampMs = timestampMs;
            this.dayKey = dayKey == null ? "" : dayKey;
            this.title = title == null ? "" : title;
            this.artist = artist == null ? "" : artist;
            this.album = album == null ? "" : album;
            this.genre = genre == null ? "" : genre;
            this.seconds = Math.max(0, seconds);
            this.coverRef = coverRef == null ? "" : coverRef;
            this.youtubeId = youtubeId == null ? "" : youtubeId;
        }
    }

    public static final class RankedItem {
        public final String title;
        public final String subtitle;
        public final long seconds;
        public final int plays;
        public final int activeDays;
        public final String coverRef;

        public RankedItem(String title, String subtitle, long seconds, int plays, int activeDays, String coverRef) {
            this.title = title;
            this.subtitle = subtitle;
            this.seconds = seconds;
            this.plays = plays;
            this.activeDays = activeDays;
            this.coverRef = coverRef == null ? "" : coverRef;
        }
    }

    public static final class GenreStat {
        public final String genre;
        public final int percent;
        public final long seconds;

        public GenreStat(String genre, int percent, long seconds) {
            this.genre = genre;
            this.percent = percent;
            this.seconds = seconds;
        }
    }

    public static final class RecapReport {
        public final Period period;
        public final long startMs;
        public final long endMs;
        public final long totalSeconds;
        public final int totalPlays;
        public final int uniqueDays;
        public final int uniqueArtists;
        public final int uniqueTracks;
        public final List<RankedItem> topTracks;
        public final List<RankedItem> topArtists;
        public final List<RankedItem> topAlbums;
        public final List<GenreStat> topGenres;
        public final Set<String> topArtistDays;

        public RecapReport(Period period, long startMs, long endMs, long totalSeconds, int totalPlays,
                           int uniqueDays, int uniqueArtists, int uniqueTracks,
                           List<RankedItem> topTracks, List<RankedItem> topArtists,
                           List<RankedItem> topAlbums, List<GenreStat> topGenres,
                           Set<String> topArtistDays) {
            this.period = period;
            this.startMs = startMs;
            this.endMs = endMs;
            this.totalSeconds = totalSeconds;
            this.totalPlays = totalPlays;
            this.uniqueDays = uniqueDays;
            this.uniqueArtists = uniqueArtists;
            this.uniqueTracks = uniqueTracks;
            this.topTracks = topTracks;
            this.topArtists = topArtists;
            this.topAlbums = topAlbums;
            this.topGenres = topGenres;
            this.topArtistDays = topArtistDays;
        }

        public boolean isEmpty() {
            return totalPlays <= 0 && topTracks.isEmpty() && topArtists.isEmpty();
        }
    }

    private final SharedPreferences prefs;
    private final File eventsFile;

    public ListeningStats(Context context) {
        Context app = context.getApplicationContext();
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        eventsFile = new File(app.getFilesDir(), EVENTS_FILE);
    }

    public void recordPlay(String title, String artist, int seconds) {
        recordPlay(title, artist, "", "", seconds, "", null);
    }

    public void recordPlay(String title, String artist, int seconds, String youtubeVideoId) {
        recordPlay(title, artist, "", "", seconds, "", youtubeVideoId);
    }

    public void recordPlay(String title, String artist, String album, String genre,
                           int seconds, String coverRef, String youtubeVideoId) {
        String cleanTitle = title == null ? "" : title.trim();
        String cleanArtist = cleanArtistName(artist);
        String cleanAlbum = album == null ? "" : album.trim();
        String cleanGenre = genre == null ? "" : genre.trim();
        String cleanCover = coverRef == null ? "" : coverRef.trim();
        String cleanYt = youtubeVideoId == null ? "" : youtubeVideoId.trim();
        if (cleanTitle.isEmpty()) return;

        int safeSec = Math.max(0, seconds);
        int plays = prefs.getInt(KEY_PLAYS, 0) + 1;
        long totalSec = prefs.getLong(KEY_SECONDS, 0L) + safeSec;

        SharedPreferences.Editor editor = prefs.edit()
                .putInt(KEY_PLAYS, plays)
                .putLong(KEY_SECONDS, totalSec);

        if (!cleanArtist.isEmpty()) {
            editor.putString(KEY_LAST_ARTIST, cleanArtist);
            editor.putString(KEY_ARTISTS, incrementMapNormalized(prefs.getString(KEY_ARTISTS, "{}"), cleanArtist));
        }
        String trackKey = cleanArtist.isEmpty() ? cleanTitle : (cleanTitle + " — " + cleanArtist);
        editor.putString(KEY_TRACKS, incrementMapNormalized(prefs.getString(KEY_TRACKS, "{}"), trackKey));
        if (cleanYt.length() == 11) {
            editor.putString(KEY_RECENT_YT_IDS, pushRecentId(prefs.getString(KEY_RECENT_YT_IDS, "[]"), cleanYt));
        }
        editor.apply();

        long now = System.currentTimeMillis();
        String dayKey = formatDayKey(now);
        final PlayEvent event = new PlayEvent(now, dayKey, cleanTitle, cleanArtist, cleanAlbum, cleanGenre, safeSec, cleanCover, cleanYt);
        org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> appendEvent(event));
    }

    private synchronized void appendEvent(PlayEvent ev) {
        try {
            JSONObject obj = new JSONObject()
                    .put("ts", ev.timestampMs)
                    .put("d", ev.dayKey)
                    .put("t", ev.title)
                    .put("a", ev.artist)
                    .put("al", ev.album)
                    .put("g", ev.genre)
                    .put("s", ev.seconds)
                    .put("c", ev.coverRef)
                    .put("yt", ev.youtubeId);
            try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(eventsFile, true), StandardCharsets.UTF_8)) {
                w.write(obj.toString());
                w.write('\n');
            }
            if (eventsFile.length() > 1024 * 1024) {
                trimEventsFile();
            }
        } catch (Throwable ignored) {
        }
    }

    private void trimEventsFile() {
        List<PlayEvent> all = readEvents();
        if (all.size() <= MAX_EVENTS) return;
        List<PlayEvent> tail = all.subList(all.size() - MAX_EVENTS, all.size());
        File tmp = new File(eventsFile.getParentFile(), "." + EVENTS_FILE + ".tmp");
        try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
            for (PlayEvent ev : tail) {
                JSONObject obj = new JSONObject()
                        .put("ts", ev.timestampMs)
                        .put("d", ev.dayKey)
                        .put("t", ev.title)
                        .put("a", ev.artist)
                        .put("al", ev.album)
                        .put("g", ev.genre)
                        .put("s", ev.seconds)
                        .put("c", ev.coverRef)
                        .put("yt", ev.youtubeId);
                w.write(obj.toString());
                w.write('\n');
            }
            if (!tmp.renameTo(eventsFile)) tmp.delete();
        } catch (Throwable ignored) {
            tmp.delete();
        }
    }

    public List<PlayEvent> readEvents() {
        ArrayList<PlayEvent> out = new ArrayList<>();
        if (!eventsFile.isFile()) return out;
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(eventsFile), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                try {
                    JSONObject o = new JSONObject(line);
                    out.add(new PlayEvent(
                            o.optLong("ts", 0L),
                            o.optString("d", ""),
                            o.optString("t", ""),
                            o.optString("a", ""),
                            o.optString("al", ""),
                            o.optString("g", ""),
                            o.optInt("s", 0),
                            o.optString("c", ""),
                            o.optString("yt", "")
                    ));
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    public RecapReport buildRecap(Period period) {
        long now = System.currentTimeMillis();
        List<PlayEvent> events = readEvents();
        RecapReport report = aggregateRecap(events, period, now);
        // Graceful fallback for users upgrading with legacy all-time totals before event logging existed
        if (report.isEmpty() && period == Period.YEAR && totalPlays() > 0) {
            return legacyFallbackReport(now);
        }
        return report;
    }

    /** Pure aggregation function (unit-testable without Android context). */
    public static RecapReport aggregateRecap(List<PlayEvent> allEvents, Period period, long nowMs) {
        long startMs = periodStartMs(period, nowMs);
        long totalSec = 0L;
        int totalPlays = 0;
        HashSet<String> allDays = new HashSet<>();

        Map<String, Bucket> trackBuckets = new LinkedHashMap<>();
        Map<String, Bucket> artistBuckets = new LinkedHashMap<>();
        Map<String, Bucket> albumBuckets = new LinkedHashMap<>();
        Map<String, Long> genreSeconds = new LinkedHashMap<>();
        Map<String, String> genreLabels = new HashMap<>();

        if (allEvents != null) {
            for (PlayEvent ev : allEvents) {
                if (ev.timestampMs < startMs || ev.timestampMs > nowMs + 60_000L) continue;
                if (ev.title.isEmpty()) continue;
                totalPlays++;
                int sec = ev.seconds > 0 ? ev.seconds : 180;
                totalSec += sec;
                String day = ev.dayKey.isEmpty() ? formatDayKey(ev.timestampMs) : ev.dayKey;
                allDays.add(day);

                String normArtist = normalizeKey(ev.artist);
                String normTitle = normalizeKey(ev.title);
                String trackKey = normTitle + "|" + normArtist;
                Bucket tb = trackBuckets.computeIfAbsent(trackKey, k -> new Bucket(ev.title, ev.artist));
                tb.add(ev.title, ev.artist, sec, day, ev.coverRef);

                if (!normArtist.isEmpty()) {
                    Bucket ab = artistBuckets.computeIfAbsent(normArtist, k -> new Bucket(ev.artist, ""));
                    ab.add(ev.artist, "", sec, day, ev.coverRef);
                }

                String normAlbum = normalizeKey(ev.album);
                if (!normAlbum.isEmpty()) {
                    String albKey = normAlbum + "|" + normArtist;
                    Bucket alb = albumBuckets.computeIfAbsent(albKey, k -> new Bucket(ev.album, ev.artist));
                    alb.add(ev.album, ev.artist, sec, day, ev.coverRef);
                }

                String normGenre = normalizeKey(ev.genre);
                if (!normGenre.isEmpty()) {
                    genreSeconds.put(normGenre, genreSeconds.getOrDefault(normGenre, 0L) + sec);
                    genreLabels.putIfAbsent(normGenre, ev.genre.trim());
                }
            }
        }

        List<RankedItem> topTracks = toRankedList(trackBuckets, 5);
        List<RankedItem> topArtists = toRankedList(artistBuckets, 5);
        List<RankedItem> topAlbums = toRankedList(albumBuckets, 5);

        Set<String> topArtistDays = new HashSet<>();
        if (!topArtists.isEmpty()) {
            Bucket topAb = artistBuckets.get(normalizeKey(topArtists.get(0).title));
            if (topAb != null) topArtistDays.addAll(topAb.days);
        }

        List<GenreStat> topGenres = buildGenreStats(genreSeconds, genreLabels, 5);

        return new RecapReport(
                period,
                startMs,
                nowMs,
                totalSec,
                totalPlays,
                allDays.size(),
                artistBuckets.size(),
                trackBuckets.size(),
                topTracks,
                topArtists,
                topAlbums,
                topGenres,
                topArtistDays
        );
    }

    private RecapReport legacyFallbackReport(long nowMs) {
        List<RankedItem> artists = new ArrayList<>();
        for (Entry e : topArtists(5)) {
            artists.add(new RankedItem(e.label, "", e.count * 180L, e.count, 1, ""));
        }
        List<RankedItem> tracks = new ArrayList<>();
        for (Entry e : topTracks(5)) {
            String t = e.label;
            String a = "";
            int sep = t.indexOf(" — ");
            if (sep > 0) {
                a = t.substring(sep + 3).trim();
                t = t.substring(0, sep).trim();
            }
            tracks.add(new RankedItem(t, a, e.count * 180L, e.count, 1, ""));
        }
        return new RecapReport(
                Period.YEAR,
                periodStartMs(Period.YEAR, nowMs),
                nowMs,
                totalSeconds(),
                totalPlays(),
                1,
                artists.size(),
                tracks.size(),
                tracks,
                artists,
                new ArrayList<>(),
                new ArrayList<>(),
                new HashSet<>()
        );
    }

    private static List<RankedItem> toRankedList(Map<String, Bucket> map, int limit) {
        ArrayList<Bucket> list = new ArrayList<>(map.values());
        list.sort(Comparator.comparingLong((Bucket b) -> b.seconds).reversed()
                .thenComparingInt((Bucket b) -> b.plays).reversed()
                .thenComparing(b -> b.displayTitle));
        ArrayList<RankedItem> out = new ArrayList<>(Math.min(limit, list.size()));
        for (int i = 0; i < Math.min(limit, list.size()); i++) {
            Bucket b = list.get(i);
            out.add(new RankedItem(b.displayTitle, b.displaySubtitle, b.seconds, b.plays, b.days.size(), b.coverRef));
        }
        return out;
    }

    private static List<GenreStat> buildGenreStats(Map<String, Long> secs, Map<String, String> labels, int limit) {
        if (secs.isEmpty()) return new ArrayList<>();
        long total = 0L;
        for (long v : secs.values()) total += v;
        if (total <= 0) return new ArrayList<>();
        ArrayList<Map.Entry<String, Long>> entries = new ArrayList<>(secs.entrySet());
        entries.sort(Comparator.comparingLong((Map.Entry<String, Long> e) -> e.getValue()).reversed());
        ArrayList<GenreStat> out = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, entries.size()); i++) {
            Map.Entry<String, Long> e = entries.get(i);
            int pct = Math.max(1, (int) Math.round(100.0 * e.getValue() / total));
            out.add(new GenreStat(labels.getOrDefault(e.getKey(), e.getKey()), pct, e.getValue()));
        }
        return out;
    }

    private static final class Bucket {
        String displayTitle;
        String displaySubtitle;
        long seconds;
        int plays;
        String coverRef = "";
        final HashSet<String> days = new HashSet<>();

        Bucket(String title, String subtitle) {
            this.displayTitle = title == null ? "" : title.trim();
            this.displaySubtitle = subtitle == null ? "" : subtitle.trim();
        }

        void add(String candidateTitle, String candidateSub, int sec, String day, String cover) {
            displayTitle = preferBetterCasing(displayTitle, candidateTitle);
            displaySubtitle = preferBetterCasing(displaySubtitle, candidateSub);
            seconds += sec;
            plays++;
            if (day != null && !day.isEmpty()) days.add(day);
            if ((coverRef.isEmpty() || !coverRef.startsWith("http")) && cover != null && !cover.isEmpty()) {
                coverRef = cover;
            }
        }
    }

    /** Prefers mixed-case "Pantera" over ALL-CAPS "PANTERA" or all-lowercase "pantera". */
    static String preferBetterCasing(String current, String candidate) {
        if (candidate == null || candidate.trim().isEmpty()) return current == null ? "" : current;
        String cand = candidate.trim();
        if (current == null || current.isEmpty()) return cand;
        boolean curMixed = hasMixedCase(current);
        boolean candMixed = hasMixedCase(cand);
        if (!curMixed && candMixed) return cand;
        return current;
    }

    private static boolean hasMixedCase(String s) {
        boolean upper = false, lower = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isUpperCase(c)) upper = true;
            else if (Character.isLowerCase(c)) lower = true;
            if (upper && lower) return true;
        }
        return false;
    }

    static String normalizeKey(String raw) {
        if (raw == null) return "";
        return raw.replace(" - Topic", "").trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static String cleanArtistName(String raw) {
        if (raw == null) return "";
        String t = raw.replace(" - Topic", "").trim();
        if (t.equalsIgnoreCase("Unknown Artist") || t.equalsIgnoreCase("<unknown>")) return "";
        return t;
    }

    public static long periodStartMs(Period period, long nowMs) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(nowMs);
        if (period == Period.DAY) {
            cal.set(Calendar.HOUR_OF_DAY, 0);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            return cal.getTimeInMillis();
        }
        cal.add(Calendar.DAY_OF_YEAR, -(period.days - 1));
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    public static String formatDayKey(long ms) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(ms));
    }

    public int totalPlays() {
        return prefs.getInt(KEY_PLAYS, 0);
    }

    public long totalSeconds() {
        return prefs.getLong(KEY_SECONDS, 0L);
    }

    public String seedArtist() {
        String last = prefs.getString(KEY_LAST_ARTIST, "");
        if (!last.isEmpty()) return last;
        List<Entry> top = topArtists(1);
        return top.isEmpty() ? "" : top.get(0).label;
    }

    public List<String> recentYouTubeIds(int limit) {
        ArrayList<String> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(KEY_RECENT_YT_IDS, "[]"));
            for (int i = 0; i < arr.length() && out.size() < limit; i++) {
                String id = arr.optString(i, "").trim();
                if (id.length() == 11 && !out.contains(id)) out.add(id);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    public List<String> topArtistNames(int limit) {
        ArrayList<String> names = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        String last = cleanArtistName(prefs.getString(KEY_LAST_ARTIST, ""));
        if (!last.isEmpty()) {
            names.add(last);
            seen.add(normalizeKey(last));
        }
        for (Entry e : topArtists(limit + 4)) {
            String norm = normalizeKey(e.label);
            if (!norm.isEmpty() && seen.add(norm)) {
                names.add(e.label);
                if (names.size() >= limit) break;
            }
        }
        return names;
    }

    private static String pushRecentId(String raw, String videoId) {
        try {
            JSONArray prev = new JSONArray(raw == null || raw.isEmpty() ? "[]" : raw);
            JSONArray next = new JSONArray();
            next.put(videoId);
            for (int i = 0; i < prev.length() && next.length() < 8; i++) {
                String id = prev.optString(i, "").trim();
                if (id.length() == 11 && !id.equals(videoId)) {
                    next.put(id);
                }
            }
            return next.toString();
        } catch (Throwable e) {
            return "[\"" + videoId + "\"]";
        }
    }

    public List<Entry> topArtists(int limit) {
        return topFromJsonNormalized(prefs.getString(KEY_ARTISTS, "{}"), limit);
    }

    public List<Entry> topTracks(int limit) {
        return topFromJsonNormalized(prefs.getString(KEY_TRACKS, "{}"), limit);
    }

    public void reset() {
        prefs.edit().clear().apply();
        if (eventsFile.exists()) eventsFile.delete();
    }

    private static String incrementMapNormalized(String raw, String key) {
        try {
            JSONObject obj = new JSONObject(raw == null || raw.isEmpty() ? "{}" : raw);
            String norm = normalizeKey(key);
            String existingKey = null;
            int existingCount = 0;
            Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (normalizeKey(k).equals(norm)) {
                    existingKey = k;
                    existingCount = obj.optInt(k, 0);
                    break;
                }
            }
            if (existingKey != null) {
                String better = preferBetterCasing(existingKey, key);
                if (!better.equals(existingKey)) {
                    obj.remove(existingKey);
                }
                obj.put(better, existingCount + 1);
            } else {
                obj.put(key, 1);
            }
            return obj.toString();
        } catch (Throwable e) {
            return raw == null ? "{}" : raw;
        }
    }

    private static List<Entry> topFromJsonNormalized(String raw, int limit) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, String> labels = new HashMap<>();
        try {
            JSONObject obj = new JSONObject(raw == null || raw.isEmpty() ? "{}" : raw);
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                int c = obj.optInt(k, 0);
                if (c <= 0) continue;
                String norm = normalizeKey(k);
                if (norm.isEmpty()) continue;
                counts.put(norm, counts.getOrDefault(norm, 0) + c);
                labels.put(norm, preferBetterCasing(labels.get(norm), k));
            }
        } catch (Throwable ignored) {
        }
        ArrayList<Entry> list = new ArrayList<>(counts.size());
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            list.add(new Entry(labels.getOrDefault(e.getKey(), e.getKey()), e.getValue()));
        }
        list.sort(Comparator.comparingInt((Entry e) -> e.count).reversed().thenComparing(e -> e.label));
        return list.size() > limit ? new ArrayList<>(list.subList(0, limit)) : list;
    }

    public File renderShareCard(Context context, PlayerColors colors,
                                String titleText, String timeLabel, String playsLabel,
                                String topArtistsLabel, String topTracksLabel) throws IOException {
        final int w = 1080;
        final int h = 1350;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);

        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int topColor = ColorUtils.blendARGB(colors.surface, colors.primaryContainer, 0.35f);
        bgPaint.setShader(new LinearGradient(0, 0, w, h, topColor, colors.surface, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, bgPaint);

        Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        badgePaint.setColor(colors.primaryContainer);
        canvas.drawRoundRect(new RectF(72, 80, 176, 184), 32, 32, badgePaint);
        Drawable logo = ContextCompat.getDrawable(context, R.drawable.mzgram_notification);
        if (logo != null) {
            Drawable m = logo.mutate();
            m.setColorFilter(colors.onPrimaryContainer, PorterDuff.Mode.SRC_IN);
            m.setBounds(96, 104, 152, 160);
            m.draw(canvas);
        }

        Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        titlePaint.setColor(colors.onSurface);
        titlePaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        titlePaint.setTextSize(54);
        canvas.drawText(titleText, 206, 134, titlePaint);

        Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        subPaint.setColor(colors.onSurfaceVariant);
        subPaint.setTextSize(32);
        canvas.drawText("MZGram Music", 206, 178, subPaint);

        drawStatTile(canvas, new RectF(72, 230, 520, 410), colors, formatTotalTime(totalSeconds()), timeLabel);
        drawStatTile(canvas, new RectF(560, 230, 1008, 410), colors, String.valueOf(totalPlays()), playsLabel);
        drawListCard(canvas, new RectF(72, 456, 1008, 860), colors, topArtistsLabel, topArtists(4));
        drawListCard(canvas, new RectF(72, 900, 1008, 1278), colors, topTracksLabel, topTracks(4));

        File out = new File(context.getCacheDir(), "mzgram_listening_stats.png");
        try (FileOutputStream fos = new FileOutputStream(out)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        } finally {
            bmp.recycle();
        }
        return out;
    }

    private static void drawStatTile(Canvas canvas, RectF rect, PlayerColors colors, String value, String label) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colors.secondaryContainer);
        canvas.drawRoundRect(rect, 36, 36, p);

        Paint valPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        valPaint.setColor(colors.onSecondaryContainer);
        valPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        valPaint.setTextSize(56);
        canvas.drawText(value, rect.left + 36, rect.top + 96, valPaint);

        Paint lblPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        lblPaint.setColor(ColorUtils.setAlphaComponent(colors.onSecondaryContainer, 200));
        lblPaint.setTextSize(28);
        canvas.drawText(label, rect.left + 36, rect.top + 144, lblPaint);
    }

    private static void drawListCard(Canvas canvas, RectF rect, PlayerColors colors, String heading, List<Entry> entries) {
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(colors.surfaceContainer);
        canvas.drawRoundRect(rect, 36, 36, bg);

        Paint head = new Paint(Paint.ANTI_ALIAS_FLAG);
        head.setColor(colors.primary);
        head.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        head.setTextSize(34);
        canvas.drawText(heading, rect.left + 40, rect.top + 66, head);

        Paint row = new Paint(Paint.ANTI_ALIAS_FLAG);
        row.setColor(colors.onSurface);
        row.setTextSize(32);

        Paint count = new Paint(Paint.ANTI_ALIAS_FLAG);
        count.setColor(colors.onSurfaceVariant);
        count.setTextSize(30);
        count.setTextAlign(Paint.Align.RIGHT);

        float y = rect.top + 132;
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            String label = (i + 1) + ". " + ellipsize(e.label, 34);
            canvas.drawText(label, rect.left + 40, y, row);
            canvas.drawText(String.valueOf(e.count), rect.right - 40, y, count);
            y += 66;
        }
    }

    private static String ellipsize(String text, int maxChars) {
        if (text == null) return "";
        return text.length() <= maxChars ? text : text.substring(0, maxChars - 1) + "…";
    }

    public static String formatTotalTime(long totalSeconds) {
        long mins = totalSeconds / 60;
        long hours = mins / 60;
        long rem = mins % 60;
        if (hours > 0) return String.format(Locale.ROOT, "%d h %02d m", hours, rem);
        if (mins > 0) return String.format(Locale.ROOT, "%d min", mins);
        return totalSeconds + " s";
    }
}
