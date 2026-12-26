package org.mzgram.player.online;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class YouTubeMusicClientTest {

    @Test
    public void parsesDurationFormats() {
        assertEquals(215, YouTubeMusicClient.parseDuration("3:35"));
        assertEquals(3665, YouTubeMusicClient.parseDuration("1:01:05"));
        assertEquals(0, YouTubeMusicClient.parseDuration("invalid"));
    }

    @Test
    public void upgradesGoogleThumbnailResolution() {
        assertEquals(
                "https://lh3.googleusercontent.com/abc=w256-h256-l90-rj",
                YouTubeMusicClient.upgradeThumbnailUrl("https://lh3.googleusercontent.com/abc=w60-h60-l90-rj")
        );
        assertEquals(
                "https://i.ytimg.com/vi/khnokW3Mw24/hqdefault.jpg",
                YouTubeMusicClient.upgradeThumbnailUrl("https://i.ytimg.com/vi/khnokW3Mw24/hqdefault.jpg")
        );
    }

    @Test
    public void resolvesStreamExtensionsAndTrackKeys() {
        YouTubeMusicClient.ResolvedStream mp4 = new YouTubeMusicClient.ResolvedStream("https://example.com/a", "audio/mp4", "UA", 128000);
        YouTubeMusicClient.ResolvedStream webm = new YouTubeMusicClient.ResolvedStream("https://example.com/b", "audio/webm", "UA", 160000);
        assertEquals(".m4a", mp4.extension());
        assertEquals(".webm", webm.extension());

        OnlineTrack yt = new OnlineTrack(OnlineTrack.SOURCE_YOUTUBE, "khnokW3Mw24", "Instant Crush", "Daft Punk", "RAM", 338, "", null);
        OnlineTrack tg = new OnlineTrack(OnlineTrack.SOURCE_TELEGRAM, "123_45", "Demo", "Artist", "Chat", 120, "", null);
        assertTrue(yt.isYouTube());
        assertFalse(yt.isTelegram());
        assertEquals("yt:khnokW3Mw24", yt.key());
        assertTrue(tg.isTelegram());
        assertEquals("tg:123_45", tg.key());
    }
}
