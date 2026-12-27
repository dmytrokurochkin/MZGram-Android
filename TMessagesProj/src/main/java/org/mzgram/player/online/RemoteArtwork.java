package org.mzgram.player.online;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import org.telegram.messenger.AndroidUtilities;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Parallel async cover-art cache for online music.
 * Keeps fast 360px thumbnails for scrolling lists/grids separate from full 1080px artwork
 * used by PlayerSheet, hero banners, and the system lockscreen.
 */
public final class RemoteArtwork {
    private static final int THUMB_CACHE_BYTES = 12 * 1024 * 1024;
    private static final int FULL_CACHE_BYTES = 24 * 1024 * 1024;
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);

    private static final LruCache<String, Bitmap> THUMB_CACHE = new LruCache<String, Bitmap>(THUMB_CACHE_BYTES) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value == null || value.isRecycled() ? 64 : Math.max(64, value.getAllocationByteCount());
        }
    };

    private static final LruCache<String, Bitmap> FULL_CACHE = new LruCache<String, Bitmap>(FULL_CACHE_BYTES) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value == null || value.isRecycled() ? 64 : Math.max(64, value.getAllocationByteCount());
        }
    };

    private static final Set<String> FAILED = Collections.synchronizedSet(new HashSet<>());

    private RemoteArtwork() {}

    public static void clear() {
        THUMB_CACHE.evictAll();
        FULL_CACHE.evictAll();
        FAILED.clear();
    }

    public static Bitmap getCached(String url) {
        Bitmap full = getCachedFull(url);
        if (full != null) return full;
        if (url == null || url.isEmpty()) return null;
        String thumbUrl = YouTubeMusicClient.listThumbnailUrl(url);
        Bitmap thumb = THUMB_CACHE.get(thumbUrl);
        return thumb != null && !thumb.isRecycled() ? thumb : null;
    }

    public static Bitmap getCachedFull(String url) {
        if (url == null || url.isEmpty()) return null;
        String fullUrl = YouTubeMusicClient.upgradeThumbnailUrl(url);
        Bitmap cached = FULL_CACHE.get(fullUrl);
        return cached != null && !cached.isRecycled() ? cached : null;
    }

    /** Synchronously loads the full-resolution (1080px) cover bitmap into FULL_CACHE. */
    public static Bitmap loadSync(String url) {
        if (url == null || url.isEmpty()) return null;
        String fullUrl = YouTubeMusicClient.upgradeThumbnailUrl(url);
        Bitmap cached = FULL_CACHE.get(fullUrl);
        if (cached != null && !cached.isRecycled()) return cached;
        Bitmap bmp = downloadBitmap(fullUrl);
        if (bmp != null) {
            FULL_CACHE.put(fullUrl, bmp);
            return bmp;
        }
        // Fallback to raw URL if upgraded URL was unavailable.
        if (!fullUrl.equals(url)) {
            Bitmap fallback = downloadBitmap(url);
            if (fallback != null) {
                FULL_CACHE.put(fullUrl, fallback);
                return fallback;
            }
        }
        return null;
    }

    /** Asynchronously loads full-resolution (1080px) artwork and delivers it on the UI thread. */
    public static void loadFullAsync(String url, Consumer<Bitmap> onLoaded) {
        if (url == null || url.isEmpty() || onLoaded == null) return;
        Bitmap cached = getCachedFull(url);
        if (cached != null) {
            AndroidUtilities.runOnUIThread(() -> onLoaded.accept(cached));
            return;
        }
        POOL.execute(() -> {
            Bitmap bmp = loadSync(url);
            AndroidUtilities.runOnUIThread(() -> onLoaded.accept(bmp));
        });
    }

    /** Pre-warms 360px list/grid thumbnails in the background so quick-picks tiles appear instantly. */
    public static void preloadThumbs(java.util.List<OnlineTrack> tracks, int limit) {
        if (tracks == null || tracks.isEmpty()) return;
        int cap = Math.min(limit, tracks.size());
        for (int i = 0; i < cap; i++) {
            String raw = tracks.get(i).coverUrl;
            if (raw == null || raw.isEmpty()) continue;
            String thumbUrl = YouTubeMusicClient.listThumbnailUrl(raw);
            if (THUMB_CACHE.get(thumbUrl) != null || FAILED.contains(thumbUrl)) continue;
            POOL.execute(() -> loadThumbSync(thumbUrl, raw));
        }
    }

    /** Binds a crisp 360px list/grid thumbnail asynchronously. */
    public static void bind(ImageView target, String url, Runnable showPlaceholder, Consumer<Bitmap> showBitmap) {
        bindInternal(target, url, false, showPlaceholder, showBitmap);
    }

    /** Binds a full-resolution (1080px) hero banner / album cover asynchronously. */
    public static void bindHero(ImageView target, String url, Runnable showPlaceholder, Consumer<Bitmap> showBitmap) {
        bindInternal(target, url, true, showPlaceholder, showBitmap);
    }

    private static void bindInternal(ImageView target, String url, boolean fullRes,
                                     Runnable showPlaceholder, Consumer<Bitmap> showBitmap) {
        if (target == null) return;
        if (url == null || url.isEmpty()) {
            target.setTag(null);
            showPlaceholder.run();
            return;
        }
        String fetchUrl = fullRes
                ? YouTubeMusicClient.upgradeThumbnailUrl(url)
                : YouTubeMusicClient.listThumbnailUrl(url);
        target.setTag(fetchUrl);
        LruCache<String, Bitmap> cache = fullRes ? FULL_CACHE : THUMB_CACHE;
        Bitmap cached = cache.get(fetchUrl);
        if (cached == null && !fullRes) {
            cached = FULL_CACHE.get(YouTubeMusicClient.upgradeThumbnailUrl(url));
        }
        if (cached != null && !cached.isRecycled()) {
            showBitmap.accept(cached);
            return;
        }
        showPlaceholder.run();
        if (FAILED.contains(fetchUrl)) return;
        POOL.execute(() -> {
            if (!fetchUrl.equals(target.getTag())) return;
            Bitmap bmp = fullRes ? loadSync(url) : loadThumbSync(fetchUrl, url);
            AndroidUtilities.runOnUIThread(() -> {
                if (!fetchUrl.equals(target.getTag())) return;
                if (bmp != null && !bmp.isRecycled()) {
                    showBitmap.accept(bmp);
                }
            });
        });
    }

    private static Bitmap loadThumbSync(String thumbUrl, String rawUrl) {
        Bitmap cached = THUMB_CACHE.get(thumbUrl);
        if (cached != null && !cached.isRecycled()) return cached;
        Bitmap bmp = downloadBitmap(thumbUrl);
        if (bmp != null) {
            THUMB_CACHE.put(thumbUrl, bmp);
            return bmp;
        }
        if (!thumbUrl.equals(rawUrl)) {
            Bitmap fallback = downloadBitmap(rawUrl);
            if (fallback != null) {
                THUMB_CACHE.put(thumbUrl, fallback);
                return fallback;
            }
        }
        return null;
    }

    private static Bitmap downloadBitmap(String url) {
        if (url == null || url.isEmpty() || FAILED.contains(url)) return null;
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (conn.getResponseCode() == 200) {
                try (InputStream is = conn.getInputStream()) {
                    Bitmap bmp = BitmapFactory.decodeStream(is);
                    if (bmp != null) return bmp;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        FAILED.add(url);
        return null;
    }
}
