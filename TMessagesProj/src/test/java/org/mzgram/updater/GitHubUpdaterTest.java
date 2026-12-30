package org.mzgram.updater;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Map;

public class GitHubUpdaterTest {

    @Test
    public void releaseCodeParsesStableAndBetaTags() {
        assertEquals(1001099L, GitHubUpdater.releaseCode("v1.0.10"));
        assertEquals(1001199L, GitHubUpdater.releaseCode("v1.0.11"));
        assertEquals(13040601L, GitHubUpdater.releaseCode("v13.4.6-beta.1"));
        assertEquals(13040698L, GitHubUpdater.releaseCode("v13.4.6-beta.98"));
        assertEquals(13040699L, GitHubUpdater.releaseCode("v13.4.6"));
    }

    @Test
    public void releaseCodeOrdersReleasesAbovePushBuildsAndPreviousVersions() {
        long v1011 = GitHubUpdater.releaseCode("v1.0.11");
        long push1346 = 13040600L;
        long beta1 = GitHubUpdater.releaseCode("v13.4.6-beta.1");
        long stable1346 = GitHubUpdater.releaseCode("v13.4.6");
        long nextPush = 13040700L;

        assertTrue(push1346 > v1011);
        assertTrue(beta1 > push1346);
        assertTrue(stable1346 > beta1);
        assertTrue(nextPush > stable1346);
    }

    @Test
    public void releaseCodeRejectsMalformedTags() {
        assertEquals(-1L, GitHubUpdater.releaseCode(null));
        assertEquals(-1L, GitHubUpdater.releaseCode(""));
        assertEquals(-1L, GitHubUpdater.releaseCode("13.4.6"));
        assertEquals(-1L, GitHubUpdater.releaseCode("v13.100.0"));
        assertEquals(-1L, GitHubUpdater.releaseCode("v13.4.100"));
        assertEquals(-1L, GitHubUpdater.releaseCode("v13.4.6-beta.0"));
        assertEquals(-1L, GitHubUpdater.releaseCode("v13.4.6-alpha.1"));
        assertEquals(-1L, GitHubUpdater.releaseCode("v01.0.0"));
    }

    @Test
    public void parseSumsHandlesStandardBinaryAndMalformedLines() {
        String h1 = "ABCDEF0123456789abcdef0123456789abcdef0123456789abcdef0123456789";
        String h2 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        String text = h1 + "  MZGram-Android-13.4.6-arm64-v8a.apk\n"
                + h2 + " *MZGram-Android-13.4.6-rotation.lineage\n"
                + "notahash  ignored.apk\n"
                + "short1234  too_short.apk\n"
                + "\n";

        Map<String, String> sums = GitHubUpdater.parseSums(text);
        assertEquals(2, sums.size());
        assertEquals(h1.toLowerCase(), sums.get("MZGram-Android-13.4.6-arm64-v8a.apk"));
        assertEquals(h2, sums.get("MZGram-Android-13.4.6-rotation.lineage"));
        assertNull(sums.get("ignored.apk"));
    }
}
