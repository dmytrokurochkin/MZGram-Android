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

/** Parallel async cover-art cache for online music results and high-res player/lockscreen art. */
public final class RemoteArtwork {
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(MAX_BYTES) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value == null || value.isRecycled() ? 64 : Math.max(64, value.getAllocationByteCount());
        }
    };
    private static final Set<String> FAILED = Collections.synchronizedSet(new HashSet<>());

    private RemoteArtwork() {}

    public static void clear() {
        CACHE.evictAll();
        FAILED.clear();
    }

    public static Bitmap getCached(String url) {
        if (url == null || url.isEmpty()) return null;
        Bitmap cached = CACHE.get(url);
        return cached != null && !cached.isRecycled() ? cached : null;
    }

    public static Bitmap loadSync(String url) {
        if (url == null || url.isEmpty()) return null;
        Bitmap cached = CACHE.get(url);
        if (cached != null && !cached.isRecycled()) return cached;
        if (FAILED.contains(url)) return null;
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (conn.getResponseCode() == 200) {
                try (InputStream is = conn.getInputStream()) {
                    Bitmap bmp = BitmapFactory.decodeStream(is);
                    if (bmp != null) {
                        CACHE.put(url, bmp);
                        return bmp;
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        FAILED.add(url);
        return null;
    }

    public static void bind(ImageView target, String url, Runnable showPlaceholder, Consumer<Bitmap> showBitmap) {
        if (target == null) return;
        if (url == null || url.isEmpty()) {
            target.setTag(null);
            showPlaceholder.run();
            return;
        }
        target.setTag(url);
        Bitmap cached = CACHE.get(url);
        if (cached != null && !cached.isRecycled()) {
            showBitmap.accept(cached);
            return;
        }
        showPlaceholder.run();
        if (FAILED.contains(url)) return;
        POOL.execute(() -> {
            if (!url.equals(target.getTag())) return;
            Bitmap bmp = loadSync(url);
            AndroidUtilities.runOnUIThread(() -> {
                if (!url.equals(target.getTag())) return;
                if (bmp != null && !bmp.isRecycled()) {
                    showBitmap.accept(bmp);
                }
            });
        });
    }
}
