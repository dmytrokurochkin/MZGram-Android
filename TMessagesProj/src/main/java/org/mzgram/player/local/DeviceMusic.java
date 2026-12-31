package org.mzgram.player.local;

import android.Manifest;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.Build;
import android.provider.MediaStore;
import android.provider.MediaStore.Audio.Media;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public final class DeviceMusic {
    private static volatile MusicLibrary cachedLibrary;

    private DeviceMusic() {}

    static MusicLibrary getCached() {
        return cachedLibrary;
    }

    static void invalidateCache() {
        cachedLibrary = null;
    }

    static String permission() {
        return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    static boolean allowed(Context context) {
        return context.checkSelfPermission(permission()) == PackageManager.PERMISSION_GRANTED;
    }

    private static String tag(String value) {
        if (value == null) return "";
        String t = value.trim();
        if (t.isEmpty() || "<unknown>".equalsIgnoreCase(t) || MediaStore.UNKNOWN_STRING.equalsIgnoreCase(t)
                || "unknown".equalsIgnoreCase(t) || "unknown artist".equalsIgnoreCase(t)) {
            return "";
        }
        return t;
    }

    /**
     * Extracts [title, artist] when MediaStore lacks an artist tag (common for bot-downloaded tracks
     * whose filename or title is "Artist - Title.mp3").
     */
    static String[] resolveTitleArtist(String rawTitle, String rawArtist, String displayName, String fileName) {
        String title = tag(rawTitle);
        String artist = tag(rawArtist);
        if (!artist.isEmpty()) {
            if (title.isEmpty()) title = stripExtension(firstNonEmpty(displayName, fileName));
            return new String[]{title, artist};
        }
        String candidate = firstNonEmpty(title, stripExtension(displayName), stripExtension(fileName));
        String[] split = splitArtistTitle(candidate);
        if (split != null) {
            return new String[]{split[1], split[0]};
        }
        String fileCandidate = stripExtension(firstNonEmpty(displayName, fileName));
        if (!fileCandidate.equals(candidate)) {
            split = splitArtistTitle(fileCandidate);
            if (split != null) {
                return new String[]{split[1], split[0]};
            }
        }
        return new String[]{candidate, ""};
    }

    private static String[] splitArtistTitle(String text) {
        if (text == null) return null;
        String clean = text.trim().replaceFirst("^\\d{1,3}[\\.\\)\\s]+(?=[\\p{L}])", "");
        String[] seps = new String[]{" - ", " – ", " — "};
        for (String sep : seps) {
            int idx = clean.indexOf(sep);
            if (idx > 0 && idx + sep.length() < clean.length()) {
                String left = clean.substring(0, idx).trim();
                String right = clean.substring(idx + sep.length()).trim();
                if (!left.isEmpty() && !right.isEmpty() && !left.matches("^\\d+$")) {
                    return new String[]{left, right};
                }
            }
        }
        return null;
    }

    private static String stripExtension(String name) {
        if (name == null) return "";
        String t = name.trim();
        int dot = t.lastIndexOf('.');
        if (dot > 0 && t.length() - dot <= 5) {
            return t.substring(0, dot).trim();
        }
        return t;
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return "";
    }

    private static String readArtistFromFile(String path) {
        if (path == null || path.isEmpty()) return "";
        android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
        try {
            mmr.setDataSource(path);
            String a = tag(mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST));
            if (a.isEmpty()) {
                a = tag(mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST));
            }
            return a;
        } catch (Throwable ignored) {
            return "";
        } finally {
            try {
                mmr.release();
            } catch (Throwable ignored) {
            }
        }
    }

    // Only indexed music. Do not scan app storage or include voice messages, alarms and ringtones.
    static MusicLibrary read(ContentResolver resolver) {
        String[] columns = {
                Media._ID, Media.DATA, Media.TITLE, Media.ARTIST, Media.ALBUM,
                Media.ALBUM_ID, Media.MIME_TYPE, Media.DURATION, Media.DATE_ADDED,
                Media.SIZE, Media.DISPLAY_NAME, Media.TRACK
        };
        String where = Media.IS_MUSIC + " != 0 AND " + Media.IS_RINGTONE + " = 0 AND "
                + Media.IS_NOTIFICATION + " = 0 AND " + Media.IS_ALARM + " = 0";
        ArrayList<MusicLibrary.Track> tracks = new ArrayList<>();
        try (Cursor cursor = resolver.query(Media.EXTERNAL_CONTENT_URI, columns, where, null, null)) {
            if (cursor == null) throw new IllegalStateException("MediaStore unavailable");
            while (cursor.moveToNext()) {
                String path = cursor.getString(1);
                if (path == null || path.isEmpty()) continue;
                File file = new File(path);
                File parent = file.getParentFile();
                String folderPath = parent == null ? "" : parent.getAbsolutePath();
                String folderName = parent == null || parent.getName().isEmpty() ? folderPath : parent.getName();
                String displayName = tag(cursor.getString(10));
                String[] resolved = resolveTitleArtist(cursor.getString(2), cursor.getString(3), displayName, file.getName());
                String title = resolved[0];
                String artist = resolved[1];
                if (title.isEmpty()) title = file.getName();
                String mime = tag(cursor.getString(6));
                int rawTrack = cursor.getInt(11);
                int trackNumber = rawTrack > 0 ? rawTrack % 1000 : 0;
                tracks.add(new MusicLibrary.Track(
                        cursor.getLong(0),
                        cursor.getLong(5),
                        path,
                        title,
                        artist,
                        tag(cursor.getString(4)),
                        folderPath,
                        folderName,
                        mime.isEmpty() ? "audio/mpeg" : mime,
                        Math.max(0, (int) (cursor.getLong(7) / 1000)),
                        cursor.getLong(8),
                        cursor.getLong(9),
                        trackNumber
                ));
            }
        }
        MusicLibrary lib = new MusicLibrary(tracks);
        cachedLibrary = lib;
        return lib;
    }

    /** The player expects message objects. They stay in memory and have no server document. */
    private static final class LocalSong extends MessageObject {
        final String coverUrl;
        final String onlineVideoId;

        LocalSong(int account, MusicLibrary.Track track) {
            this(account, track, "", "");
        }

        LocalSong(int account, MusicLibrary.Track track, String coverUrl, String onlineVideoId) {
            super(account, message(account, track), false, false);
            this.coverUrl = coverUrl == null ? "" : coverUrl;
            this.onlineVideoId = onlineVideoId == null ? "" : onlineVideoId;
            boolean hasPath = track.path != null && !track.path.isEmpty();
            mediaExists = true;
            attachPathExists = hasPath;
        }
    }

    public static boolean isLocal(MessageObject song) {
        return song instanceof LocalSong;
    }

    public static String onlineCoverUrl(MessageObject song) {
        return song instanceof LocalSong local ? local.coverUrl : "";
    }

    public static String onlineVideoId(MessageObject song) {
        return song instanceof LocalSong local ? local.onlineVideoId : "";
    }

    public static boolean isOnlineYouTube(MessageObject song) {
        return song instanceof LocalSong local && !local.onlineVideoId.isEmpty();
    }

    public static MessageObject onlineSong(int account, org.mzgram.player.online.OnlineTrack track, File cachedFile) {
        return onlineStreamSong(account, track, cachedFile);
    }

    /**
     * Creates a playable MessageObject for an online YouTube track immediately without waiting for download.
     * When optionalLocalFile is null, MediaController streams progressively via mzonline://yt/<videoId>.
     */
    public static MessageObject onlineStreamSong(int account, org.mzgram.player.online.OnlineTrack track, File optionalLocalFile) {
        boolean hasLocal = optionalLocalFile != null && optionalLocalFile.exists() && optionalLocalFile.length() > 4096;
        boolean isWebm = !hasLocal || optionalLocalFile.getName().endsWith(".webm");
        String ext = isWebm ? ".webm" : ".m4a";
        String mime = isWebm ? "audio/webm" : "audio/mp4";
        String cleanFileName = org.mzgram.player.online.YouTubeMusicClient.safeFileName(track, ext);
        String localPath = hasLocal ? optionalLocalFile.getAbsolutePath() : "";
        String parentPath = hasLocal && optionalLocalFile.getParent() != null ? optionalLocalFile.getParent() : "";
        long fileSize = hasLocal ? optionalLocalFile.length() : 0L;
        MusicLibrary.Track local = new MusicLibrary.Track(
                track.id.hashCode() & 0x7fffffffL,
                0L,
                localPath,
                track.title,
                track.artist,
                track.album,
                parentPath,
                "",
                mime,
                track.seconds,
                System.currentTimeMillis() / 1000L,
                fileSize,
                0
        );
        String fullCoverUrl = org.mzgram.player.online.YouTubeMusicClient.upgradeThumbnailUrl(track.coverUrl);
        LocalSong song = new LocalSong(account, local, fullCoverUrl, track.isYouTube() ? track.id : "");
        android.graphics.Bitmap cachedFull = org.mzgram.player.online.RemoteArtwork.getCachedFull(fullCoverUrl);
        if (cachedFull != null && !cachedFull.isRecycled()) {
            song.audioCover = cachedFull;
        }
        if (song.getDocument() != null) {
            for (TLRPC.DocumentAttribute attr : song.getDocument().attributes) {
                if (attr instanceof TLRPC.TL_documentAttributeFilename) {
                    attr.file_name = cleanFileName;
                }
            }
        }
        return song;
    }

    static MessageObject song(int account, MusicLibrary.Track track) {
        if (track.isOnline()) {
            return onlineStreamSong(account, track.toOnlineTrack(), null);
        }
        return new LocalSong(account, track);
    }

    static ArrayList<MessageObject> queue(int account, List<MusicLibrary.Track> tracks) {
        ArrayList<MessageObject> result = new ArrayList<>(tracks.size());
        for (MusicLibrary.Track track : tracks) {
            result.add(song(account, track));
        }
        return result;
    }

    private static TLRPC.Message message(int account, MusicLibrary.Track track) {
        TLRPC.TL_message message = new TLRPC.TL_message();
        message.out = true;
        message.id = Integer.MIN_VALUE | (int) track.id;
        message.peer_id = new TLRPC.TL_peerUser();
        message.from_id = new TLRPC.TL_peerUser();
        message.peer_id.user_id = message.from_id.user_id = UserConfig.getInstance(account).getClientUserId();
        message.date = (int) track.added;
        message.message = "";
        message.attachPath = track.path;
        message.media = new TLRPC.TL_messageMediaDocument();
        message.media.flags |= 3;
        message.flags |= TLRPC.MESSAGE_FLAG_HAS_MEDIA | TLRPC.MESSAGE_FLAG_HAS_FROM_ID;
        TLRPC.Document doc = message.media.document = new TLRPC.TL_document();
        // Keep unique document id per local track so AudioFileCover caches covers independently.
        doc.id = track.id != 0 ? track.id : track.path.hashCode();
        doc.file_reference = new byte[0];
        doc.date = message.date;
        doc.mime_type = track.mime;
        doc.size = track.size;
        TLRPC.TL_documentAttributeAudio audio = new TLRPC.TL_documentAttributeAudio();
        audio.duration = track.seconds;
        audio.title = track.title;
        audio.performer = track.artist;
        audio.flags = 3;
        doc.attributes.add(audio);
        TLRPC.TL_documentAttributeFilename name = new TLRPC.TL_documentAttributeFilename();
        name.file_name = new File(track.path).getName();
        doc.attributes.add(name);
        return message;
    }
}
