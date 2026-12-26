package org.mzgram.player.online;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.BaseDataSource;
import androidx.media3.datasource.DataSpec;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Progressive HTTP Range streaming DataSource for MZGram online YouTube audio (scheme: mzonline://yt/<videoId>).
 * Plays immediately after the first chunk arrives, supports arbitrary seeking, reuses offline/cached files
 * with zero network traffic, and opportunistically saves sequentially played streams to local cache.
 */
@OptIn(markerClass = UnstableApi.class)
public final class YouTubeStreamDataSource extends BaseDataSource {
    private static final int FIRST_CHUNK_BYTES = 256 * 1024;
    private static final int NEXT_CHUNK_BYTES = 512 * 1024;

    private final Context appContext;

    private Uri uri;
    private String videoId;
    private boolean opened;

    // Local disk playback path (instant offline / cached hit)
    private RandomAccessFile localFile;

    // Progressive HTTP streaming path
    private YouTubeMusicClient.ResolvedStream stream;
    private HttpURLConnection chunkConn;
    private InputStream chunkStream;
    private long currentPos;
    private long totalLength;
    private long bytesRemaining;
    private boolean firstChunkOpened;

    // Opportunistic sequential cache writer (saves complete streams from byte 0..EOF)
    private File cacheTempFile;
    private File cacheFinalFile;
    private FileOutputStream cacheOut;
    private long cacheWritten;

    public YouTubeStreamDataSource(Context context) {
        super(/* isNetwork= */ true);
        this.appContext = context.getApplicationContext();
    }

    @Override
    public long open(DataSpec dataSpec) throws IOException {
        uri = dataSpec.uri;
        videoId = uri == null ? "" : uri.getLastPathSegment();
        if (videoId == null || videoId.length() != 11) {
            throw new IOException("Invalid online audio URI: " + uri);
        }
        transferInitializing(dataSpec);

        // 1. Instant hit if already downloaded to Music/MZGram or cached on disk.
        File existing = YouTubeMusicClient.findCachedFile(appContext, videoId);
        if (existing != null && existing.exists() && existing.length() > 4096 && existing.canRead()) {
            existing.setLastModified(System.currentTimeMillis());
            localFile = new RandomAccessFile(existing, "r");
            long fileLen = localFile.length();
            if (dataSpec.position > fileLen) {
                closeQuietly();
                throw new IOException("Seek past EOF");
            }
            localFile.seek(dataSpec.position);
            bytesRemaining = dataSpec.length == C.LENGTH_UNSET
                    ? (fileLen - dataSpec.position)
                    : Math.min(dataSpec.length, fileLen - dataSpec.position);
            opened = true;
            transferStarted(dataSpec);
            return bytesRemaining;
        }

        // 2. Progressive HTTP Range streaming.
        try {
            stream = YouTubeMusicClient.resolveAudioStreamCached(videoId);
        } catch (Throwable e) {
            throw new IOException("Failed to resolve audio stream", e);
        }

        currentPos = dataSpec.position;
        totalLength = stream.contentLength;
        firstChunkOpened = false;

        // Open the first small chunk immediately so ExoPlayer starts decoding as fast as possible.
        if (!openChunkAt(currentPos, FIRST_CHUNK_BYTES, true)) {
            throw new IOException("Empty audio stream");
        }
        firstChunkOpened = true;

        if (dataSpec.length != C.LENGTH_UNSET) {
            bytesRemaining = dataSpec.length;
        } else if (totalLength > 0) {
            bytesRemaining = Math.max(0L, totalLength - currentPos);
        } else {
            bytesRemaining = C.LENGTH_UNSET;
        }

        // Opportunistically cache to disk when streaming sequentially from byte 0.
        if (dataSpec.position == 0 && dataSpec.length == C.LENGTH_UNSET && totalLength > 0) {
            try {
                File dir = YouTubeMusicClient.getCacheDirectory(appContext);
                cacheFinalFile = new File(dir, videoId + stream.extension());
                cacheTempFile = new File(dir, videoId + ".stream." + System.nanoTime() + ".tmp");
                cacheOut = new FileOutputStream(cacheTempFile);
                cacheWritten = 0L;
            } catch (Throwable ignored) {
                abortCacheWriter();
            }
        }

        opened = true;
        transferStarted(dataSpec);
        return bytesRemaining;
    }

    @Override
    public int read(byte[] buffer, int offset, int readLength) throws IOException {
        if (readLength == 0) {
            return 0;
        }
        if (bytesRemaining == 0) {
            finalizeCacheIfComplete();
            return C.RESULT_END_OF_INPUT;
        }

        int toRead = bytesRemaining == C.LENGTH_UNSET
                ? readLength
                : (int) Math.min(readLength, bytesRemaining);

        if (localFile != null) {
            int n = localFile.read(buffer, offset, toRead);
            if (n < 0) {
                return C.RESULT_END_OF_INPUT;
            }
            if (bytesRemaining != C.LENGTH_UNSET) {
                bytesRemaining -= n;
            }
            bytesTransferred(n);
            return n;
        }

        while (true) {
            if (chunkStream == null) {
                if (totalLength > 0 && currentPos >= totalLength) {
                    finalizeCacheIfComplete();
                    return C.RESULT_END_OF_INPUT;
                }
                int chunkSize = firstChunkOpened ? NEXT_CHUNK_BYTES : FIRST_CHUNK_BYTES;
                firstChunkOpened = true;
                if (!openChunkAt(currentPos, chunkSize, true)) {
                    finalizeCacheIfComplete();
                    return C.RESULT_END_OF_INPUT;
                }
            }

            int n = chunkStream.read(buffer, offset, toRead);
            if (n < 0) {
                closeChunk();
                if (totalLength > 0 && currentPos >= totalLength) {
                    finalizeCacheIfComplete();
                    return C.RESULT_END_OF_INPUT;
                }
                continue;
            }

            if (cacheOut != null) {
                try {
                    cacheOut.write(buffer, offset, n);
                    cacheWritten += n;
                } catch (Throwable ignored) {
                    abortCacheWriter();
                }
            }

            currentPos += n;
            if (bytesRemaining != C.LENGTH_UNSET) {
                bytesRemaining -= n;
            }
            bytesTransferred(n);
            return n;
        }
    }

    private boolean openChunkAt(long start, int chunkBytes, boolean allowRefresh) throws IOException {
        closeChunk();
        if (totalLength > 0 && start >= totalLength) {
            return false;
        }
        long end = totalLength > 0
                ? Math.min(start + chunkBytes - 1L, totalLength - 1L)
                : (start + chunkBytes - 1L);

        HttpURLConnection conn = (HttpURLConnection) new URL(stream.url).openConnection();
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(20000);
        conn.setRequestProperty("User-Agent", stream.userAgent);
        conn.setRequestProperty("Range", "bytes=" + start + "-" + end);

        int code = conn.getResponseCode();
        if ((code == 403 || code == 410) && allowRefresh) {
            conn.disconnect();
            try {
                stream = YouTubeMusicClient.resolveAudioStreamFresh(videoId);
                if (stream.contentLength > 0) {
                    totalLength = stream.contentLength;
                }
            } catch (Throwable e) {
                throw new IOException("Failed to refresh expired stream (HTTP " + code + ")", e);
            }
            return openChunkAt(start, chunkBytes, false);
        }
        if (code == 416) {
            conn.disconnect();
            return false;
        }
        if (code < 200 || code >= 300) {
            conn.disconnect();
            throw new IOException("Stream HTTP " + code);
        }

        if (totalLength <= 0) {
            String cr = conn.getHeaderField("Content-Range");
            if (cr != null && cr.contains("/")) {
                try {
                    totalLength = Long.parseLong(cr.substring(cr.lastIndexOf('/') + 1).trim());
                } catch (NumberFormatException ignored) {
                }
            } else if (code == 200) {
                long cl = conn.getContentLengthLong();
                if (cl > 0) totalLength = cl;
            }
        }

        chunkConn = conn;
        chunkStream = new BufferedInputStream(conn.getInputStream(), 16384);
        return true;
    }

    private void finalizeCacheIfComplete() {
        if (cacheOut == null) return;
        FileOutputStream out = cacheOut;
        File tmp = cacheTempFile;
        File fin = cacheFinalFile;
        long written = cacheWritten;
        cacheOut = null;
        cacheTempFile = null;
        cacheFinalFile = null;
        try {
            out.flush();
            out.close();
            if (tmp != null && fin != null && totalLength > 0 && written >= totalLength) {
                if (fin.exists()) fin.delete();
                if (tmp.renameTo(fin)) {
                    YouTubeMusicClient.trimCacheDirectory(appContext);
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
        if (tmp != null) tmp.delete();
    }

    private void abortCacheWriter() {
        if (cacheOut != null) {
            try {
                cacheOut.close();
            } catch (Throwable ignored) {
            }
            cacheOut = null;
        }
        if (cacheTempFile != null) {
            cacheTempFile.delete();
            cacheTempFile = null;
        }
        cacheFinalFile = null;
        cacheWritten = 0L;
    }

    private void closeChunk() {
        if (chunkStream != null) {
            try {
                chunkStream.close();
            } catch (Throwable ignored) {
            }
            chunkStream = null;
        }
        if (chunkConn != null) {
            chunkConn.disconnect();
            chunkConn = null;
        }
    }

    private void closeQuietly() {
        closeChunk();
        if (localFile != null) {
            try {
                localFile.close();
            } catch (Throwable ignored) {
            }
            localFile = null;
        }
        abortCacheWriter();
    }

    @Override
    public @Nullable Uri getUri() {
        return uri;
    }

    @Override
    public void close() {
        try {
            if (totalLength > 0 && cacheWritten >= totalLength) {
                finalizeCacheIfComplete();
            } else {
                abortCacheWriter();
            }
            closeChunk();
            if (localFile != null) {
                try {
                    localFile.close();
                } catch (Throwable ignored) {
                }
                localFile = null;
            }
        } finally {
            uri = null;
            videoId = null;
            if (opened) {
                opened = false;
                transferEnded();
            }
        }
    }
}
