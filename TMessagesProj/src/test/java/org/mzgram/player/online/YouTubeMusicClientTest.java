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
                "https://lh3.googleusercontent.com/abc=w1080-h1080-l90-rj",
                YouTubeMusicClient.upgradeThumbnailUrl("https://lh3.googleusercontent.com/abc=w60-h60-l90-rj")
        );
        assertEquals(
                "https://yt3.googleusercontent.com/xyz=w1080-h1080-l90-rj",
                YouTubeMusicClient.upgradeThumbnailUrl("https://yt3.googleusercontent.com/xyz=w120-h120-l90-rj")
        );
        assertEquals(
                "https://yt3.googleusercontent.com/xyz=s1080",
                YouTubeMusicClient.upgradeThumbnailUrl("https://yt3.googleusercontent.com/xyz=s576")
        );
        // Preserve wide artist banners without squishing aspect ratio
        assertEquals(
                "https://lh3.googleusercontent.com/banner=w1080-h450-p-l90-rj",
                YouTubeMusicClient.upgradeThumbnailUrl("https://lh3.googleusercontent.com/banner=w1080-h450-p-l90-rj")
        );
        assertEquals(
                "https://yt3.googleusercontent.com/xyz=w360-h360-l90-rj",
                YouTubeMusicClient.listThumbnailUrl("https://yt3.googleusercontent.com/xyz=w1080-h1080-l90-rj")
        );
        assertEquals(
                "https://i.ytimg.com/vi/khnokW3Mw24/hqdefault.jpg",
                YouTubeMusicClient.upgradeThumbnailUrl("https://i.ytimg.com/vi/khnokW3Mw24/mqdefault.jpg")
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
        assertEquals("yt:0:khnokW3Mw24", yt.key());
        assertTrue(tg.isTelegram());
        assertEquals("tg:0:123_45", tg.key());
    }

    @Test
    public void deduplicatesExactCopiesWhileKeepingRemixesAndCovers() {
        OnlineTrack orig = new OnlineTrack(OnlineTrack.SOURCE_YOUTUBE, "aaaaaaaaaaa", "Beat It", "Michael Jackson", "Thriller", 258, "", null);
        OnlineTrack copy = new OnlineTrack(OnlineTrack.SOURCE_YOUTUBE, "bbbbbbbbbbb", "Beat It (Official Audio)", "Michael Jackson - Topic", "", 259, "", null);
        OnlineTrack remix = new OnlineTrack(OnlineTrack.SOURCE_YOUTUBE, "ccccccccccc", "Beat It (Remix)", "Michael Jackson", "", 258, "", null);
        OnlineTrack cover = new OnlineTrack(OnlineTrack.SOURCE_YOUTUBE, "ddddddddddd", "Beat It (Acoustic Cover)", "Michael Jackson", "", 258, "", null);
        OnlineTrack live = new OnlineTrack(OnlineTrack.SOURCE_YOUTUBE, "eeeeeeeeeee", "Beat It (Live)", "Michael Jackson", "", 260, "", null);

        java.util.ArrayList<OnlineTrack> result = YouTubeMusicClient.deduplicate(
                java.util.Arrays.asList(orig, copy, remix, cover, live));
        assertEquals(4, result.size());
        assertEquals("aaaaaaaaaaa", result.get(0).id);
        assertEquals("ccccccccccc", result.get(1).id);
        assertEquals("ddddddddddd", result.get(2).id);
        assertEquals("eeeeeeeeeee", result.get(3).id);
    }

    @Test
    public void parsesTopResultSongCardShelf() throws Exception {
        String json = "{"
                + "\"contents\":{\"musicCardShelfRenderer\":{"
                + "\"title\":{\"runs\":[{\"text\":\"Nettie\",\"navigationEndpoint\":{\"watchEndpoint\":{\"videoId\":\"abcdefghijk\"}}}]},"
                + "\"subtitle\":{\"runs\":[{\"text\":\"Song\"},{\"text\":\" • \"},{\"text\":\"Type O Negative\",\"navigationEndpoint\":{\"browseEndpoint\":{\"browseId\":\"UC123456\"}}},{\"text\":\" • \"},{\"text\":\"4:46\"}]},"
                + "\"onTap\":{\"watchEndpoint\":{\"videoId\":\"abcdefghijk\"}}"
                + "}}}";
        java.util.ArrayList<OnlineTrack> parsed = YouTubeMusicClient.parseSearchResponse(json, YouTubeMusicClient.FILTER_ALL, 10);
        assertEquals(1, parsed.size());
        assertTrue(parsed.get(0).isSong());
        assertEquals("abcdefghijk", parsed.get(0).id);
        assertEquals("Nettie", parsed.get(0).title);
        assertEquals("Type O Negative", parsed.get(0).artist);
        assertEquals(286, parsed.get(0).seconds);
    }
}
