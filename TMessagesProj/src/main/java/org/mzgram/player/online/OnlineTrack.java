package org.mzgram.player.online;

import org.telegram.messenger.MessageObject;

/** Unified model for an online music search/browse item (Song, Album, or Artist from YouTube or Telegram). */
public final class OnlineTrack {
    public static final int SOURCE_YOUTUBE = 1;
    public static final int SOURCE_TELEGRAM = 2;

    public static final int KIND_SONG = 0;
    public static final int KIND_ALBUM = 1;
    public static final int KIND_ARTIST = 2;

    public final int source;
    public final int kind;
    public final String id;
    public final String browseId;
    public final String title;
    public final String artist;
    public final String album;
    public final int seconds;
    public final String coverUrl;
    public final MessageObject telegramMessage;

    public OnlineTrack(int source, String id, String title, String artist, String album,
                       int seconds, String coverUrl, MessageObject telegramMessage) {
        this(source, KIND_SONG, id, "", title, artist, album, seconds, coverUrl, telegramMessage);
    }

    public OnlineTrack(int source, int kind, String id, String browseId, String title, String artist, String album,
                       int seconds, String coverUrl, MessageObject telegramMessage) {
        this.source = source;
        this.kind = kind;
        this.id = id == null ? "" : id;
        this.browseId = browseId == null ? "" : browseId;
        this.title = title == null ? "" : title;
        this.artist = artist == null ? "" : artist;
        this.album = album == null ? "" : album;
        this.seconds = Math.max(0, seconds);
        this.coverUrl = coverUrl == null ? "" : coverUrl;
        this.telegramMessage = telegramMessage;
    }

    public boolean isYouTube() {
        return source == SOURCE_YOUTUBE;
    }

    public boolean isTelegram() {
        return source == SOURCE_TELEGRAM;
    }

    public boolean isSong() {
        return kind == KIND_SONG;
    }

    public boolean isAlbum() {
        return kind == KIND_ALBUM;
    }

    public boolean isArtist() {
        return kind == KIND_ARTIST;
    }

    public String key() {
        String prefix = isYouTube() ? "yt" : "tg";
        String idPart = !id.isEmpty() ? id : browseId;
        return prefix + ":" + kind + ":" + idPart;
    }
}
