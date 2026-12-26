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

import org.json.JSONObject;
import org.mzgram.player.PlayerColors;
import org.telegram.messenger.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Private on-device listening statistics for the user, with optional shareable Material 3 card export.
 * Nothing is sent to any server unless the user explicitly shares the generated image.
 */
public final class ListeningStats {
    private static final String PREFS = "mzgram_listening_stats";
    private static final String KEY_PLAYS = "total_plays";
    private static final String KEY_SECONDS = "total_seconds";
    private static final String KEY_ARTISTS = "artists_json";
    private static final String KEY_TRACKS = "tracks_json";
    private static final String KEY_LAST_ARTIST = "last_artist";
    private static final String KEY_RECENT_YT_IDS = "recent_yt_ids";

    public static final class Entry {
        public final String label;
        public final int count;

        Entry(String label, int count) {
            this.label = label;
            this.count = count;
        }
    }

    private final SharedPreferences prefs;

    public ListeningStats(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public void recordPlay(String title, String artist, int seconds) {
        recordPlay(title, artist, seconds, null);
    }

    public void recordPlay(String title, String artist, int seconds, String youtubeVideoId) {
        String cleanTitle = title == null ? "" : title.trim();
        String cleanArtist = artist == null ? "" : artist.trim();
        if (cleanTitle.isEmpty()) return;

        int plays = prefs.getInt(KEY_PLAYS, 0) + 1;
        long totalSec = prefs.getLong(KEY_SECONDS, 0L) + Math.max(0, seconds);

        SharedPreferences.Editor editor = prefs.edit()
                .putInt(KEY_PLAYS, plays)
                .putLong(KEY_SECONDS, totalSec);

        if (!cleanArtist.isEmpty()) {
            editor.putString(KEY_LAST_ARTIST, cleanArtist);
            editor.putString(KEY_ARTISTS, incrementMap(prefs.getString(KEY_ARTISTS, "{}"), cleanArtist));
        }
        String trackKey = cleanArtist.isEmpty() ? cleanTitle : (cleanTitle + " — " + cleanArtist);
        editor.putString(KEY_TRACKS, incrementMap(prefs.getString(KEY_TRACKS, "{}"), trackKey));
        if (youtubeVideoId != null && youtubeVideoId.trim().length() == 11) {
            editor.putString(KEY_RECENT_YT_IDS, pushRecentId(prefs.getString(KEY_RECENT_YT_IDS, "[]"), youtubeVideoId.trim()));
        }
        editor.apply();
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
            org.json.JSONArray arr = new org.json.JSONArray(prefs.getString(KEY_RECENT_YT_IDS, "[]"));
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
        String last = prefs.getString(KEY_LAST_ARTIST, "").trim();
        if (!last.isEmpty()) names.add(last);
        for (Entry e : topArtists(limit + 2)) {
            if (!e.label.isEmpty() && !names.contains(e.label)) {
                names.add(e.label);
                if (names.size() >= limit) break;
            }
        }
        return names;
    }

    private static String pushRecentId(String raw, String videoId) {
        try {
            org.json.JSONArray prev = new org.json.JSONArray(raw == null || raw.isEmpty() ? "[]" : raw);
            org.json.JSONArray next = new org.json.JSONArray();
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
        return topFromJson(prefs.getString(KEY_ARTISTS, "{}"), limit);
    }

    public List<Entry> topTracks(int limit) {
        return topFromJson(prefs.getString(KEY_TRACKS, "{}"), limit);
    }

    public void reset() {
        prefs.edit().clear().apply();
    }

    private static String incrementMap(String raw, String key) {
        try {
            JSONObject obj = new JSONObject(raw == null || raw.isEmpty() ? "{}" : raw);
            obj.put(key, obj.optInt(key, 0) + 1);
            return obj.toString();
        } catch (Throwable e) {
            return raw == null ? "{}" : raw;
        }
    }

    private static List<Entry> topFromJson(String raw, int limit) {
        ArrayList<Entry> list = new ArrayList<>();
        try {
            JSONObject obj = new JSONObject(raw == null || raw.isEmpty() ? "{}" : raw);
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                int c = obj.optInt(k, 0);
                if (c > 0) list.add(new Entry(k, c));
            }
        } catch (Throwable ignored) {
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

        // Background gradient in Material 3 tonal colors
        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int topColor = ColorUtils.blendARGB(colors.surface, colors.primaryContainer, 0.35f);
        bgPaint.setShader(new LinearGradient(0, 0, w, h, topColor, colors.surface, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, bgPaint);

        // Header badge with MZGram mosasaur
        Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        cardPaint.setColor(colors.surfaceLow);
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

        // Two KPI cards
        drawStatTile(canvas, new RectF(72, 230, 520, 410), colors, formatTotalTime(totalSeconds()), timeLabel);
        drawStatTile(canvas, new RectF(560, 230, 1008, 410), colors, String.valueOf(totalPlays()), playsLabel);

        // Top Artists card
        drawListCard(canvas, new RectF(72, 456, 1008, 860), colors, topArtistsLabel, topArtists(4));

        // Top Tracks card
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
        return String.format(Locale.ROOT, "%d s", Math.max(0, totalSeconds));
    }
}
