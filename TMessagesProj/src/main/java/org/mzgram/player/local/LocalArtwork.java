package org.mzgram.player.local;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.audioinfo.AudioInfo;

import java.io.File;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Per-track async album-art cache on its own worker pool so large libraries (700+ tracks)
 * load fast across all formats (MP3, M4A, FLAC, OGG, Opus) without mixing covers across a folder.
 */
final class LocalArtwork {
    private static final Uri ALBUM_ART_URI = Uri.parse("content://media/external/audio/albumart");
    private static final int MAX_BYTES = 16 * 1024 * 1024;

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(MAX_BYTES) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value == null || value.isRecycled() ? 64 : Math.max(64, value.getAllocationByteCount());
        }
    };
    private static final Set<String> MISSING = Collections.synchronizedSet(new HashSet<>());

    private LocalArtwork() {}

    static void clear() {
        CACHE.evictAll();
        MISSING.clear();
    }

    static String keyFor(MusicLibrary.Track track, int sizePx) {
        if (track == null) return "";
        // Always key per track (never by shared albumId) so tracks in the same folder keep their own art.
        return "t:" + track.id + ":" + track.path.hashCode() + ":" + sizePx;
    }

    static void bind(ImageView target, MusicLibrary.Track track, int sizePx,
                     Runnable showPlaceholder, Consumer<Bitmap> showBitmap) {
        if (target == null) return;
        if (track == null) {
            target.setTag(null);
            showPlaceholder.run();
            return;
        }
        String key = keyFor(track, sizePx);
        target.setTag(key);
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            showBitmap.accept(cached);
            return;
        }
        showPlaceholder.run();
        if (MISSING.contains(key)) {
            return;
        }
        Context appContext = target.getContext().getApplicationContext();
        POOL.execute(() -> {
            if (!key.equals(target.getTag())) return;
            Bitmap loaded = decode(appContext, track, sizePx);
            if (loaded != null && !loaded.isRecycled()) {
                CACHE.put(key, loaded);
            } else {
                MISSING.add(key);
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (!key.equals(target.getTag())) return;
                if (loaded != null && !loaded.isRecycled()) {
                    showBitmap.accept(loaded);
                }
            });
        });
    }

    private static Bitmap decode(Context context, MusicLibrary.Track track, int sizePx) {
        ContentResolver resolver = context.getContentResolver();
        Uri contentUri = track.id > 0
                ? ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, track.id)
                : null;

        // 1. Native MediaMetadataRetriever via content:// URI (works on all formats: MP3, M4A, FLAC, OGG, Opus
        //    and respects Scoped Storage while remaining strictly per-track).
        Bitmap mmrBmp = decodeViaRetriever(context, contentUri, track.path, sizePx);
        if (mmrBmp != null) return mmrBmp;

        // 2. Fallback to Telegram's AudioInfo tag reader for non-standard ID3v2 / MP4 tags.
        try {
            File file = new File(track.path);
            if (file.exists() && file.length() > 0 && file.canRead()) {
                AudioInfo info = AudioInfo.getAudioInfo(file);
                if (info != null) {
                    Bitmap cover = sizePx >= 240 ? info.getCover() : info.getSmallCover();
                    if (cover == null) cover = info.getCover();
                    if (cover != null && !cover.isRecycled()) {
                        return scaleDown(cover, sizePx);
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        // 3. Fallback to per-track MediaStore thumbnail (API 29+).
        if (Build.VERSION.SDK_INT >= 29 && contentUri != null) {
            try {
                Bitmap thumb = resolver.loadThumbnail(contentUri, new Size(sizePx, sizePx), null);
                if (thumb != null && thumb.getWidth() > 0 && thumb.getHeight() > 0) {
                    return thumb;
                }
            } catch (Throwable ignored) {
            }
        }

        // 4. Last-resort fallback to MediaStore album art when the track itself has no embedded picture.
        if (track.albumId > 0) {
            try (InputStream is = resolver.openInputStream(ContentUris.withAppendedId(ALBUM_ART_URI, track.albumId))) {
                if (is != null) {
                    Bitmap bmp = BitmapFactory.decodeStream(is);
                    if (bmp != null) {
                        return scaleDown(bmp, sizePx);
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        // 5. Persistent on-device repaired cover cache (survives restarts even under Scoped Storage).
        File diskCover = repairedCoverFile(context, track);
        if (diskCover != null && diskCover.exists() && diskCover.length() > 128) {
            try {
                byte[] bytes = readFileBytes(diskCover);
                Bitmap bmp = decodeSampledBytes(bytes, sizePx);
                if (bmp != null) return bmp;
            } catch (Throwable ignored) {
            }
        }

        // 6. Online cover repair for tagless/bot-downloaded tracks (only if user already consented to online lookups).
        if (canFetchOnlineCovers(context) && track.title != null && !track.title.trim().isEmpty()) {
            byte[] fetched = fetchAndPersistOnlineCover(context, track, diskCover);
            if (fetched != null) {
                return decodeSampledBytes(fetched, sizePx);
            }
        }
        return null;
    }

    private static boolean canFetchOnlineCovers(Context context) {
        try {
            if (new org.mzgram.player.online.OnlineMusicPreferences(context).isYouTubeConsented()) {
                return true;
            }
            return org.mzgram.appearance.AppearanceConfig.lrclibAllowed.Bool();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static File repairedCoverFile(Context context, MusicLibrary.Track track) {
        if (context == null || track == null || track.path == null || track.path.isEmpty()) return null;
        File dir = new File(context.getFilesDir(), "mzgram_local_covers");
        if (!dir.exists()) dir.mkdirs();
        String key = Integer.toHexString(track.path.hashCode()) + "_" + track.id;
        return new File(dir, key + ".jpg");
    }

    private static byte[] fetchAndPersistOnlineCover(Context context, MusicLibrary.Track track, File diskCover) {
        try {
            String query = (track.artist != null && !track.artist.isEmpty() ? (track.artist + " " + track.title) : track.title).trim();
            if (query.length() < 2) return null;
            String coverUrl = lookupItunesCoverUrl(query);
            if (coverUrl.isEmpty() && new org.mzgram.player.online.OnlineMusicPreferences(context).isYouTubeConsented()) {
                java.util.ArrayList<org.mzgram.player.online.OnlineTrack> hits =
                        org.mzgram.player.online.YouTubeMusicClient.search(query, org.mzgram.player.online.YouTubeMusicClient.FILTER_SONGS, java.util.Locale.getDefault(), 1);
                if (!hits.isEmpty() && !hits.get(0).coverUrl.isEmpty()) {
                    coverUrl = hits.get(0).coverUrl;
                }
            }
            if (coverUrl.isEmpty()) return null;
            byte[] bytes = org.mzgram.player.online.YouTubeMusicClient.downloadCoverBytes(coverUrl);
            if (bytes == null || bytes.length < 128) return null;

            // Persist to permanent local cache atomically
            if (diskCover != null) {
                File tmp = new File(diskCover.getParentFile(), "." + diskCover.getName() + ".tmp");
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(tmp)) {
                    fos.write(bytes);
                }
                if (!tmp.renameTo(diskCover)) {
                    tmp.delete();
                }
            }
            // Also embed directly into the audio file when writable so the file itself becomes clean & complete
            File audioFile = new File(track.path);
            if (audioFile.canWrite()) {
                boolean embedded = AudioTagWriter.writeTags(audioFile, track.title, track.artist, track.album, bytes);
                if (embedded) {
                    android.media.MediaScannerConnection.scanFile(context, new String[]{audioFile.getAbsolutePath()}, null, null);
                }
            }
            return bytes;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String lookupItunesCoverUrl(String query) {
        java.net.HttpURLConnection conn = null;
        try {
            String encoded = java.net.URLEncoder.encode(query, "UTF-8");
            java.net.URL url = new java.net.URL("https://itunes.apple.com/search?media=music&entity=song&limit=1&term=" + encoded);
            conn = (java.net.HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            if (conn.getResponseCode() != 200) return "";
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            try (InputStream is = conn.getInputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) >= 0) out.write(buf, 0, n);
            }
            org.json.JSONObject root = new org.json.JSONObject(out.toString("UTF-8"));
            org.json.JSONArray results = root.optJSONArray("results");
            if (results != null && results.length() > 0) {
                String art = results.getJSONObject(0).optString("artworkUrl100", "");
                if (!art.isEmpty()) {
                    return art.replace("100x100bb", "600x600bb");
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return "";
    }

    private static byte[] readFileBytes(File file) throws java.io.IOException {
        try (java.io.FileInputStream fis = new java.io.FileInputStream(file);
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream((int) Math.min(file.length(), 2 * 1024 * 1024))) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) >= 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static Bitmap decodeViaRetriever(Context context, Uri contentUri, String path, int sizePx) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            boolean opened = false;
            if (contentUri != null) {
                try {
                    mmr.setDataSource(context, contentUri);
                    opened = true;
                } catch (Throwable ignored) {
                }
            }
            if (!opened && path != null && !path.isEmpty()) {
                mmr.setDataSource(path);
            }
            byte[] art = mmr.getEmbeddedPicture();
            if (art == null || art.length == 0) return null;
            return decodeSampledBytes(art, sizePx);
        } catch (Throwable ignored) {
            return null;
        } finally {
            try {
                mmr.release();
            } catch (Throwable ignored) {
            }
        }
    }

    private static Bitmap decodeSampledBytes(byte[] data, int maxPx) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

        int sample = 1;
        int longest = Math.max(bounds.outWidth, bounds.outHeight);
        while (longest / (sample * 2) >= maxPx) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
        if (bmp == null) return null;
        return scaleDown(bmp, maxPx);
    }

    private static Bitmap scaleDown(Bitmap src, int maxPx) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= maxPx && h <= maxPx) return src;
        float ratio = Math.min((float) maxPx / w, (float) maxPx / h);
        int nw = Math.max(1, Math.round(w * ratio));
        int nh = Math.max(1, Math.round(h * ratio));
        return Bitmap.createScaledBitmap(src, nw, nh, true);
    }
}
