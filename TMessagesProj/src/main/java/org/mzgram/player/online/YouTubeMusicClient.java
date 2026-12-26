package org.mzgram.player.online;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Self-contained YouTube Music search and audio stream client for MZGram.
 * Uses direct HTTPS requests with multi-client fallback and local cache storage.
 */
public final class YouTubeMusicClient {
    private static final String SEARCH_URL = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false";
    private static final String VISITOR_URL = "https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false";
    private static final String PLAYER_URL = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false";
    private static final String SONGS_PARAMS = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D";
    private static final String WEB_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final String VISIONOS_UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15";
    private static final int RANGE_CHUNK_BYTES = 512 * 1024;
    private static volatile String cachedVisitorData = "";

    private static final long MAX_CACHE_BYTES = 150L * 1024L * 1024L;
    private static final Pattern DURATION_PATTERN = Pattern.compile("^\\d{1,2}:\\d{2}(:\\d{2})?$");
    private static final Pattern SIZE_PARAM = Pattern.compile("=w\\d+-h\\d+");

    private YouTubeMusicClient() {}

    public static final class ResolvedStream {
        public final String url;
        public final String mime;
        public final String userAgent;
        public final int bitrate;
        public final long contentLength;

        public ResolvedStream(String url, String mime, String userAgent, int bitrate) {
            this(url, mime, userAgent, bitrate, 0L);
        }

        public ResolvedStream(String url, String mime, String userAgent, int bitrate, long contentLength) {
            this.url = url;
            this.mime = mime;
            this.userAgent = userAgent;
            this.bitrate = bitrate;
            this.contentLength = Math.max(0L, contentLength);
        }

        public String extension() {
            return mime != null && mime.contains("webm") ? ".webm" : ".m4a";
        }
    }

    public static ArrayList<OnlineTrack> search(String query, Locale locale, int limit) throws IOException, JSONException {
        if (query == null || query.trim().isEmpty()) {
            return new ArrayList<>();
        }
        String lang = locale == null || locale.getLanguage().isEmpty() ? "en" : locale.getLanguage();
        ArrayList<OnlineTrack> tracks = runSearch(query.trim(), lang, SONGS_PARAMS, limit);
        if (tracks.isEmpty()) {
            tracks = runSearch(query.trim(), lang, null, limit);
        }
        return tracks;
    }

    private static ArrayList<OnlineTrack> runSearch(String query, String lang, String params, int limit)
            throws IOException, JSONException {
        JSONObject client = new JSONObject()
                .put("clientName", "WEB_REMIX")
                .put("clientVersion", "1.20251201.01.00")
                .put("hl", lang)
                .put("gl", "US");
        JSONObject payload = new JSONObject()
                .put("context", new JSONObject().put("client", client))
                .put("query", query);
        if (params != null) {
            payload.put("params", params);
        }
        String body = postJson(SEARCH_URL, payload.toString(), WEB_UA, "https://music.youtube.com");
        return parseSearchResponse(body, limit);
    }

    static ArrayList<OnlineTrack> parseSearchResponse(String jsonBody, int limit) throws JSONException {
        JSONObject root = new JSONObject(jsonBody);
        LinkedHashMap<String, OnlineTrack> found = new LinkedHashMap<>();
        collectRenderers(root, found, limit);
        return new ArrayList<>(found.values());
    }

