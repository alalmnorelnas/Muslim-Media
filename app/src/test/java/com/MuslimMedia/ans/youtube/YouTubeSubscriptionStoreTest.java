package com.MuslimMedia.ans.youtube;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class YouTubeSubscriptionStoreTest {
    @Test
    public void normalizesSupportedYoutubeChannelUrls() {
        assertEquals("https://www.youtube.com/@channel",
                YouTubeSubscriptionStore.normalizeChannelUrl(
                        " HTTPS://WWW.YouTube.com/@channel "));
        assertEquals("https://youtube.com/channel/channel-id",
                YouTubeSubscriptionStore.normalizeChannelUrl(
                        "https://youtube.com/channel/channel-id"));
    }

    @Test
    public void rejectsUnsafeOrNonChannelUrls() {
        assertInvalid("http://youtube.com/@channel");
        assertInvalid("https://youtube.com.example.org/@channel");
        assertInvalid("https://user@youtube.com/@channel");
        assertInvalid("https://youtube.com/watch?v=video-id");
        assertInvalid("https://youtube.com:444/@channel");
        assertInvalid("not a URL");
    }

    private static void assertInvalid(String url) {
        try {
            YouTubeSubscriptionStore.normalizeChannelUrl(url);
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected invalid channel URL: " + url);
    }
}
