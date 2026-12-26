package org.mzgram.player.local;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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
 * never mix covers across tracks sharing a folder/albumId and never block playback queues.
 */
final class LocalArtwork {
    private static final Uri ALBUM_ART_URI = Uri.parse("content://media/external/audio/albumart");
    private static final int MAX_BYTES = 14 * 1024 * 1024;

    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);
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
            Bitmap loaded = decode(appContext.getContentResolver(), track, sizePx);
            if (loaded != null) {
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

    private static Bitmap decode(ContentResolver resolver, MusicLibrary.Track track, int sizePx) {
        // 1. Read embedded per-track cover directly from the audio file first so tracks in the same
        //    MediaStore album/folder never overwrite each other's artwork.
        try {
            File file = new File(track.path);
            if (file.exists() && file.length() > 0) {
                AudioInfo info = AudioInfo.getAudioInfo(file);
                if (info != null) {
                    Bitmap cover = sizePx >= 240 ? info.getCover() : info.getSmallCover();
                    if (cover == null) cover = info.getCover();
                    if (cover != null) return scaleDown(cover, sizePx);
                }
            }
        } catch (Throwable ignored) {
        }
        // 2. Fallback to per-track MediaStore thumbnail (API 29+).
        if (Build.VERSION.SDK_INT >= 29 && track.id > 0) {
            try {
                Uri uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, track.id);
                Bitmap thumb = resolver.loadThumbnail(uri, new Size(sizePx, sizePx), null);
                if (thumb != null && thumb.getWidth() > 0 && thumb.getHeight() > 0) {
                    return thumb;
                }
            } catch (Throwable ignored) {
            }
        }
        // 3. Last-resort fallback to MediaStore album art when the track itself has no embedded cover.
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
        return null;
    }

    private static Bitmap scaleDown(Bitmap src, int maxPx) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= maxPx && h <= maxPx) return src;
        float ratio = Math.min((float) maxPx / w, (float) maxPx / h);
        int nw = Math.max(1, Math.round(w * ratio));
        int nh = Math.max(1, Math.round(h * ratio));
        Bitmap scaled = Bitmap.createScaledBitmap(src, nw, nh, true);
        if (scaled != src) src.recycle();
        return scaled;
    }
}
