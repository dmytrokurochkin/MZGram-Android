package org.mzgram.player.local;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.mzgram.player.online.OnlineTrack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public class MusicLibraryTest {

    private static MusicLibrary sampleLibrary() {
        return new MusicLibrary(Arrays.asList(
                new MusicLibrary.Track(1, 10, "/storage/emulated/0/Music/Rock/b.mp3", "Beta", "Zeta", "First Album",
                        "/storage/emulated/0/Music/Rock", "Rock", "audio/mpeg", 180, 100, 3000000, 2),
                new MusicLibrary.Track(2, 10, "/storage/emulated/0/Music/Rock/a.mp3", "Alpha", "Zeta", "First Album",
                        "/storage/emulated/0/Music/Rock", "Rock", "audio/mpeg", 240, 200, 4000000, 1),
                new MusicLibrary.Track(3, 20, "/storage/emulated/0/Download/c.mp3", "Gamma", "Alpha Band", "Second Album",
                        "/storage/emulated/0/Download", "Download", "audio/mpeg", 120, 300, 2000000, 1)
        ));
    }

    @Test
    public void sortsByAllFiveModes() {
        MusicLibrary lib = sampleLibrary();
        ArrayList<MusicLibrary.Track> byTitle = lib.select(null, "", MusicLibrary.TITLE, Locale.US);
        assertEquals(Arrays.asList("Alpha", "Beta", "Gamma"), titles(byTitle));

        ArrayList<MusicLibrary.Track> byArtist = lib.select(null, "", MusicLibrary.ARTIST, Locale.US);
        assertEquals(Arrays.asList("Gamma", "Alpha", "Beta"), titles(byArtist));

        ArrayList<MusicLibrary.Track> byAlbum = lib.select(null, "", MusicLibrary.ALBUM, Locale.US);
        assertEquals(Arrays.asList("Alpha", "Beta", "Gamma"), titles(byAlbum));

        ArrayList<MusicLibrary.Track> byNewest = lib.select(null, "", MusicLibrary.NEWEST, Locale.US);
        assertEquals(Arrays.asList("Gamma", "Alpha", "Beta"), titles(byNewest));

        ArrayList<MusicLibrary.Track> byDuration = lib.select(null, "", MusicLibrary.DURATION, Locale.US);
        assertEquals(Arrays.asList("Alpha", "Beta", "Gamma"), titles(byDuration));
    }

    @Test
    public void groupsAlbumsArtistsAndFolders() {
        MusicLibrary lib = sampleLibrary();
        ArrayList<MusicLibrary.Group> albums = lib.albums("", "Unknown album", "Unknown artist", Locale.US);
        assertEquals(2, albums.size());
        assertEquals("First Album", albums.get(0).title);
        assertEquals(2, albums.get(0).tracks.size());
        assertEquals("Alpha", albums.get(0).tracks.get(0).title);

        ArrayList<MusicLibrary.Group> artists = lib.artists("", "Unknown artist", Locale.US);
        assertEquals(2, artists.size());
        assertEquals("Alpha Band", artists.get(0).title);
        assertEquals("Zeta", artists.get(1).title);

        ArrayList<MusicLibrary.Group> folders = lib.folders("", Locale.US);
        assertEquals(2, folders.size());
        assertEquals("Download", folders.get(0).title);
        assertEquals("Rock", folders.get(1).title);
        assertEquals("Music/Rock", folders.get(1).subtitle);
    }

    @Test
    public void searchesByFolderAndFormatsTime() {
        MusicLibrary lib = sampleLibrary();
        ArrayList<MusicLibrary.Track> found = lib.select(null, "rock", MusicLibrary.TITLE, Locale.US);
        assertEquals(2, found.size());
        assertTrue(found.stream().allMatch(t -> t.folderName.equals("Rock")));
        assertEquals("3:05", MusicLibrary.formatTrackTime(185));
        assertEquals("1:01:05", MusicLibrary.formatTrackTime(3665));
    }

    @Test
    public void resolvesAndSearchesHybridLocalAndOnlinePlaylist() {
        MusicLibrary lib = sampleLibrary();
        OnlineTrack yt = new OnlineTrack(OnlineTrack.SOURCE_YOUTUBE, OnlineTrack.KIND_SONG,
                "abc123", "", "Midnight City", "M83", "Hurry Up", 243, "https://example.com/art.jpg", null);
        String ytKey = MusicPlaylists.onlineKey(yt);
        assertEquals("yt:abc123", ytKey);
        assertTrue(MusicPlaylists.isOnlineKey(ytKey));

        Map<String, OnlineTrack> onlineMeta = new LinkedHashMap<>();
        onlineMeta.put(ytKey, yt);

        ArrayList<String> hybridPaths = new ArrayList<>(Arrays.asList(
                "/storage/emulated/0/Music/Rock/a.mp3",
                ytKey,
                "/storage/emulated/0/Download/c.mp3"
        ));

        assertEquals(3, lib.count(hybridPaths, onlineMeta));
        ArrayList<MusicLibrary.Track> resolved = lib.resolve(hybridPaths, onlineMeta);
        assertEquals(Arrays.asList("Alpha", "Midnight City", "Gamma"), titles(resolved));
        assertTrue(!resolved.get(0).isOnline());
        assertTrue(resolved.get(1).isOnline());
        assertEquals("abc123", resolved.get(1).onlineVideoId);

        ArrayList<MusicLibrary.Track> searchOnline = lib.select(hybridPaths, "midnight", MusicLibrary.TITLE, Locale.US, onlineMeta);
        assertEquals(Collections.singletonList("Midnight City"), titles(searchOnline));

        // Works even with an empty local library (online-only playlists)
        ArrayList<MusicLibrary.Track> onlineOnly = MusicLibrary.empty().resolve(hybridPaths, onlineMeta);
        assertEquals(Collections.singletonList("Midnight City"), titles(onlineOnly));
    }

    private static ArrayList<String> titles(ArrayList<MusicLibrary.Track> tracks) {
        ArrayList<String> out = new ArrayList<>();
        for (MusicLibrary.Track t : tracks) out.add(t.title);
        return out;
    }
}
