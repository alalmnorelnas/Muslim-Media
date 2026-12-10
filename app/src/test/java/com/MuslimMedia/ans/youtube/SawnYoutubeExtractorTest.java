package com.MuslimMedia.ans.youtube;

import static org.junit.Assert.assertFalse;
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
}
