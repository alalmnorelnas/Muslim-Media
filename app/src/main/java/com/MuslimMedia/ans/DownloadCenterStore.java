package com.MuslimMedia.ans;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

final class DownloadCenterStore {
    private static final String PREFS = "download_center";
    private static final String ITEMS = "items";

    static final class Item {
        final String title;
        final String url;
        final String mime;
        final String uri;
        final long downloadId;

        Item(String title, String url, String mime, String uri, long downloadId) {
            this.title = title;
            this.url = url;
            this.mime = mime;
            this.uri = uri;
            this.downloadId = downloadId;
        }
    }

    static void recordDownload(Context context, long downloadId, String title, String url) {
        List<Item> items = read(context);
        items.removeIf(item -> item.downloadId == downloadId);
        items.add(0, new Item(title, url, "", "", downloadId));
        write(context, items);
    }

    static void recordBlob(Context context, String title, String mime, Uri uri) {
        List<Item> items = read(context);
        items.removeIf(item -> uri.toString().equals(item.uri));
        items.add(0, new Item(title, "", mime, uri.toString(), -1));
        write(context, items);
    }

    static List<Item> read(Context context) {
        List<Item> result = new ArrayList<>();
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            JSONArray array = new JSONArray(prefs.getString(ITEMS, "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.getJSONObject(i);
                result.add(new Item(
                        object.optString("title", "تنزيل"),
                        object.optString("url", ""),
                        object.optString("mime", ""),
                        object.optString("uri", ""),
                        object.optLong("downloadId", -1)));
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    private static void write(Context context, List<Item> items) {
        JSONArray array = new JSONArray();
        int limit = Math.min(items.size(), 250);
        for (int i = 0; i < limit; i++) {
            Item item = items.get(i);
            try {
                JSONObject object = new JSONObject();
                object.put("title", item.title);
                object.put("url", item.url);
                object.put("mime", item.mime);
                object.put("uri", item.uri);
                object.put("downloadId", item.downloadId);
                array.put(object);
            } catch (Exception ignored) {
            }
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(ITEMS, array.toString()).apply();
    }

    static void remove(Context context, Item item) {
        List<Item> items = read(context);
        items.removeIf(current ->
                (item.downloadId >= 0 && current.downloadId == item.downloadId)
                        || (!item.uri.isEmpty() && item.uri.equals(current.uri)));
        write(context, items);
    }
}
