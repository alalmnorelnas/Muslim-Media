package com.MuslimMedia.ans.youtube;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class YouTubeSubscriptionStore {
    private static final String PREFERENCES = "youtube_subscriptions";
    private static final String KEY = "channels";

    private YouTubeSubscriptionStore() {
    }

    public static List<Subscription> getAll(Context context) {
        String encoded = preferences(context).getString(KEY, "[]");
        JsonArray array;
        try {
            array = JsonParser.parseString(encoded).getAsJsonArray();
        } catch (RuntimeException error) {
            throw new IllegalStateException("Saved YouTube subscriptions are invalid", error);
        }

        List<Subscription> subscriptions = new ArrayList<>();
        for (JsonElement element : array) {
            if (!element.isJsonObject()) {
                throw new IllegalStateException("Saved YouTube subscription entry is invalid");
            }
            JsonObject object = element.getAsJsonObject();
            String name = requiredString(object, "name");
            String url = normalizeChannelUrl(requiredString(object, "url"));
            subscriptions.add(new Subscription(name, url));
        }
        return Collections.unmodifiableList(subscriptions);
    }

    public static void add(Context context, String name, String url) {
        String normalizedUrl = normalizeChannelUrl(url);
        String normalizedName = name == null || name.trim().isEmpty()
                ? "قناة يوتيوب" : name.trim();
        List<Subscription> subscriptions = new ArrayList<>(getAll(context));
        subscriptions.removeIf(item -> item.url.equalsIgnoreCase(normalizedUrl));
        subscriptions.add(0, new Subscription(normalizedName, normalizedUrl));
        save(context, subscriptions);
    }

    public static void remove(Context context, String url) {
        String normalizedUrl = normalizeChannelUrl(url);
        List<Subscription> subscriptions = new ArrayList<>(getAll(context));
        subscriptions.removeIf(item -> item.url.equalsIgnoreCase(normalizedUrl));
        save(context, subscriptions);
    }

    public static String normalizeChannelUrl(String value) {
        try {
            URI uri = new URI(value == null ? "" : value.trim());
            String host = uri.getHost();
            String path = uri.getRawPath();
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || host == null
                    || uri.getRawUserInfo() != null
                    || (uri.getPort() != -1 && uri.getPort() != 443)
                    || uri.getRawFragment() != null
                    || !isYoutubeHost(host)
                    || path == null
                    || !isChannelPath(path)) {
                throw new IllegalArgumentException("Enter a secure YouTube channel URL");
            }
            String query = uri.getRawQuery();
            return "https://" + host.toLowerCase(Locale.ROOT) + path
                    + (query == null ? "" : "?" + query);
        } catch (URISyntaxException error) {
            throw new IllegalArgumentException("Invalid YouTube channel URL", error);
        }
    }

    private static boolean isYoutubeHost(String host) {
        String normalized = host.toLowerCase(Locale.ROOT);
        return normalized.equals("youtube.com") || normalized.endsWith(".youtube.com");
    }

    private static boolean isChannelPath(String path) {
        return path.startsWith("/channel/")
                || path.startsWith("/@")
                || path.startsWith("/user/")
                || path.startsWith("/c/");
    }

    private static String requiredString(JsonObject object, String key) {
        JsonElement element = object.get(key);
        if (element == null || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isString()) {
            throw new IllegalStateException("Saved YouTube subscription has no " + key);
        }
        return element.getAsString();
    }

    private static void save(Context context, List<Subscription> subscriptions) {
        JsonArray array = new JsonArray();
        for (Subscription subscription : subscriptions) {
            JsonObject object = new JsonObject();
            object.addProperty("name", subscription.name);
            object.addProperty("url", subscription.url);
            array.add(object);
        }
        preferences(context).edit().putString(KEY, array.toString()).apply();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    public static final class Subscription {
        private final String name;
        private final String url;

        private Subscription(String name, String url) {
            this.name = name;
            this.url = url;
        }

        public String getName() {
            return name;
        }

        public String getUrl() {
            return url;
        }
    }
}
