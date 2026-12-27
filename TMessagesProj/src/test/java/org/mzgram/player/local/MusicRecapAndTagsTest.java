package org.mzgram.player.local;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class MusicRecapAndTagsTest {

    @Test
    public void resolveTitleArtistExtractsArtistFromFilenameWhenUnknown() {
        String[] res = DeviceMusic.resolveTitleArtist("Type O Negative - Nettie", "<unknown>", "Type O Negative - Nettie.mp3", "Type O Negative - Nettie.mp3");
        assertEquals("Nettie", res[0]);
        assertEquals("Type O Negative", res[1]);

        String[] numbered = DeviceMusic.resolveTitleArtist("", "Unknown Artist", "03. Pantera - Cemetery Gates.mp3", "03. Pantera - Cemetery Gates.mp3");
        assertEquals("Cemetery Gates", numbered[0]);
        assertEquals("Pantera", numbered[1]);
    }

    @Test
    public void injectMp4TagsWritesMetadataAndShiftsStcoOffsets() throws Exception {
        // Minimal valid MP4: ftyp(16) + moov(stco with 1 offset=100) + mdat(16)
        byte[] ftyp = box("ftyp", new byte[8]);
        byte[] stcoBody = new byte[12];
        stcoBody[7] = 1; // entry count = 1
        stcoBody[11] = 100; // chunk offset = 100
        byte[] stco = box("stco", stcoBody);
        byte[] stbl = box("stbl", stco);
        byte[] minf = box("minf", stbl);
        byte[] mdia = box("mdia", minf);
        byte[] trak = box("trak", mdia);
        byte[] moov = box("moov", trak);
        byte[] mdat = box("mdat", new byte[]{1, 2, 3, 4, 5, 6, 7, 8});

        byte[] orig = concat(ftyp, moov, mdat);
        byte[] fakeJpeg = new byte[32];
        fakeJpeg[0] = (byte) 0xFF;
        fakeJpeg[1] = (byte) 0xD8;

        byte[] updated = AudioTagWriter.injectMp4Tags(orig, "Nettie", "Type O Negative", "Life Is Killing Me", fakeJpeg);
        assertNotNull(updated);
        int delta = updated.length - orig.length;
        assertTrue("Expected udta metadata to grow file", delta > 40);

        String latin = new String(updated, StandardCharsets.ISO_8859_1);
        assertTrue(latin.contains("Nettie"));
        assertTrue(latin.contains("Type O Negative"));
        assertTrue(latin.contains("Life Is Killing Me"));
        assertTrue(latin.contains("covr"));

        // Verify stco chunk offset was shifted by exact delta
        int stcoPos = latin.indexOf("stco");
        assertTrue(stcoPos > 0);
        int offsetPos = stcoPos + 4 + 8; // type(4) + ver/flags(4) + count(4)
        int shifted = ((updated[offsetPos] & 0xFF) << 24) | ((updated[offsetPos + 1] & 0xFF) << 16)
                | ((updated[offsetPos + 2] & 0xFF) << 8) | (updated[offsetPos + 3] & 0xFF);
        assertEquals(100 + delta, shifted);
    }

    @Test
    public void injectMp3TagsWritesId3v23AndPreservesAudioPayload() throws Exception {
        byte[] audioPayload = new byte[]{(byte) 0xFF, (byte) 0xFB, 0x10, 0x20, 0x30, 0x40, 0x50, 0x60, 0x70, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77};
        byte[] fakeJpeg = new byte[24];
        fakeJpeg[0] = (byte) 0xFF;
        fakeJpeg[1] = (byte) 0xD8;

        byte[] updated = AudioTagWriter.injectMp3Tags(audioPayload, "Nettie", "Type O Negative", "Life Is Killing Me", fakeJpeg);
        assertNotNull(updated);
        assertEquals('I', updated[0]);
        assertEquals('D', updated[1]);
        assertEquals('3', updated[2]);
        assertEquals(3, updated[3]);
        // Tail must equal original MPEG payload byte-for-byte
        for (int i = 0; i < audioPayload.length; i++) {
            assertEquals(audioPayload[i], updated[updated.length - audioPayload.length + i]);
        }
    }

    @Test
    public void aggregateRecapMergesArtistCaseAndFiltersPeriods() {
        long now = 1_798_400_000_000L; // fixed reference timestamp
        long dayMs = 24L * 60L * 60L * 1000L;
        List<ListeningStats.PlayEvent> events = Arrays.asList(
                new ListeningStats.PlayEvent(now - 1000, "2026-12-27", "Cemetery Gates", "PANTERA", "Cowboys from Hell", "Heavy Metal", 420, "", ""),
                new ListeningStats.PlayEvent(now - 2 * dayMs, "2026-12-25", "A New Level", "Pantera", "Vulgar Display", "Heavy Metal", 240, "", ""),
                new ListeningStats.PlayEvent(now - 40 * dayMs, "2026-11-17", "Nettie", "Type O Negative", "Life Is Killing Me", "Gothic Metal", 286, "", "")
        );

        ListeningStats.RecapReport week = ListeningStats.aggregateRecap(events, ListeningStats.Period.WEEK, now);
        assertEquals(2, week.totalPlays);
        assertEquals(1, week.topArtists.size());
        assertEquals("Pantera", week.topArtists.get(0).title);
        assertEquals(2, week.topArtistDays.size());

        ListeningStats.RecapReport season = ListeningStats.aggregateRecap(events, ListeningStats.Period.SEASON, now);
        assertEquals(3, season.totalPlays);
        assertEquals(2, season.topArtists.size());
        assertEquals(2, season.topGenres.size());
        assertEquals("Heavy Metal", season.topGenres.get(0).genre);
    }

    private static byte[] box(String type, byte[] body) {
        byte[] out = new byte[8 + body.length];
        int len = out.length;
        out[0] = (byte) ((len >>> 24) & 0xFF);
        out[1] = (byte) ((len >>> 16) & 0xFF);
        out[2] = (byte) ((len >>> 8) & 0xFF);
        out[3] = (byte) (len & 0xFF);
        byte[] t = type.getBytes(StandardCharsets.ISO_8859_1);
        System.arraycopy(t, 0, out, 4, 4);
        System.arraycopy(body, 0, out, 8, body.length);
        return out;
    }

    private static byte[] concat(byte[]... parts) {
        int total = 0;
        for (byte[] p : parts) total += p.length;
        byte[] out = new byte[total];
        int pos = 0;
        for (byte[] p : parts) {
            System.arraycopy(p, 0, out, pos, p.length);
            pos += p.length;
        }
        return out;
    }
}
