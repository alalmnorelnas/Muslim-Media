package com.MuslimMedia.ans.youtube;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SawnYoutubeExtractorTest {
    @Test
    public void acceptsSecureYoutubeVideoLinks() {
        assertTrue(SawnYoutubeExtractor.isYoutubeUrl(
                "https://www.youtube.com/watch?v=video-id"));
        assertTrue(SawnYoutubeExtractor.isYoutubeUrl(
                "https://m.youtube.com/shorts/video-id"));
        assertTrue(SawnYoutubeExtractor.isYoutubeUrl("https://youtu.be/video-id"));
        assertTrue(SawnYoutubeExtractor.isYoutubeUrl(
                "https://music.youtube.com/watch?feature=share&v=video-id"));
    }

    @Test
    public void rejectsNonYoutubeOrInsecureLinks() {
        assertFalse(SawnYoutubeExtractor.isYoutubeUrl("http://youtube.com/watch?v=video-id"));
        assertFalse(SawnYoutubeExtractor.isYoutubeUrl("https://youtube.com.example.org/watch?v=x"));
        assertFalse(SawnYoutubeExtractor.isYoutubeUrl("https://youtube.com/channel/channel-id"));
        assertFalse(SawnYoutubeExtractor.isYoutubeUrl("https://youtube.com:444/watch?v=x"));
        assertFalse(SawnYoutubeExtractor.isYoutubeUrl("https://user@youtube.com/watch?v=x"));
        assertFalse(SawnYoutubeExtractor.isYoutubeUrl("https://example.org/watch?v=video-id"));
        assertFalse(SawnYoutubeExtractor.isYoutubeUrl("not a URL"));
        assertFalse(SawnYoutubeExtractor.isYoutubeUrl(null));
    }

    @Test
    public void normalizesOnlyHttpsInstanceRoots() {
        assertEquals("https://inv.example",
                SawnYoutubeExtractor.normalizeInvidiousInstance(" https://Inv.Example/ "));
        assertEquals("https://inv.example:8443",
                SawnYoutubeExtractor.normalizeInvidiousInstance("https://inv.example:8443"));
    }

    @Test
    public void rejectsUnsafeInvidiousInstanceUrls() {
        assertInvalidInstance("http://inv.example");
        assertInvalidInstance("https://user@inv.example");
        assertInvalidInstance("https://inv.example/path");
        assertInvalidInstance("https://inv.example?key=value");
        assertInvalidInstance("https://youtube.com");
        assertInvalidInstance("not a URL");
    }

    private static void assertInvalidInstance(String value) {
        try {
            SawnYoutubeExtractor.normalizeInvidiousInstance(value);
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected invalid instance URL: " + value);
    }
}