    private static void collectRenderers(Object node, LinkedHashMap<String, OnlineTrack> out, int limit) {
        if (out.size() >= limit || node == null) return;
        if (node instanceof JSONObject obj) {
            JSONObject item = obj.optJSONObject("musicResponsiveListItemRenderer");
            if (item != null) {
                OnlineTrack track = parseItem(item);
                if (track != null && !out.containsKey(track.id)) {
                    out.put(track.id, track);
                    if (out.size() >= limit) return;
                }
            }
            JSONArray names = obj.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    collectRenderers(obj.opt(names.optString(i)), out, limit);
                    if (out.size() >= limit) return;
                }
            }
        } else if (node instanceof JSONArray arr) {
            for (int i = 0; i < arr.length(); i++) {
                collectRenderers(arr.opt(i), out, limit);
                if (out.size() >= limit) return;
            }
        }
    }

    private static OnlineTrack parseItem(JSONObject item) {
        String videoId = extractVideoId(item);
        if (videoId == null || videoId.length() != 11) return null;

        JSONArray flexColumns = item.optJSONArray("flexColumns");
        if (flexColumns == null || flexColumns.length() == 0) return null;

        String title = readColumnText(flexColumns.optJSONObject(0));
        if (title.isEmpty()) return null;

        String artist = "";
        String album = "";
        int seconds = 0;

        if (flexColumns.length() > 1) {
            List<String> parts = readColumnParts(flexColumns.optJSONObject(1));
            List<String> labels = new ArrayList<>();
            for (String p : parts) {
                if (p.isEmpty() || p.equals("•") || p.equals("·") || p.equals("&") || p.equals(",")) continue;
                if (DURATION_PATTERN.matcher(p).matches()) {
                    seconds = parseDuration(p);
                } else if (!looksLikeCount(p) && !isMediaTypeLabel(p)) {
                    labels.add(p);
                }
            }
            if (!labels.isEmpty()) artist = labels.get(0);
            if (labels.size() > 1) album = labels.get(1);
        }

        if (seconds == 0) {
            JSONArray fixedColumns = item.optJSONArray("fixedColumns");
            if (fixedColumns != null) {
                for (int i = 0; i < fixedColumns.length(); i++) {
                    String text = readColumnText(fixedColumns.optJSONObject(i));
                    if (DURATION_PATTERN.matcher(text).matches()) {
                        seconds = parseDuration(text);
                        break;
                    }
                }
            }
        }

        String coverUrl = extractThumbnail(item);
        return new OnlineTrack(OnlineTrack.SOURCE_YOUTUBE, videoId, title, artist, album, seconds, coverUrl, null);
    }

    private static String extractVideoId(JSONObject item) {
        JSONObject playlistData = item.optJSONObject("playlistItemData");
        if (playlistData != null) {
            String vid = playlistData.optString("videoId", "");
            if (vid.length() == 11) return vid;
        }
        return findFirstVideoId(item);
    }

    private static String findFirstVideoId(Object node) {
        if (node instanceof JSONObject obj) {
            String vid = obj.optString("videoId", "");
            if (vid.length() == 11) return vid;
            JSONArray names = obj.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    String found = findFirstVideoId(obj.opt(names.optString(i)));
                    if (found != null) return found;
                }
            }
        } else if (node instanceof JSONArray arr) {
            for (int i = 0; i < arr.length(); i++) {
                String found = findFirstVideoId(arr.opt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static String readColumnText(JSONObject column) {
        if (column == null) return "";
        JSONObject renderer = column.optJSONObject("musicResponsiveListItemFlexColumnRenderer");
        if (renderer == null) renderer = column.optJSONObject("musicResponsiveListItemFixedColumnRenderer");
        if (renderer == null) return "";
        JSONObject textObj = renderer.optJSONObject("text");
        if (textObj == null) return "";
        JSONArray runs = textObj.optJSONArray("runs");
        if (runs == null) return textObj.optString("simpleText", "").trim();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < runs.length(); i++) {
            JSONObject run = runs.optJSONObject(i);
            if (run != null) sb.append(run.optString("text", ""));
        }
        return sb.toString().trim();
    }

    private static List<String> readColumnParts(JSONObject column) {
        ArrayList<String> parts = new ArrayList<>();
        if (column == null) return parts;
        JSONObject renderer = column.optJSONObject("musicResponsiveListItemFlexColumnRenderer");
        if (renderer == null) return parts;
        JSONObject textObj = renderer.optJSONObject("text");
        if (textObj == null) return parts;
        JSONArray runs = textObj.optJSONArray("runs");
        if (runs == null) return parts;
        for (int i = 0; i < runs.length(); i++) {
            JSONObject run = runs.optJSONObject(i);
            if (run != null) {
                String t = run.optString("text", "").trim();
                if (!t.isEmpty()) parts.add(t);
            }
        }
        return parts;
    }

    private static String extractThumbnail(JSONObject item) {
        JSONObject thumbObj = item.optJSONObject("thumbnail");
        if (thumbObj == null) return "";
        JSONObject renderer = thumbObj.optJSONObject("musicThumbnailRenderer");
        if (renderer == null) return "";
        JSONObject inner = renderer.optJSONObject("thumbnail");
        if (inner == null) return "";
        JSONArray thumbs = inner.optJSONArray("thumbnails");
        if (thumbs == null || thumbs.length() == 0) return "";
        JSONObject best = thumbs.optJSONObject(thumbs.length() - 1);
        if (best == null) return "";
        String url = best.optString("url", "");
        return upgradeThumbnailUrl(url);
    }

    static String upgradeThumbnailUrl(String url) {
        if (url == null || url.isEmpty()) return "";
        if (url.contains("lh3.googleusercontent.com")) {
            Matcher m = SIZE_PARAM.matcher(url);
            if (m.find()) {
                return m.replaceFirst("=w256-h256");
            }
        }
        return url;
    }

    private static boolean looksLikeCount(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.contains("play") || lower.contains("view") || lower.contains("прослух")
                || lower.contains("перегляд") || lower.contains("просм");
    }

    private static boolean isMediaTypeLabel(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.equals("song") || lower.equals("video") || lower.equals("пісня")
                || lower.equals("відео") || lower.equals("песня") || lower.equals("видео");
    }

    static int parseDuration(String text) {
        if (text == null || text.isEmpty()) return 0;
        String[] parts = text.split(":");
        try {
            if (parts.length == 2) {
                return Integer.parseInt(parts[0]) * 60 + Integer.parseInt(parts[1]);
            }
            if (parts.length == 3) {
                return Integer.parseInt(parts[0]) * 3600 + Integer.parseInt(parts[1]) * 60 + Integer.parseInt(parts[2]);
            }
        } catch (NumberFormatException ignored) {
        }
        return 0;
    }

    private static String ensureVisitorData() {
        String existing = cachedVisitorData;
        if (existing != null && !existing.isEmpty()) return existing;
        try {
            JSONObject payload = new JSONObject().put("context", new JSONObject().put("client",
                    new JSONObject().put("clientName", "WEB").put("clientVersion", "2.20251201.01.00")));
            String body = postJson(VISITOR_URL, payload.toString(), WEB_UA, null, null, null, null);
            JSONObject root = new JSONObject(body);
            JSONObject rc = root.optJSONObject("responseContext");
            String vd = rc == null ? "" : rc.optString("visitorData", "");
            if (!vd.isEmpty()) {
                cachedVisitorData = vd;
                return vd;
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    public static ResolvedStream resolveAudioStream(String videoId) throws IOException, JSONException {
        String visitor = ensureVisitorData();
        ClientProfile[] profiles = new ClientProfile[]{
                new ClientProfile("VISIONOS", "0.1", "101", "Apple", "RealityDevice14,1", "visionOS", "1.3.21O771", 0, VISIONOS_UA),
                new ClientProfile("IOS", "20.10.4", "5", "Apple", "iPhone16,2", "iPhone", "18.3.2.22D82", 0,
                        "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)")
        };

        IOException lastError = null;
        for (ClientProfile p : profiles) {
            try {
                JSONObject client = new JSONObject()
                        .put("clientName", p.name)
                        .put("clientVersion", p.version)
                        .put("deviceMake", p.make)
                        .put("deviceModel", p.model)
                        .put("osName", p.osName)
                        .put("osVersion", p.osVersion)
                        .put("hl", "en")
                        .put("gl", "US");
                if (p.sdk > 0) client.put("androidSdkVersion", p.sdk);
                if (!visitor.isEmpty()) client.put("visitorData", visitor);

                JSONObject payload = new JSONObject()
                        .put("context", new JSONObject().put("client", client))
                        .put("videoId", videoId)
                        .put("contentCheckOk", true)
                        .put("racyCheckOk", true);

                String response = postJson(PLAYER_URL, payload.toString(), p.userAgent, null, p.clientId, p.version, visitor);
                ResolvedStream stream = pickBestAudioFormat(response, p.userAgent);
                if (stream != null) {
                    return stream;
                }
            } catch (IOException e) {
                lastError = e;
            }
        }
        if (lastError != null) throw lastError;
        throw new IOException("No playable audio stream found");
    }

    static ResolvedStream pickBestAudioFormat(String jsonBody, String userAgent) throws JSONException {
        JSONObject root = new JSONObject(jsonBody);
        JSONObject playability = root.optJSONObject("playabilityStatus");
        if (playability != null && !"OK".equals(playability.optString("status"))) {
            return null;
        }
        JSONObject streaming = root.optJSONObject("streamingData");
        if (streaming == null) return null;
        JSONArray formats = streaming.optJSONArray("adaptiveFormats");
        if (formats == null) return null;

        ResolvedStream bestMp4 = null;
        ResolvedStream bestWebm = null;
        for (int i = 0; i < formats.length(); i++) {
            JSONObject f = formats.optJSONObject(i);
            if (f == null) continue;
            String mime = f.optString("mimeType", "");
            String url = f.optString("url", "");
            if (!mime.startsWith("audio/") || url.isEmpty()) continue;
            int bitrate = f.optInt("bitrate", 0);
            long contentLength = 0L;
            try {
                String cl = f.optString("contentLength", "");
                if (!cl.isEmpty()) contentLength = Long.parseLong(cl);
            } catch (NumberFormatException ignored) {
            }
            String cleanMime = mime.contains(";") ? mime.substring(0, mime.indexOf(';')).trim() : mime;
            ResolvedStream candidate = new ResolvedStream(url, cleanMime, userAgent, bitrate, contentLength);
            if (cleanMime.contains("mp4")) {
                if (bestMp4 == null || candidate.bitrate > bestMp4.bitrate) bestMp4 = candidate;
            } else if (cleanMime.contains("webm")) {
                if (bestWebm == null || candidate.bitrate > bestWebm.bitrate) bestWebm = candidate;
            }
        }
        // Prefer Opus/WebM (higher bitrate and decoded reliably by Media3/FFmpeg without system Codec2 quirks).
        return bestWebm != null ? bestWebm : bestMp4;
    }

    public static File fetchToCache(Context context, OnlineTrack track) throws IOException, JSONException {
        File dir = cacheDir(context);
        File cachedWebm = new File(dir, track.id + ".webm");
        if (cachedWebm.exists() && cachedWebm.length() > 4096) {
            cachedWebm.setLastModified(System.currentTimeMillis());
            return cachedWebm;
        }
        File cachedM4a = new File(dir, track.id + ".m4a");
        if (cachedM4a.exists() && cachedM4a.length() > 4096) {
            cachedM4a.setLastModified(System.currentTimeMillis());
            return cachedM4a;
        }

        ResolvedStream stream = resolveAudioStream(track.id);
        File target = new File(dir, track.id + stream.extension());
        File temp = new File(dir, track.id + ".tmp");

        try (OutputStream os = new FileOutputStream(temp)) {
            long total = stream.contentLength;
            long offset = 0L;
            byte[] buf = new byte[16384];
            while (true) {
                long end = total > 0
                        ? Math.min(offset + RANGE_CHUNK_BYTES - 1L, total - 1L)
                        : (offset + RANGE_CHUNK_BYTES - 1L);
                HttpURLConnection conn = (HttpURLConnection) new URL(stream.url).openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(20000);
                conn.setRequestProperty("User-Agent", stream.userAgent);
                conn.setRequestProperty("Range", "bytes=" + offset + "-" + end);
                try {
                    int code = conn.getResponseCode();
                    if (code == 416 && offset > 0) {
                        break;
                    }
                    if (code < 200 || code >= 300) {
                        throw new IOException("Audio HTTP " + code);
                    }
                    if (total <= 0) {
                        String cr = conn.getHeaderField("Content-Range");
                        if (cr != null && cr.contains("/")) {
                            try {
                                total = Long.parseLong(cr.substring(cr.lastIndexOf('/') + 1).trim());
                            } catch (NumberFormatException ignored) {
                            }
                        }
                    }
                    long chunkRead = 0L;
                    try (InputStream is = new BufferedInputStream(conn.getInputStream())) {
                        int n;
                        while ((n = is.read(buf)) >= 0) {
                            os.write(buf, 0, n);
                            chunkRead += n;
                        }
                    }
                    if (chunkRead <= 0) break;
                    offset += chunkRead;
                    if (total > 0 && offset >= total) break;
                    if (code == 200) break;
                } finally {
                    conn.disconnect();
                }
            }
        } catch (IOException e) {
            temp.delete();
            throw e;
        }

        if (temp.length() < 1024) {
            temp.delete();
            throw new IOException("Empty audio stream");
        }
        if (target.exists()) target.delete();
        if (!temp.renameTo(target)) {
            temp.delete();
            throw new IOException("Failed to finalize cached audio");
        }
        trimCache(dir);
        return target;
    }

    private static File cacheDir(Context context) throws IOException {
        File dir = new File(context.getCacheDir(), "mzgram_online_music");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Cannot create online music cache directory");
        }
        File nomedia = new File(dir, ".nomedia");
        if (!nomedia.exists()) {
            try {
                nomedia.createNewFile();
            } catch (IOException ignored) {
            }
        }
        return dir;
    }

    private static void trimCache(File dir) {
        File[] files = dir.listFiles((d, name) -> name.endsWith(".m4a") || name.endsWith(".webm"));
        if (files == null || files.length == 0) return;
        long total = 0;
        for (File f : files) total += f.length();
        if (total <= MAX_CACHE_BYTES) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        for (File f : files) {
            if (total <= MAX_CACHE_BYTES * 8 / 10) break;
            long len = f.length();
            if (f.delete()) total -= len;
        }
    }

    private static String postJson(String url, String jsonBody, String userAgent, String origin) throws IOException {
        return postJson(url, jsonBody, userAgent, origin, null, null, null);
    }

    private static String postJson(String url, String jsonBody, String userAgent, String origin,
                                   String clientId, String clientVersion, String visitorData) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(15000);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("User-Agent", userAgent);
        if (origin != null) {
            conn.setRequestProperty("Origin", origin);
            conn.setRequestProperty("Referer", origin + "/");
        }
        if (clientId != null && !clientId.isEmpty()) {
            conn.setRequestProperty("X-YouTube-Client-Name", clientId);
        }
        if (clientVersion != null && !clientVersion.isEmpty()) {
            conn.setRequestProperty("X-YouTube-Client-Version", clientVersion);
        }
        if (visitorData != null && !visitorData.isEmpty()) {
            conn.setRequestProperty("X-Goog-Visitor-Id", visitorData);
        }
        try {
            byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
            }
            int code = conn.getResponseCode();
            InputStream stream = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
            String body = stream == null ? "" : readAll(stream);
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code);
            }
            return body;
        } finally {
            conn.disconnect();
        }
    }

    private static String readAll(InputStream is) throws IOException {
        try (InputStream in = is; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static final class ClientProfile {
        final String name, version, clientId, make, model, osName, osVersion, userAgent;
        final int sdk;

        ClientProfile(String name, String version, String clientId, String make, String model,
                      String osName, String osVersion, int sdk, String userAgent) {
            this.name = name;
            this.version = version;
            this.clientId = clientId;
            this.make = make;
            this.model = model;
            this.osName = osName;
            this.osVersion = osVersion;
            this.sdk = sdk;
            this.userAgent = userAgent;
        }
    }
}
