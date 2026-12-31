package com.MuslimMedia.ans;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LinkRouterTest {
    @Test
    public void routesSupportedPlatformDomains() {
        assertEquals(LinkRouter.Destination.YOUTUBE,
                LinkRouter.destinationFor("https://youtu.be/abc"));
        assertEquals(LinkRouter.Destination.FACEBOOK,
                LinkRouter.destinationFor("https://m.facebook.com/post"));
        assertEquals(LinkRouter.Destination.INSTAGRAM,
                LinkRouter.destinationFor("https://www.instagram.com/p/abc"));
        assertEquals(LinkRouter.Destination.X,
                LinkRouter.destinationFor("https://x.com/user/status/1"));
        assertEquals(LinkRouter.Destination.WHATSAPP,
                LinkRouter.destinationFor("https://wa.me/123456"));
        assertEquals(LinkRouter.Destination.TELEGRAM,
                LinkRouter.destinationFor("https://t.me/channel"));
    }

    @Test
    public void unknownDomainsRemainForFilteredBrowser() {
        assertEquals(LinkRouter.Destination.BROWSER,
                LinkRouter.destinationFor("https://example.com/article"));
        assertFalse(LinkRouter.isSafeHttpUrl("javascript://alert"));
        assertFalse(LinkRouter.isSafeHttpUrl("ftp://example.com/file"));
        assertTrue(LinkRouter.isSafeHttpUrl("http://example.com"));
    }
}
