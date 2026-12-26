package org.mzgram.player.online;

import org.telegram.messenger.MessageObject;

/** Unified model for an online music search result (YouTube or Telegram). */
public final class OnlineTrack {
    public static final int SOURCE_YOUTUBE = 1;
    public static final int SOURCE_TELEGRAM = 2;

    public final int source;
    public final String id;
    public final String title;
    public final String artist;
    public final String album;
    public final int seconds;
    public final String coverUrl;
    public final MessageObject telegramMessage;

    public OnlineTrack(int source, String id, String title, String artist, String album,
                       int seconds, String coverUrl, MessageObject telegramMessage) {
        this.source = source;
        this.id = id == null ? "" : id;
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

    public String key() {
        return (isYouTube() ? "yt:" : "tg:") + id;
    }
}
