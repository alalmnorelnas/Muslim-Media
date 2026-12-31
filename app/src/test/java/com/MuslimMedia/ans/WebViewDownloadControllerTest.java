package com.MuslimMedia.ans;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WebViewDownloadControllerTest {
    @Test
    public void acceptsOnlyHttpsUrlsWithAHost() {
        assertTrue(WebViewDownloadController.isSafeDownloadUrl("https://example.com/video.mp4"));
        assertFalse(WebViewDownloadController.isSafeDownloadUrl("http://example.com/video.mp4"));
        assertFalse(WebViewDownloadController.isSafeDownloadUrl("https:///video.mp4"));
        assertFalse(WebViewDownloadController.isSafeDownloadUrl("not a url"));
        assertFalse(WebViewDownloadController.isSafeDownloadUrl(null));
    }
}
