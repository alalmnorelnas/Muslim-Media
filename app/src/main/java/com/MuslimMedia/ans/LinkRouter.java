package com.MuslimMedia.ans;

import java.net.URI;
import java.net.URISyntaxException;

final class LinkRouter {
    enum Destination {
        YOUTUBE,
        FACEBOOK,
        INSTAGRAM,
        X,
        WHATSAPP,
        TELEGRAM,
        BROWSER
    }

    static boolean isSafeHttpUrl(String value) {
        return hostForSafeHttpUrl(value) != null;
    }

    static Destination destinationFor(String value) {
        String parsedHost = hostForSafeHttpUrl(value);
        if (parsedHost == null) return Destination.BROWSER;
        String host = parsedHost.toLowerCase(java.util.Locale.ROOT);
        if (host.startsWith("www.")) host = host.substring(4);

        if (host.equals("youtube.com") || host.endsWith(".youtube.com")
                || host.equals("youtu.be") || host.endsWith(".youtu.be")) {
            return Destination.YOUTUBE;
        }
        if (host.equals("facebook.com") || host.endsWith(".facebook.com")
                || host.equals("fb.com") || host.endsWith(".fb.com")) {
            return Destination.FACEBOOK;
        }
        if (host.equals("instagram.com") || host.endsWith(".instagram.com")) {
            return Destination.INSTAGRAM;
        }
        if (host.equals("x.com") || host.endsWith(".x.com")
                || host.equals("twitter.com") || host.endsWith(".twitter.com")
                || host.equals("t.co") || host.endsWith(".t.co")) {
            return Destination.X;
        }
        if (host.equals("whatsapp.com") || host.endsWith(".whatsapp.com")
                || host.equals("wa.me") || host.endsWith(".wa.me")) {
            return Destination.WHATSAPP;
        }
        if (host.equals("telegram.org") || host.endsWith(".telegram.org")
                || host.equals("t.me") || host.endsWith(".t.me")
                || host.equals("telegram.me") || host.endsWith(".telegram.me")) {
            return Destination.TELEGRAM;
        }
        return Destination.BROWSER;
    }

    private static String hostForSafeHttpUrl(String value) {
        if (value == null || value.trim().isEmpty()) return null;
        try {
            URI uri = new URI(value.trim());
            String scheme = uri.getScheme();
            if (("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && uri.getHost() != null) {
                return uri.getHost();
            }
        } catch (URISyntaxException ignored) {
        }
        return null;
    }
}
