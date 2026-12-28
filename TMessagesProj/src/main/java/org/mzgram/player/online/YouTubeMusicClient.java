package org.mzgram.player.online;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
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
    private static final String BROWSE_URL = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false";
    private static final String NEXT_URL = "https://music.youtube.com/youtubei/v1/next?prettyPrint=false";
    private static final String VISITOR_URL = "https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false";
    private static final String PLAYER_URL = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false";
    private static final String SONGS_PARAMS = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D";
    private static final String ALBUMS_PARAMS = "EgWKAQIYAWoKEAkQBRAKEAMQBA%3D%3D";
    private static final String ARTISTS_PARAMS = "EgWKAQIgAWoKEAkQBRAKEAMQBA%3D%3D";

    public static final int FILTER_ALL = 0;
    public static final int FILTER_SONGS = 1;
    public static final int FILTER_ALBUMS = 2;
    public static final int FILTER_ARTISTS = 3;
    private static final String WEB_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final String VISIONOS_UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15";
    private static final int RANGE_CHUNK_BYTES = 512 * 1024;
    private static final long STREAM_CACHE_TTL_MS = 10L * 60L * 1000L;
    private static volatile String cachedVisitorData = "";
    private static final java.util.Map<String, CachedStream> STREAM_CACHE =
            java.util.Collections.synchronizedMap(new LinkedHashMap<String, CachedStream>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, CachedStream> eldest) {
                    return size() > 16;
                }
            });

    private static final class CachedStream {
        final ResolvedStream stream;
        final long expiresAtMs;

        CachedStream(ResolvedStream stream, long expiresAtMs) {
            this.stream = stream;
            this.expiresAtMs = expiresAtMs;
        }
    }

    private static final long MAX_CACHE_BYTES = 150L * 1024L * 1024L;
    private static final Pattern DURATION_PATTERN = Pattern.compile("^\\d{1,2}:\\d{2}(:\\d{2})?$");
    private static final Pattern YEAR_PATTERN = Pattern.compile("^(19|20)\\d{2}$");
    private static final Pattern SIZE_WH_PARAM = Pattern.compile("=w(\\d+)-h(\\d+)");
    private static final Pattern SIZE_S_PARAM = Pattern.compile("=s(\\d+)");
    private static final Pattern NOISE_BRACKETS = Pattern.compile(
            "[\\(\\[\\{]\\s*(official\\s*(music\\s*)?(video|audio|lyric\\s*video|visualizer)|lyric\\s*video|lyrics|audio|hd|hq|4k|video)\\s*[\\)\\]\\}]",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern NON_ALNUM = Pattern.compile("[^\\p{L}\\p{Nd}]+");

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
        return search(query, FILTER_SONGS, locale, limit);
    }

    public static ArrayList<OnlineTrack> search(String query, int filter, Locale locale, int limit) throws IOException, JSONException {
        if (query == null || query.trim().isEmpty()) {
            return new ArrayList<>();
        }
        String lang = locale == null || locale.getLanguage().isEmpty() ? "en" : locale.getLanguage();
        String params = switch (filter) {
            case FILTER_SONGS -> SONGS_PARAMS;
            case FILTER_ALBUMS -> ALBUMS_PARAMS;
            case FILTER_ARTISTS -> ARTISTS_PARAMS;
            default -> null;
        };
        ArrayList<OnlineTrack> tracks = runSearch(query.trim(), lang, params, filter, limit);
        if (tracks.isEmpty() && params != null) {
            tracks = runSearch(query.trim(), lang, null, FILTER_ALL, limit);
        }
        return tracks;
    }

    public static final class BrowsePage {
        public final boolean isArtist;
        public final String browseId;
        public final String title;
        public final String subtitle;
        public final String artistName;
        public final String artistBrowseId;
        public final String coverUrl;
        public final ArrayList<OnlineTrack> songs;
        public final ArrayList<OnlineTrack> albums;
        public final ArrayList<OnlineTrack> singles;
        public final ArrayList<OnlineTrack> relatedArtists;

        public BrowsePage(boolean isArtist, String browseId, String title, String subtitle,
                          String artistName, String artistBrowseId, String coverUrl,
                          ArrayList<OnlineTrack> songs, ArrayList<OnlineTrack> albums,
                          ArrayList<OnlineTrack> singles, ArrayList<OnlineTrack> relatedArtists) {
            this.isArtist = isArtist;
            this.browseId = browseId == null ? "" : browseId;
            this.title = title == null ? "" : title;
            this.subtitle = subtitle == null ? "" : subtitle;
            this.artistName = artistName == null ? "" : artistName;
            this.artistBrowseId = artistBrowseId == null ? "" : artistBrowseId;
            this.coverUrl = coverUrl == null ? "" : coverUrl;
            this.songs = songs == null ? new ArrayList<>() : songs;
            this.albums = albums == null ? new ArrayList<>() : albums;
            this.singles = singles == null ? new ArrayList<>() : singles;
            this.relatedArtists = relatedArtists == null ? new ArrayList<>() : relatedArtists;
        }
    }

    public static BrowsePage browsePage(String browseId, OnlineTrack seed, Locale locale) throws IOException, JSONException {
        if (browseId == null || browseId.trim().isEmpty()) {
            return new BrowsePage(false, "", "", "", "", "", "", null, null, null, null);
        }
        String cleanId = browseId.trim();
        String lang = locale == null || locale.getLanguage().isEmpty() ? "en" : locale.getLanguage();
        JSONObject client = new JSONObject()
                .put("clientName", "WEB_REMIX")
                .put("clientVersion", "1.20251201.01.00")
                .put("hl", lang)
                .put("gl", "US");
        JSONObject payload = new JSONObject()
                .put("context", new JSONObject().put("client", client))
                .put("browseId", cleanId);
        String body = postJson(BROWSE_URL, payload.toString(), WEB_UA, "https://music.youtube.com");
        return parseBrowsePage(body, cleanId, seed);
    }

    static BrowsePage parseBrowsePage(String jsonBody, String browseId, OnlineTrack seed) throws JSONException {
        JSONObject root = new JSONObject(jsonBody);
        boolean isArtist = browseId.startsWith("UC") || (seed != null && seed.isArtist());

        String title = seed != null ? seed.title : "";
        String subtitle = "";
        String artistName = seed != null ? (isArtist ? seed.title : seed.artist) : "";
        String artistBrowseId = isArtist ? browseId : "";
        String coverUrl = seed != null ? seed.coverUrl : "";

        // Parse Artist header (musicImmersiveHeaderRenderer / musicVisualHeaderRenderer)
        JSONObject header = root.optJSONObject("header");
        if (header != null) {
            JSONObject artistHdr = header.optJSONObject("musicImmersiveHeaderRenderer");
            if (artistHdr == null) artistHdr = header.optJSONObject("musicVisualHeaderRenderer");
            if (artistHdr == null) artistHdr = header.optJSONObject("musicDetailHeaderRenderer");
            if (artistHdr != null) {
                String t = readRuns(artistHdr.optJSONObject("title"));
                if (!t.isEmpty()) title = t;
                if (isArtist && !title.isEmpty()) artistName = title;

                String listeners = readRuns(artistHdr.optJSONObject("monthlyListenerCount"));
                String subs = "";
                JSONObject subBtn = artistHdr.optJSONObject("subscriptionButton");
                if (subBtn != null) {
                    JSONObject sbr = subBtn.optJSONObject("subscribeButtonRenderer");
                    if (sbr != null) {
                        subs = readRuns(sbr.optJSONObject("longSubscriberCountText"));
                        if (subs.isEmpty()) subs = readRuns(sbr.optJSONObject("subscriberCountText"));
                    }
                }
                if (!listeners.isEmpty() && !subs.isEmpty()) {
                    subtitle = listeners + " · " + subs;
                } else if (!listeners.isEmpty()) {
                    subtitle = listeners;
                } else if (!subs.isEmpty()) {
                    subtitle = subs;
                } else {
                    String s = readRuns(artistHdr.optJSONObject("subtitle"));
                    if (!s.isEmpty()) subtitle = s;
                }
                String hdrThumb = extractDeepThumbnail(artistHdr.optJSONObject("thumbnail"));
                if (!hdrThumb.isEmpty()) coverUrl = hdrThumb;
            }
        }

        // Parse Album header (musicResponsiveHeaderRenderer)
        JSONObject respHdr = findFirstObject(root, "musicResponsiveHeaderRenderer");
        if (respHdr != null) {
            String t = readRuns(respHdr.optJSONObject("title"));
            if (!t.isEmpty()) title = t;

            JSONObject strap = respHdr.optJSONObject("straplineTextOne");
            if (strap != null) {
                String strapArtist = readRuns(strap);
                if (!strapArtist.isEmpty()) artistName = strapArtist;
                String strapBid = findFirstBrowseIdWithPrefix(strap, "UC");
                if (!strapBid.isEmpty()) artistBrowseId = strapBid;
            }

            String sub1 = readRuns(respHdr.optJSONObject("subtitle")).replace(" • ", " · ");
            String sub2 = readRuns(respHdr.optJSONObject("secondSubtitle")).replace(" • ", " · ");
            if (!sub1.isEmpty() && !sub2.isEmpty()) {
                subtitle = sub1 + " · " + sub2;
            } else if (!sub1.isEmpty()) {
                subtitle = sub1;
            } else if (!sub2.isEmpty()) {
                subtitle = sub2;
            }
            String hdrThumb = extractDeepThumbnail(respHdr.optJSONObject("thumbnail"));
            if (!hdrThumb.isEmpty()) coverUrl = hdrThumb;
        }

        // Collect songs (Top songs on Artist page, or full tracklist on Album page)
        LinkedHashMap<String, OnlineTrack> songMap = new LinkedHashMap<>();
        collectRenderers(root, songMap, FILTER_SONGS, isArtist ? 15 : 60);
        ArrayList<OnlineTrack> songs = new ArrayList<>(songMap.size());
        for (OnlineTrack raw : songMap.values()) {
            String trackArtist = raw.artist.isEmpty() ? artistName : raw.artist;
            String trackAlbum = raw.album.isEmpty() ? (isArtist ? "" : title) : raw.album;
            String trackCover = raw.coverUrl.isEmpty() ? coverUrl : raw.coverUrl;
            songs.add(new OnlineTrack(
                    raw.source,
                    OnlineTrack.KIND_SONG,
                    raw.id,
                    raw.browseId,
                    raw.title,
                    trackArtist,
                    trackAlbum,
                    raw.seconds,
                    trackCover,
                    raw.telegramMessage
            ));
        }

        // Collect carousels (Albums, Singles & EPs, Fans might also like)
        ArrayList<OnlineTrack> albums = new ArrayList<>();
        ArrayList<OnlineTrack> singles = new ArrayList<>();
        ArrayList<OnlineTrack> relatedArtists = new ArrayList<>();
        if (isArtist) {
            ArrayList<JSONObject> carousels = new ArrayList<>();
            collectObjectsByKey(root, "musicCarouselShelfRenderer", carousels);
            for (JSONObject carousel : carousels) {
                String shelfTitle = "";
                JSONObject cHdr = carousel.optJSONObject("header");
                if (cHdr != null) {
                    JSONObject basic = cHdr.optJSONObject("musicCarouselShelfBasicHeaderRenderer");
                    if (basic != null) shelfTitle = readRuns(basic.optJSONObject("title")).toLowerCase(Locale.ROOT);
                }
                boolean shelfLooksSingle = shelfTitle.contains("single") || shelfTitle.contains("ep")
                        || shelfTitle.contains("сингл") || shelfTitle.contains("мініальбом")
                        || shelfTitle.contains("мини-альбом");

                JSONArray contents = carousel.optJSONArray("contents");
                if (contents == null) continue;
                for (int i = 0; i < contents.length(); i++) {
                    JSONObject entry = contents.optJSONObject(i);
                    if (entry == null) continue;
                    JSONObject twoRow = entry.optJSONObject("musicTwoRowItemRenderer");
                    if (twoRow == null) continue;
                    String itemTitle = readRuns(twoRow.optJSONObject("title"));
                    if (itemTitle.isEmpty()) continue;
                    String itemSub = readRuns(twoRow.optJSONObject("subtitle")).replace(" • ", " · ");
                    String itemBid = extractBrowseId(twoRow);
                    if (itemBid == null || itemBid.isEmpty()) continue;
                    String itemCover = extractDeepThumbnail(twoRow.optJSONObject("thumbnailRenderer"));

                    if (itemBid.startsWith("UC")) {
                        if (relatedArtists.size() < 12 && !containsBrowseId(relatedArtists, itemBid)) {
                            relatedArtists.add(new OnlineTrack(
                                    OnlineTrack.SOURCE_YOUTUBE, OnlineTrack.KIND_ARTIST,
                                    "", itemBid, itemTitle, itemSub, "", 0, itemCover, null));
                        }
                    } else if (itemBid.startsWith("MPRE") || itemBid.startsWith("OLAK")) {
                        String lowerSub = itemSub.toLowerCase(Locale.ROOT);
                        boolean isSingle = shelfLooksSingle || lowerSub.startsWith("single")
                                || lowerSub.startsWith("ep") || lowerSub.startsWith("сингл");
                        ArrayList<OnlineTrack> target = isSingle ? singles : albums;
                        if (target.size() < 15 && !containsBrowseId(target, itemBid)) {
                            target.add(new OnlineTrack(
                                    OnlineTrack.SOURCE_YOUTUBE, OnlineTrack.KIND_ALBUM,
                                    "", itemBid, itemTitle, artistName, itemSub, 0, itemCover, null));
                        }
                    }
                }
            }
        }

        return new BrowsePage(isArtist, browseId, title, subtitle, artistName, artistBrowseId,
                coverUrl, songs, albums, singles, relatedArtists);
    }

    private static boolean containsBrowseId(List<OnlineTrack> list, String browseId) {
        for (OnlineTrack t : list) {
            if (browseId.equals(t.browseId)) return true;
        }
        return false;
    }

    private static JSONObject findFirstObject(Object node, String key) {
        if (node instanceof JSONObject obj) {
            JSONObject hit = obj.optJSONObject(key);
            if (hit != null) return hit;
            JSONArray names = obj.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    JSONObject found = findFirstObject(obj.opt(names.optString(i)), key);
                    if (found != null) return found;
                }
            }
        } else if (node instanceof JSONArray arr) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject found = findFirstObject(arr.opt(i), key);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void collectObjectsByKey(Object node, String key, ArrayList<JSONObject> out) {
        if (node instanceof JSONObject obj) {
            JSONObject hit = obj.optJSONObject(key);
            if (hit != null) out.add(hit);
            JSONArray names = obj.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    collectObjectsByKey(obj.opt(names.optString(i)), key, out);
                }
            }
        } else if (node instanceof JSONArray arr) {
            for (int i = 0; i < arr.length(); i++) {
                collectObjectsByKey(arr.opt(i), key, out);
            }
        }
    }

    private static String findFirstBrowseIdWithPrefix(Object node, String prefix) {
        if (node instanceof JSONObject obj) {
            String bid = obj.optString("browseId", "");
            if (bid.startsWith(prefix)) return bid;
            JSONArray names = obj.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    String found = findFirstBrowseIdWithPrefix(obj.opt(names.optString(i)), prefix);
                    if (!found.isEmpty()) return found;
                }
            }
        } else if (node instanceof JSONArray arr) {
            for (int i = 0; i < arr.length(); i++) {
                String found = findFirstBrowseIdWithPrefix(arr.opt(i), prefix);
                if (!found.isEmpty()) return found;
            }
        }
        return "";
    }

    private static String extractDeepThumbnail(JSONObject obj) {
        if (obj == null) return "";
        JSONArray thumbs = findFirstThumbnailsArray(obj);
        if (thumbs == null || thumbs.length() == 0) return "";
        JSONObject best = thumbs.optJSONObject(thumbs.length() - 1);
        if (best == null) return "";
        return upgradeThumbnailUrl(best.optString("url", ""));
    }

    private static JSONArray findFirstThumbnailsArray(Object node) {
        if (node instanceof JSONObject obj) {
            JSONArray arr = obj.optJSONArray("thumbnails");
            if (arr != null && arr.length() > 0) return arr;
            JSONArray names = obj.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    JSONArray found = findFirstThumbnailsArray(obj.opt(names.optString(i)));
                    if (found != null) return found;
                }
            }
        } else if (node instanceof JSONArray arr) {
            for (int i = 0; i < arr.length(); i++) {
                JSONArray found = findFirstThumbnailsArray(arr.opt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    public static ArrayList<OnlineTrack> browse(String browseId, Locale locale, int limit) throws IOException, JSONException {
        BrowsePage page = browsePage(browseId, null, locale);
        return page.songs.size() > limit ? new ArrayList<>(page.songs.subList(0, limit)) : page.songs;
    }

    private static ArrayList<OnlineTrack> runSearch(String query, String lang, String params, int filter, int limit)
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
        return parseSearchResponse(body, filter, limit);
    }

    static ArrayList<OnlineTrack> parseSearchResponse(String jsonBody, int limit) throws JSONException {
        return parseSearchResponse(jsonBody, FILTER_SONGS, limit);
    }

    static ArrayList<OnlineTrack> parseSearchResponse(String jsonBody, int filter, int limit) throws JSONException {
        JSONObject root = new JSONObject(jsonBody);
        LinkedHashMap<String, OnlineTrack> found = new LinkedHashMap<>();
        collectRenderers(root, found, filter, limit);
        return new ArrayList<>(found.values());
    }

    private static void collectRenderers(Object node, LinkedHashMap<String, OnlineTrack> out, int filter, int limit) {
        collectRenderers(node, out, filter, limit, "");
    }

    private static void collectRenderers(Object node, LinkedHashMap<String, OnlineTrack> out,
                                         int filter, int limit, String inheritedArtist) {
        if (out.size() >= limit || node == null) return;
        if (node instanceof JSONObject obj) {
            JSONObject card = obj.optJSONObject("musicCardShelfRenderer");
            if (card != null) {
                String cardTitle = readRuns(card.optJSONObject("title"));
                String cardSub = readRuns(card.optJSONObject("subtitle"));
                String cardVideoId = findFirstVideoId(card.optJSONObject("onTap"));
                if (cardVideoId == null || cardVideoId.length() != 11) {
                    cardVideoId = findFirstVideoId(card.optJSONObject("title"));
                }
                String cardBid = findFirstBrowseIdWithPrefix(card.optJSONObject("onTap"), "UC");
                if (cardBid.isEmpty()) cardBid = findFirstBrowseIdWithPrefix(card.optJSONObject("title"), "UC");
                if (cardBid.isEmpty()) cardBid = findFirstBrowseIdWithPrefix(card.optJSONObject("onTap"), "MPRE");
                if (cardBid.isEmpty()) cardBid = findFirstBrowseIdWithPrefix(card.optJSONObject("title"), "MPRE");
                String cardCover = extractDeepThumbnail(card.optJSONObject("thumbnail"));

                String nextInherited = inheritedArtist;
                if (!cardTitle.isEmpty() && cardVideoId != null && cardVideoId.length() == 11
                        && (filter == FILTER_ALL || filter == FILTER_SONGS)) {
                    // Top result is a song/video (e.g. searching "nettie" returns "Nettie" by Type O Negative).
                    String cardArtist = "";
                    String cardAlbum = "";
                    int cardSeconds = 0;
                    JSONObject subObj = card.optJSONObject("subtitle");
                    JSONArray subRuns = subObj != null ? subObj.optJSONArray("runs") : null;
                    ArrayList<String> artistParts = new ArrayList<>();
                    ArrayList<String> fallbackLabels = new ArrayList<>();
                    if (subRuns != null) {
                        for (int i = 0; i < subRuns.length(); i++) {
                            JSONObject run = subRuns.optJSONObject(i);
                            if (run == null) continue;
                            String p = run.optString("text", "").trim();
                            if (p.isEmpty() || p.equals("•") || p.equals("·") || p.equals("&") || p.equals(",")) continue;
                            if (DURATION_PATTERN.matcher(p).matches()) {
                                cardSeconds = parseDuration(p);
                                continue;
                            }
                            String runBid = "";
                            JSONObject nav = run.optJSONObject("navigationEndpoint");
                            if (nav != null) {
                                JSONObject be = nav.optJSONObject("browseEndpoint");
                                if (be != null) runBid = be.optString("browseId", "");
                            }
                            if (runBid.startsWith("UC")) {
                                if (!artistParts.contains(p)) artistParts.add(p);
                            } else if (runBid.startsWith("MPRE") || runBid.startsWith("OLAK")) {
                                if (cardAlbum.isEmpty()) cardAlbum = p;
                            } else if (!looksLikeCount(p) && !isMediaTypeLabel(p)) {
                                fallbackLabels.add(p);
                            }
                        }
                    }
                    if (!artistParts.isEmpty()) {
                        cardArtist = joinComma(artistParts);
                    } else if (!fallbackLabels.isEmpty()) {
                        cardArtist = fallbackLabels.get(0);
                    }
                    if (cardAlbum.isEmpty()) {
                        for (String lbl : fallbackLabels) {
                            if (!lbl.equals(cardArtist) && !artistParts.contains(lbl)) {
                                cardAlbum = lbl;
                                break;
                            }
                        }
                    }
                    OnlineTrack topSong = new OnlineTrack(
                            OnlineTrack.SOURCE_YOUTUBE,
                            OnlineTrack.KIND_SONG,
                            cardVideoId,
                            "",
                            cardTitle,
                            cardArtist,
                            cardAlbum,
                            cardSeconds,
                            cardCover,
                            null
                    );
                    if (!out.containsKey(topSong.key())) {
                        out.put(topSong.key(), topSong);
                        if (out.size() >= limit) return;
                    }
                } else if (!cardTitle.isEmpty() && !cardBid.isEmpty()) {
                    boolean cardIsArtist = cardBid.startsWith("UC");
                    if (cardIsArtist) {
                        nextInherited = cardTitle;
                    }
                    boolean wantCard = filter == FILTER_ALL
                            || (cardIsArtist && filter == FILTER_ARTISTS)
                            || (!cardIsArtist && filter == FILTER_ALBUMS);
                    if (wantCard) {
                        String cleanSub = cleanCardSubtitle(cardSub);
                        OnlineTrack top = new OnlineTrack(
                                OnlineTrack.SOURCE_YOUTUBE,
                                cardIsArtist ? OnlineTrack.KIND_ARTIST : OnlineTrack.KIND_ALBUM,
                                "",
                                cardBid,
                                cardTitle,
                                cleanSub,
                                "",
                                0,
                                cardCover,
                                null
                        );
                        if (!out.containsKey(top.key())) {
                            out.put(top.key(), top);
                            if (out.size() >= limit) return;
                        }
                    }
                }
                JSONArray cardContents = card.optJSONArray("contents");
                if (cardContents != null) {
                    collectRenderers(cardContents, out, filter, limit, nextInherited);
                }
                return;
            }
            JSONObject item = obj.optJSONObject("musicResponsiveListItemRenderer");
            if (item != null) {
                OnlineTrack track = parseItem(item, filter, inheritedArtist);
                if (track != null && !out.containsKey(track.key())) {
                    out.put(track.key(), track);
                    if (out.size() >= limit) return;
                }
            }
            JSONArray names = obj.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    collectRenderers(obj.opt(names.optString(i)), out, filter, limit, inheritedArtist);
                    if (out.size() >= limit) return;
                }
            }
        } else if (node instanceof JSONArray arr) {
            for (int i = 0; i < arr.length(); i++) {
                collectRenderers(arr.opt(i), out, filter, limit, inheritedArtist);
                if (out.size() >= limit) return;
            }
        }
    }

    private static String cleanCardSubtitle(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String[] parts = raw.split("\\s*[•·]\\s*");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            String t = p.trim();
            if (t.isEmpty() || isMediaTypeLabel(t)) continue;
            if (sb.length() > 0) sb.append(" · ");
            sb.append(t);
        }
        return sb.toString();
    }

    private static OnlineTrack parseItem(JSONObject item, int filter, String inheritedArtist) {
        JSONArray flexColumns = item.optJSONArray("flexColumns");
        if (flexColumns == null || flexColumns.length() == 0) return null;

        String title = readColumnText(flexColumns.optJSONObject(0));
        if (title.isEmpty()) return null;

        String videoId = extractVideoId(item);
        String browseId = extractBrowseId(item);

        int kind = OnlineTrack.KIND_SONG;
        if (videoId == null || videoId.length() != 11) {
            if (browseId != null && !browseId.isEmpty()) {
                if (browseId.startsWith("UC") || filter == FILTER_ARTISTS) {
                    kind = OnlineTrack.KIND_ARTIST;
                } else if (browseId.startsWith("MPRE") || browseId.startsWith("OLAK") || filter == FILTER_ALBUMS) {
                    kind = OnlineTrack.KIND_ALBUM;
                } else {
                    return null;
                }
            } else {
                return null;
            }
        } else if (filter == FILTER_ALBUMS || filter == FILTER_ARTISTS) {
            return null;
        }

        String artist = "";
        String album = "";
        int seconds = 0;

        if (flexColumns.length() > 1) {
            ArrayList<String> artistParts = new ArrayList<>();
            ArrayList<String> fallbackLabels = new ArrayList<>();
            String year = "";
            for (int colIdx = 1; colIdx < flexColumns.length(); colIdx++) {
                JSONArray runs = readColumnRuns(flexColumns.optJSONObject(colIdx));
                if (runs == null) continue;
                for (int i = 0; i < runs.length(); i++) {
                    JSONObject run = runs.optJSONObject(i);
                    if (run == null) continue;
                    String p = run.optString("text", "").trim();
                    if (p.isEmpty() || p.equals("•") || p.equals("·") || p.equals("&") || p.equals(",")) continue;
                    if (DURATION_PATTERN.matcher(p).matches()) {
                        seconds = parseDuration(p);
                        continue;
                    }
                    if (kind == OnlineTrack.KIND_ARTIST) {
                        if (!isMediaTypeLabel(p)) {
                            fallbackLabels.add(p);
                        }
                        continue;
                    }
                    String runBid = "";
                    JSONObject nav = run.optJSONObject("navigationEndpoint");
                    if (nav != null) {
                        JSONObject be = nav.optJSONObject("browseEndpoint");
                        if (be != null) runBid = be.optString("browseId", "");
                    }
                    if (runBid.startsWith("UC")) {
                        if (!artistParts.contains(p)) artistParts.add(p);
                    } else if (runBid.startsWith("MPRE") || runBid.startsWith("OLAK")) {
                        if (album.isEmpty()) album = p;
                    } else if (kind == OnlineTrack.KIND_ALBUM && YEAR_PATTERN.matcher(p).matches()) {
                        if (year.isEmpty()) year = p;
                    } else if (!looksLikeCount(p) && !isMediaTypeLabel(p)) {
                        fallbackLabels.add(p);
                    }
                }
            }
            if (kind == OnlineTrack.KIND_ARTIST) {
                if (!fallbackLabels.isEmpty()) artist = fallbackLabels.get(0);
            } else if (kind == OnlineTrack.KIND_ALBUM) {
                if (!artistParts.isEmpty()) {
                    artist = joinComma(artistParts);
                } else if (!fallbackLabels.isEmpty()) {
                    artist = fallbackLabels.get(0);
                }
                if (!year.isEmpty()) {
                    album = year;
                } else if (album.isEmpty() && fallbackLabels.size() > 1) {
                    album = fallbackLabels.get(1);
                }
            } else {
                if (!artistParts.isEmpty()) {
                    artist = joinComma(artistParts);
                } else if (!fallbackLabels.isEmpty()) {
                    artist = fallbackLabels.get(0);
                }
                if (album.isEmpty()) {
                    for (String lbl : fallbackLabels) {
                        if (!lbl.equals(artist) && !artistParts.contains(lbl)) {
                            album = lbl;
                            break;
                        }
                    }
                }
            }
        }

        if (seconds == 0 && kind == OnlineTrack.KIND_SONG) {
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

        if (artist.isEmpty() && kind == OnlineTrack.KIND_SONG && inheritedArtist != null && !inheritedArtist.isEmpty()) {
            artist = inheritedArtist;
        }
        String coverUrl = extractThumbnail(item);
        return new OnlineTrack(
                OnlineTrack.SOURCE_YOUTUBE,
                kind,
                videoId == null ? "" : videoId,
                browseId == null ? "" : browseId,
                title,
                artist,
                album,
                seconds,
                coverUrl,
                null
        );
    }

    private static String extractBrowseId(JSONObject item) {
        JSONObject nav = item.optJSONObject("navigationEndpoint");
        if (nav != null) {
            JSONObject browse = nav.optJSONObject("browseEndpoint");
            if (browse != null) {
                String id = browse.optString("browseId", "");
                if (!id.isEmpty()) return id;
            }
        }
        return null;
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

    private static JSONArray readColumnRuns(JSONObject column) {
        if (column == null) return null;
        JSONObject renderer = column.optJSONObject("musicResponsiveListItemFlexColumnRenderer");
        if (renderer == null) return null;
        JSONObject textObj = renderer.optJSONObject("text");
        return textObj == null ? null : textObj.optJSONArray("runs");
    }

    private static String joinComma(List<String> items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(items.get(i));
        }
        return sb.toString();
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

    /** Upgrades Google / YouTube cover URLs to crisp 1080px for full player, hero banners, and lockscreen. */
    public static String upgradeThumbnailUrl(String url) {
        if (url == null || url.isEmpty()) return "";
        if (url.contains("googleusercontent.com")) {
            Matcher m = SIZE_WH_PARAM.matcher(url);
            if (m.find()) {
                int w = safeParseInt(m.group(1));
                int h = safeParseInt(m.group(2));
                if (w > 0 && h > 0 && w != h) {
                    if (w >= 1080) return url;
                    int targetW = 1080;
                    int targetH = Math.max(300, Math.round((float) h * targetW / w));
                    return m.replaceFirst("=w" + targetW + "-h" + targetH);
                }
                return m.replaceFirst("=w1080-h1080");
            }
            Matcher ms = SIZE_S_PARAM.matcher(url);
            if (ms.find()) {
                return ms.replaceFirst("=s1080");
            }
        }
        if (url.contains("i.ytimg.com")) {
            if (url.contains("/default.jpg")) return url.replace("/default.jpg", "/hqdefault.jpg");
            if (url.contains("/mqdefault.jpg")) return url.replace("/mqdefault.jpg", "/hqdefault.jpg");
        }
        return url;
    }

    /** Returns a fast, memory-efficient 360px variant of Google/YouTube artwork for list & grid thumbnails. */
    public static String listThumbnailUrl(String url) {
        if (url == null || url.isEmpty()) return "";
        if (url.contains("googleusercontent.com")) {
            Matcher m = SIZE_WH_PARAM.matcher(url);
            if (m.find()) {
                int w = safeParseInt(m.group(1));
                int h = safeParseInt(m.group(2));
                if (w > 0 && h > 0 && w != h) {
                    int targetW = 540;
                    int targetH = Math.max(180, Math.round((float) h * targetW / w));
                    return m.replaceFirst("=w" + targetW + "-h" + targetH);
                }
                return m.replaceFirst("=w360-h360");
            }
            Matcher ms = SIZE_S_PARAM.matcher(url);
            if (ms.find()) {
                return ms.replaceFirst("=s360");
            }
        }
        return url;
    }

    private static int safeParseInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /** Fetches similar/related radio mix tracks for continuous autoplay after a YouTube song. */
    public static ArrayList<OnlineTrack> fetchRadioMix(String videoId, Locale locale, int limit)
            throws IOException, JSONException {
        if (videoId == null || videoId.length() != 11) return new ArrayList<>();
        String lang = locale == null || locale.getLanguage().isEmpty() ? "en" : locale.getLanguage();
        JSONObject client = new JSONObject()
                .put("clientName", "WEB_REMIX")
                .put("clientVersion", "1.20251201.01.00")
                .put("hl", lang)
                .put("gl", "US");
        JSONObject payload = new JSONObject()
                .put("context", new JSONObject().put("client", client))
                .put("videoId", videoId)
                .put("playlistId", "RDAMVM" + videoId)
                .put("enablePersistentPlaylistPanel", true)
                .put("isAudioOnly", true);
        String body = postJson(NEXT_URL, payload.toString(), WEB_UA, "https://music.youtube.com");
        JSONObject root = new JSONObject(body);
        LinkedHashMap<String, OnlineTrack> found = new LinkedHashMap<>();
        collectRadioItems(root, videoId, found, limit);
        return new ArrayList<>(found.values());
    }

    private static void collectRadioItems(Object node, String skipVideoId, LinkedHashMap<String, OnlineTrack> out, int limit) {
        if (out.size() >= limit || node == null) return;
        if (node instanceof JSONObject obj) {
            JSONObject r = obj.optJSONObject("playlistPanelVideoRenderer");
            if (r != null) {
                String vid = r.optString("videoId", "");
                if (vid.length() == 11 && !vid.equals(skipVideoId) && !out.containsKey(vid)) {
                    String title = readRuns(r.optJSONObject("title"));
                    String artist = readFirstRun(r.optJSONObject("shortBylineText"));
                    int seconds = parseDuration(readRuns(r.optJSONObject("lengthText")));
                    String cover = "";
                    JSONObject th = r.optJSONObject("thumbnail");
                    if (th != null) {
                        JSONArray arr = th.optJSONArray("thumbnails");
                        if (arr != null && arr.length() > 0) {
                            JSONObject last = arr.optJSONObject(arr.length() - 1);
                            if (last != null) cover = upgradeThumbnailUrl(last.optString("url", ""));
                        }
                    }
                    if (!title.isEmpty()) {
                        out.put(vid, new OnlineTrack(OnlineTrack.SOURCE_YOUTUBE, vid, title, artist, "", seconds, cover, null));
                        if (out.size() >= limit) return;
                    }
                }
            }
            JSONArray names = obj.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    collectRadioItems(obj.opt(names.optString(i)), skipVideoId, out, limit);
                    if (out.size() >= limit) return;
                }
            }
        } else if (node instanceof JSONArray arr) {
            for (int i = 0; i < arr.length(); i++) {
                collectRadioItems(arr.opt(i), skipVideoId, out, limit);
                if (out.size() >= limit) return;
            }
        }
    }

    private static String readRuns(JSONObject obj) {
        if (obj == null) return "";
        JSONArray runs = obj.optJSONArray("runs");
        if (runs == null) return obj.optString("simpleText", "").trim();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < runs.length(); i++) {
            JSONObject r = runs.optJSONObject(i);
            if (r != null) sb.append(r.optString("text", ""));
        }
        return sb.toString().trim();
    }

    private static String readFirstRun(JSONObject obj) {
        if (obj == null) return "";
        JSONArray runs = obj.optJSONArray("runs");
        if (runs == null || runs.length() == 0) return obj.optString("simpleText", "").trim();
        JSONObject first = runs.optJSONObject(0);
        return first == null ? "" : first.optString("text", "").trim();
    }

    /**
     * Builds a YouTube Music Speed-Dial style personalized home (up to 3 pages of 9 tiles = 27 tiles,
     * plus extra recommended songs for the list below):
     * - Songs from the user's top listened / local artists (balanced per artist, no random single-track drift)
     * - Albums from those artists mixed into pages 2-3
     * - Circular artist tiles at the very end of the 27-tile grid
     */
    public static ArrayList<OnlineTrack> fetchPersonalizedHome(
            List<String> recentVideoIds,
            List<String> topArtists,
            List<String> localArtists,
            Locale locale,
            int limit) throws IOException, JSONException {
        ArrayList<String> artistSeeds = new ArrayList<>();
        addUniqueArtists(artistSeeds, topArtists, 4);
        addUniqueArtists(artistSeeds, localArtists, 5);

        ArrayList<OnlineTrack> songs = new ArrayList<>();
        ArrayList<OnlineTrack> albums = new ArrayList<>();
        ArrayList<OnlineTrack> artists = new ArrayList<>();

        // 1. Gather top songs, albums, and artist cards from the user's top/local artists
        int artistBudget = Math.min(4, artistSeeds.size());
        for (int i = 0; i < artistBudget; i++) {
            String seed = artistSeeds.get(i);
            try {
                ArrayList<OnlineTrack> allRes = search(seed, FILTER_ALL, locale, 12);
                int addedSongs = 0;
                int addedAlbums = 0;
                for (OnlineTrack t : allRes) {
                    if (t.isArtist() && !t.browseId.isEmpty() && !containsBrowseId(artists, t.browseId) && artists.size() < 4) {
                        artists.add(t);
                    } else if (t.isAlbum() && !t.browseId.isEmpty() && !containsBrowseId(albums, t.browseId) && addedAlbums < 2 && albums.size() < 5) {
                        albums.add(t);
                        addedAlbums++;
                    } else if (t.isSong() && addedSongs < 4 && !looksLikeFullAlbumVideo(t.title)) {
                        songs.add(t);
                        addedSongs++;
                    }
                }
                if (addedSongs < 3) {
                    ArrayList<OnlineTrack> moreSongs = search(seed, FILTER_SONGS, locale, 5);
                    for (OnlineTrack s : moreSongs) {
                        if (s.isSong() && addedSongs < 4 && !looksLikeFullAlbumVideo(s.title)) {
                            songs.add(s);
                            addedSongs++;
                        }
                    }
                }
                if (albums.size() < 5 && addedAlbums == 0) {
                    ArrayList<OnlineTrack> moreAlbums = search(seed, FILTER_ALBUMS, locale, 2);
                    for (OnlineTrack al : moreAlbums) {
                        if (al.isAlbum() && !al.browseId.isEmpty() && !containsBrowseId(albums, al.browseId) && albums.size() < 5) {
                            albums.add(al);
                            break;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        // 2. Supplement songs with radio mix from the most recent YouTube track (if we need more songs)
        if (recentVideoIds != null && !recentVideoIds.isEmpty() && songs.size() < 24) {
            try {
                ArrayList<OnlineTrack> mix = fetchRadioMix(recentVideoIds.get(0), locale, 14);
                songs.addAll(mix);
            } catch (Throwable ignored) {
            }
        }

        // 3. Fallback when zero history & zero local artists exist
        if (songs.isEmpty()) {
            try {
                songs.addAll(search("popular music", FILTER_SONGS, locale, 24));
            } catch (Throwable ignored) {
            }
        }

        ArrayList<OnlineTrack> dedupSongs = deduplicate(songs);

        // 4. Assemble 27-tile Speed Dial:
        //    - First 18..20 slots: songs + albums interleaved gently on pages 2-3
        //    - Last 3..4 slots of the 27-tile grid: artists
        //    - Remaining songs after slot 27: "Recommended for you" list below the grid
        int artistCount = Math.min(4, artists.size());
        int albumCount = Math.min(5, albums.size());
        int gridCapacity = 27;
        int songGridSlots = Math.max(0, gridCapacity - artistCount - albumCount);

        ArrayList<OnlineTrack> grid = new ArrayList<>(gridCapacity);
        int sIdx = 0;
        int alIdx = 0;
        // Page 1 (9 tiles): pure top songs (or 7 songs + 2 albums if fewer songs)
        int page1Songs = Math.min(9, Math.min(songGridSlots, dedupSongs.size()));
        for (int i = 0; i < page1Songs; i++) {
            grid.add(dedupSongs.get(sIdx++));
        }
        // Pages 2-3: mix remaining grid songs and albums, reserving last slots for artists
        while (grid.size() < gridCapacity - artistCount && (sIdx < Math.min(songGridSlots, dedupSongs.size()) || alIdx < albumCount)) {
            for (int k = 0; k < 3 && sIdx < Math.min(songGridSlots, dedupSongs.size()) && grid.size() < gridCapacity - artistCount; k++) {
                grid.add(dedupSongs.get(sIdx++));
            }
            if (alIdx < albumCount && grid.size() < gridCapacity - artistCount) {
                grid.add(albums.get(alIdx++));
            }
        }
        // Fill any leftover pre-artist slots with extra songs
        while (grid.size() < gridCapacity - artistCount && sIdx < dedupSongs.size()) {
            grid.add(dedupSongs.get(sIdx++));
        }
        // End of 27-tile grid: artist tiles
        for (int i = 0; i < artistCount; i++) {
            grid.add(artists.get(i));
        }

        // Append remaining songs below the grid (up to limit)
        ArrayList<OnlineTrack> result = new ArrayList<>(grid);
        while (sIdx < dedupSongs.size() && result.size() < Math.max(limit, grid.size())) {
            result.add(dedupSongs.get(sIdx++));
        }
        return result;
    }

    private static boolean looksLikeFullAlbumVideo(String title) {
        if (title == null) return false;
        String lower = title.toLowerCase(Locale.ROOT);
        return lower.contains("full album") || lower.contains("полный альбом") || lower.contains("повний альбом");
    }

    private static void addUniqueArtists(ArrayList<String> target, List<String> source, int maxTotal) {
        if (source == null) return;
        for (String raw : source) {
            if (target.size() >= maxTotal) return;
            if (raw == null) continue;
            String clean = raw.replace(" - Topic", "").trim();
            if (clean.isEmpty()) continue;
            boolean exists = false;
            for (String e : target) {
                if (e.equalsIgnoreCase(clean)) {
                    exists = true;
                    break;
                }
            }
            if (!exists) target.add(clean);
        }
    }

    /** Fetches quick-pick recommendations seeded by a recent artist or general popular music. */
    public static ArrayList<OnlineTrack> fetchRecommendations(String seedArtist, Locale locale, int limit)
            throws IOException, JSONException {
        List<String> artists = (seedArtist != null && !seedArtist.trim().isEmpty())
                ? java.util.Collections.singletonList(seedArtist.trim())
                : java.util.Collections.emptyList();
        return fetchPersonalizedHome(null, artists, null, locale, limit);
    }

    private static boolean looksLikeCount(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.contains("play") || lower.contains("view") || lower.contains("прослух")
                || lower.contains("відтвор") || lower.contains("перегляд") || lower.contains("просм");
    }

    private static boolean isMediaTypeLabel(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.equals("song") || lower.equals("video") || lower.equals("artist")
                || lower.equals("album") || lower.equals("single") || lower.equals("ep")
                || lower.equals("playlist") || lower.equals("пісня") || lower.equals("відео")
                || lower.equals("виконавець") || lower.equals("альбом") || lower.equals("сингл")
                || lower.equals("песня") || lower.equals("видео") || lower.equals("исполнитель")
                || lower.equals("künstler") || lower.equals("artista") || lower.equals("artiste")
                || lower.equals("wykonawca") || lower.equals("sanatçı");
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

    public static ResolvedStream resolveAudioStreamCached(String videoId) throws IOException, JSONException {
        if (videoId == null || videoId.length() != 11) {
            throw new IOException("Invalid videoId");
        }
        CachedStream cached = STREAM_CACHE.get(videoId);
        if (cached != null && System.currentTimeMillis() < cached.expiresAtMs) {
            return cached.stream;
        }
        return resolveAudioStreamFresh(videoId);
    }

    public static ResolvedStream resolveAudioStreamFresh(String videoId) throws IOException, JSONException {
        STREAM_CACHE.remove(videoId);
        ResolvedStream resolved = resolveAudioStream(videoId, false);
        STREAM_CACHE.put(videoId, new CachedStream(resolved, System.currentTimeMillis() + STREAM_CACHE_TTL_MS));
        return resolved;
    }

    public static ResolvedStream resolveAudioStream(String videoId) throws IOException, JSONException {
        return resolveAudioStream(videoId, false);
    }

    public static ResolvedStream resolveAudioStream(String videoId, boolean preferMp4) throws IOException, JSONException {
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
                ResolvedStream stream = pickBestAudioFormat(response, p.userAgent, preferMp4);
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
        return pickBestAudioFormat(jsonBody, userAgent, false);
    }

    static ResolvedStream pickBestAudioFormat(String jsonBody, String userAgent, boolean preferMp4) throws JSONException {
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
        if (preferMp4) {
            return bestMp4 != null ? bestMp4 : bestWebm;
        }
        // Prefer Opus/WebM for local playback (higher bitrate and decoded reliably by Media3/FFmpeg).
        return bestWebm != null ? bestWebm : bestMp4;
    }

    /**
     * Removes exact duplicate songs (e.g. same song with "Official Audio" / "Official Video" or
     * identical track from YouTube and Telegram) while preserving remixes, covers, live, acoustic,
     * slowed/sped-up, instrumental, and other distinct versions.
     */
    public static ArrayList<OnlineTrack> deduplicate(List<OnlineTrack> input) {
        ArrayList<OnlineTrack> out = new ArrayList<>(input.size());
        for (OnlineTrack candidate : input) {
            if (!candidate.isSong()) {
                boolean seen = false;
                for (OnlineTrack existing : out) {
                    if (existing.kind == candidate.kind && existing.key().equals(candidate.key())) {
                        seen = true;
                        break;
                    }
                }
                if (!seen) out.add(candidate);
                continue;
            }
            boolean duplicate = false;
            for (OnlineTrack existing : out) {
                if (isDuplicateSong(existing, candidate)) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) {
                out.add(candidate);
            }
        }
        return out;
    }

    static boolean isDuplicateSong(OnlineTrack a, OnlineTrack b) {
        if (!a.isSong() || !b.isSong()) return false;
        if (!a.id.isEmpty() && a.id.equals(b.id)) return true;

        String ta = normalizeTitle(a.title);
        String tb = normalizeTitle(b.title);
        if (ta.isEmpty() || !ta.equals(tb)) return false;

        String aa = normalizeArtist(a.artist);
        String ab = normalizeArtist(b.artist);
        if (!aa.isEmpty() && !ab.isEmpty() && !aa.equals(ab) && !aa.contains(ab) && !ab.contains(aa)) {
            return false;
        }
        if (a.seconds > 0 && b.seconds > 0 && Math.abs(a.seconds - b.seconds) > 4) {
            return false;
        }
        return true;
    }

    private static String normalizeTitle(String raw) {
        if (raw == null) return "";
        String cleaned = NOISE_BRACKETS.matcher(raw).replaceAll(" ");
        return NON_ALNUM.matcher(cleaned.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }

    private static String normalizeArtist(String raw) {
        if (raw == null) return "";
        String lower = raw.toLowerCase(Locale.ROOT).replace(" - topic", "").trim();
        return NON_ALNUM.matcher(lower).replaceAll(" ").trim();
    }

    public static String safeFileName(OnlineTrack track, String ext) {
        String artist = track.artist == null ? "" : track.artist.trim();
        String title = track.title == null ? "" : track.title.trim();
        String base = artist.isEmpty() ? title : (artist + " - " + title);
        if (base.isEmpty()) base = track.id.isEmpty() ? "track" : track.id;
        String clean = base.replaceAll("[\\\\/:*?\"<>|\\r\\n]+", " ").replaceAll("\\s+", " ").trim();
        if (clean.length() > 96) clean = clean.substring(0, 96).trim();
        if (clean.isEmpty()) clean = "track";
        return clean + ext;
    }

    public static File findDownloadedFile(Context context, OnlineTrack track) {
        if (track == null || !track.isYouTube()) return null;
        File musicDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "MZGram");
        if (!musicDir.isDirectory()) return null;
        for (String ext : new String[]{".m4a", ".webm"}) {
            File candidate = new File(musicDir, safeFileName(track, ext));
            if (candidate.exists() && candidate.length() > 4096 && candidate.canRead()) {
                return candidate;
            }
        }
        return null;
    }

    public static File prepareShareFile(Context context, OnlineTrack track) throws IOException, JSONException {
        File downloaded = findDownloadedFile(context, track);
        if (downloaded != null) return downloaded;
        File dir = new File(context.getCacheDir(), "mzgram_online_share");
        if (!dir.exists()) dir.mkdirs();
        for (String ext : new String[]{".m4a", ".webm"}) {
            File existing = new File(dir, safeFileName(track, ext));
            if (existing.exists() && existing.length() > 4096) return existing;
        }
        File target = downloadReliableAudio(context, track, dir, true);
        embedOnlineTags(target, track);
        return target;
    }

    /**
     * Downloads audio reliably across client profiles (IOS -> VISIONOS -> cached playback fallback)
     * so HTTP 403 from a single client profile never breaks Forward, Share, or Download.
     */
    private static File downloadReliableAudio(Context context, OnlineTrack track, File dir, boolean preferMp4)
            throws IOException, JSONException {
        String visitor = ensureVisitorData();
        ClientProfile[] profiles = new ClientProfile[]{
                new ClientProfile("IOS", "20.10.4", "5", "Apple", "iPhone16,2", "iPhone", "18.3.2.22D82", 0,
                        "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"),
                new ClientProfile("ANDROID_VR", "1.61.48", "28", "Oculus", "Quest 3", "Android", "12L", 32,
                        "com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"),
                new ClientProfile("VISIONOS", "0.1", "101", "Apple", "RealityDevice14,1", "visionOS", "1.3.21O771", 0, VISIONOS_UA)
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
                        .put("videoId", track.id)
                        .put("contentCheckOk", true)
                        .put("racyCheckOk", true);
                String response = postJson(PLAYER_URL, payload.toString(), p.userAgent, null, p.clientId, p.version, visitor);
                ResolvedStream stream = pickBestAudioFormat(response, p.userAgent, preferMp4);
                if (stream == null) continue;
                File target = new File(dir, safeFileName(track, stream.extension()));
                downloadStreamToFile(stream, target);
                return target;
            } catch (IOException e) {
                lastError = e;
            }
        }
        // Fallback: reuse already-cached playback file if available
        File cached = findCachedFile(context, track.id);
        if (cached != null) {
            String ext = cached.getName().endsWith(".webm") ? ".webm" : ".m4a";
            File copy = new File(dir, safeFileName(track, ext));
            try (InputStream is = new FileInputStream(cached); OutputStream os = new FileOutputStream(copy)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = is.read(buf)) >= 0) os.write(buf, 0, n);
            }
            if (copy.length() > 4096) return copy;
        }
        if (lastError != null) throw lastError;
        throw new IOException("No downloadable audio stream found");
    }

    private static void embedOnlineTags(File target, OnlineTrack track) {
        if (target == null || track == null || !target.getName().toLowerCase(Locale.ROOT).endsWith(".m4a")) return;
        byte[] coverBytes = downloadCoverBytes(track.coverUrl);
        org.mzgram.player.local.AudioTagWriter.writeTags(target, track.title, track.artist, track.album, coverBytes);
    }

    public static byte[] downloadCoverBytes(String coverUrl) {
        if (coverUrl == null || coverUrl.trim().isEmpty()) return null;
        HttpURLConnection conn = null;
        try {
            String url = upgradeThumbnailUrl(coverUrl.trim());
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", WEB_UA);
            if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) return null;
            try (InputStream is = new BufferedInputStream(conn.getInputStream());
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n;
                int total = 0;
                while ((n = is.read(buf)) >= 0) {
                    total += n;
                    if (total > 2 * 1024 * 1024) return null; // safety cap 2MB
                    out.write(buf, 0, n);
                }
                return out.size() > 128 ? out.toByteArray() : null;
            }
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static File downloadToDevice(Context context, OnlineTrack track) throws IOException, JSONException {
        File existing = findDownloadedFile(context, track);
        if (existing != null) return existing;

        File dir = cacheDir(context);
        File temp = downloadReliableAudio(context, track, dir, true);
        String ext = temp.getName().endsWith(".webm") ? ".webm" : ".m4a";
        String displayName = safeFileName(track, ext);
        String mime = ext.equals(".webm") ? "audio/webm" : "audio/mp4";
        embedOnlineTags(temp, track);

        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver cr = context.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Audio.Media.DISPLAY_NAME, displayName);
            values.put(MediaStore.Audio.Media.TITLE, track.title);
            if (!track.artist.isEmpty()) values.put(MediaStore.Audio.Media.ARTIST, track.artist);
            if (!track.album.isEmpty()) values.put(MediaStore.Audio.Media.ALBUM, track.album);
            values.put(MediaStore.Audio.Media.MIME_TYPE, mime);
            values.put(MediaStore.Audio.Media.IS_MUSIC, 1);
            values.put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/MZGram");
            values.put(MediaStore.Audio.Media.IS_PENDING, 1);

            Uri uri = cr.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                temp.delete();
                throw new IOException("Failed to create MediaStore entry");
            }
            try (InputStream is = new FileInputStream(temp);
                 OutputStream os = cr.openOutputStream(uri)) {
                if (os == null) throw new IOException("Cannot open output stream");
                byte[] buf = new byte[16384];
                int n;
                while ((n = is.read(buf)) >= 0) os.write(buf, 0, n);
            } catch (IOException e) {
                cr.delete(uri, null, null);
                temp.delete();
                throw e;
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.Audio.Media.IS_PENDING, 0);
            cr.update(uri, done, null, null);
            temp.delete();
            File pub = new File(new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "MZGram"), displayName);
            return pub;
        } else {
            File musicDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "MZGram");
            if (!musicDir.exists() && !musicDir.mkdirs()) {
                temp.delete();
                throw new IOException("Cannot create Music/MZGram folder");
            }
            File out = new File(musicDir, displayName);
            if (out.exists()) out.delete();
            if (!temp.renameTo(out)) {
                temp.delete();
                throw new IOException("Failed to save audio file");
            }
            MediaScannerConnection.scanFile(context, new String[]{out.getAbsolutePath()}, new String[]{mime}, null);
            return out;
        }
    }

    private static void downloadStreamToFile(ResolvedStream stream, File target) throws IOException {
        File temp = new File(target.getParentFile(), target.getName() + ".part");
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
                    if (code == 416 && offset > 0) break;
                    if (code < 200 || code >= 300) throw new IOException("Audio HTTP " + code);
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
            throw new IOException("Failed to finalize audio file");
        }
    }

    public static File findCachedFile(Context context, String videoId) {
        if (context == null || videoId == null || videoId.length() != 11) return null;
        File dir = new File(context.getCacheDir(), "mzgram_online_music");
        if (!dir.isDirectory()) return null;
        File cachedWebm = new File(dir, videoId + ".webm");
        if (cachedWebm.exists() && cachedWebm.length() > 4096 && cachedWebm.canRead()) {
            return cachedWebm;
        }
        File cachedM4a = new File(dir, videoId + ".m4a");
        if (cachedM4a.exists() && cachedM4a.length() > 4096 && cachedM4a.canRead()) {
            return cachedM4a;
        }
        return null;
    }

    static File getCacheDirectory(Context context) throws IOException {
        return cacheDir(context);
    }

    static void trimCacheDirectory(Context context) {
        try {
            File dir = new File(context.getCacheDir(), "mzgram_online_music");
            if (dir.isDirectory()) trimCache(dir);
        } catch (Throwable ignored) {
        }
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
