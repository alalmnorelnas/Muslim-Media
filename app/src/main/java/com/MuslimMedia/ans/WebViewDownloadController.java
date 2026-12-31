package com.MuslimMedia.ans;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.content.ContentValues;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.WebView;
import android.widget.Toast;

import java.io.File;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;
import java.io.FileOutputStream;
import java.io.OutputStream;
import android.Manifest;
import android.content.pm.PackageManager;

final class WebViewDownloadController {
    private final Activity activity;
    private final Set<Long> activeDownloadIds = new HashSet<>();
    private boolean receiverRegistered;
    private BlobDownloadBridge activeBlobBridge;

    private final BroadcastReceiver downloadCompleteReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            long downloadId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
            if (!activeDownloadIds.remove(downloadId)) return;
            AmiriFont.makeText(activity.getApplicationContext(), "Downloading Complete",
                    Toast.LENGTH_SHORT).show();
        }
    };

    WebViewDownloadController(Activity activity) {
        this.activity = activity;
    }

    static boolean isSafeDownloadUrl(String value) {
        try {
            URI uri = new URI(value);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null;
        } catch (NullPointerException | URISyntaxException e) {
            return false;
        }
    }

    void attach(WebView webView, boolean reportBlobUrl,
                BiConsumer<String, String> onDownloadRequested) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.HONEYCOMB) {
            activeBlobBridge = new BlobDownloadBridge(activity);
            webView.removeJavascriptInterface("MuslimMediaBlob");
            webView.addJavascriptInterface(activeBlobBridge, "MuslimMediaBlob");
            webView.post(() -> webView.evaluateJavascript(
                    "(function(){"
                    + "if(window.__muslimMediaBlobHook)return;"
                    + "window.__muslimMediaBlobHook=true;"
                    + "document.addEventListener('click',function(e){"
                    + "var a=e.target&&e.target.closest?e.target.closest('a[download],a[href^=\"blob:\"]'):null;"
                    + "if(!a||!a.href||a.href.indexOf('blob:')!==0)return;"
                    + "e.preventDefault();"
                    + "try{MuslimMediaBlob.begin((a.download||'download.bin'));"
                    + "fetch(a.href).then(function(r){return r.arrayBuffer();}).then(function(b){"
                    + "var u=new Uint8Array(b),s='',chunk=16384;"
                    + "for(var i=0;i<u.length;i+=chunk){"
                    + "var part=u.subarray(i,Math.min(i+chunk,u.length));"
                    + "for(var j=0;j<part.length;j++)s+=String.fromCharCode(part[j]);"
                    + "MuslimMediaBlob.append(btoa(s));s='';"
                    + "}"
                    + "MuslimMediaBlob.finish(r.type||'application/octet-stream');"
                    + "}).catch(function(err){MuslimMediaBlob.fail(String(err));});"
                    + "}catch(err){MuslimMediaBlob.fail(String(err));}"
                    + "},true);"
                    + "})();", null));
        }
        webView.setDownloadListener((url, userAgent, contentDisposition, mimetype, contentLength) -> {
            if (reportBlobUrl && url != null && url.startsWith("blob")) {
                String fileName = new File(URLUtil.guessFileName(url, contentDisposition, mimetype)).getName();
                if (activeBlobBridge != null) {
                    activeBlobBridge.begin(fileName);
                    webView.evaluateJavascript(
                            "(async function(){"
                            + "try{var r=await fetch('" + url.replace("'", "\\'")
                            + "');var b=await r.arrayBuffer();"
                            + "var u=new Uint8Array(b),chunk=16384;"
                            + "for(var i=0;i<u.length;i+=chunk){"
                            + "var s='',p=u.subarray(i,Math.min(i+chunk,u.length));"
                            + "for(var j=0;j<p.length;j++)s+=String.fromCharCode(p[j]);"
                            + "MuslimMediaBlob.append(btoa(s));"
                            + "}"
                            + "MuslimMediaBlob.finish(r.headers.get('content-type')||'"
                            + (mimetype == null ? "application/octet-stream" : mimetype.replace("'", "\\'"))
                            + "');"
                            + "}catch(e){MuslimMediaBlob.fail(String(e));}})();", null);
                }
                return;
            }
            if (!isSafeDownloadUrl(url)) return;

            String fileName = new File(URLUtil.guessFileName(url, contentDisposition, mimetype)).getName();
            onDownloadRequested.accept(url, fileName);
        });
    }

    void enqueue(String url, String fileName) {
        DownloadManager manager =
                (DownloadManager) activity.getSystemService(Context.DOWNLOAD_SERVICE);
        if (manager == null) {
            AmiriFont.makeText(activity, "Download service is unavailable", Toast.LENGTH_SHORT).show();
            return;
        }

        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
        request.setTitle(fileName);
        request.setDescription("Downloading file...");
        request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);
        registerReceiver();
        long downloadId = manager.enqueue(request);
        activeDownloadIds.add(downloadId);
        DownloadCenterStore.recordDownload(activity, downloadId, fileName, url);
        AmiriFont.makeText(activity, "Downloading...", Toast.LENGTH_SHORT).show();
    }

    void close() {
        if (!receiverRegistered) return;
        try {
            activity.unregisterReceiver(downloadCompleteReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        receiverRegistered = false;
        activeDownloadIds.clear();
    }

    void resumeBlobDownloadAfterPermission() {
        if (activeBlobBridge != null) {
            activeBlobBridge.resumeAfterPermission();
        }
    }

    private void registerReceiver() {
        if (receiverRegistered) return;
        IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) {
            activity.registerReceiver(downloadCompleteReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            activity.registerReceiver(downloadCompleteReceiver, filter);
        }
        receiverRegistered = true;
    }

    static final class BlobDownloadBridge {
        private final Activity activity;
        private File pendingFile;
        private String pendingName;
        private String pendingMime;

        BlobDownloadBridge(Activity activity) {
            this.activity = activity;
        }

        @JavascriptInterface
        public void begin(String name) {
            pendingName = safeName(name);
            try {
                pendingFile = File.createTempFile("muslim-media-", "-" + pendingName,
                        activity.getCacheDir());
                activity.runOnUiThread(() -> AmiriFont.makeText(activity,
                        "جارٍ تحضير الملف...", Toast.LENGTH_SHORT).show());
            } catch (Exception error) {
                fail(error.toString());
            }
        }

        @JavascriptInterface
        public void append(String base64Chunk) {
            if (pendingFile == null) return;
            try (FileOutputStream output =
                         new FileOutputStream(pendingFile, pendingFile.length() > 0)) {
                output.write(Base64.decode(base64Chunk, Base64.NO_WRAP));
            } catch (Exception error) {
                fail(error.toString());
            }
        }

        @JavascriptInterface
        public void finish(String mime) {
            pendingMime = mime == null || mime.trim().isEmpty()
                    ? "application/octet-stream" : mime;
            saveTempFile();
        }

        @JavascriptInterface
        public void fail(String message) {
            activity.runOnUiThread(() -> AmiriFont.makeText(activity,
                    "تعذّر تنزيل الملف: " + message, Toast.LENGTH_LONG).show());
            pendingFile = null;
        }

        private void saveTempFile() {
            if (pendingFile == null || pendingName == null) {
                fail("الملف غير متاح");
                return;
            }
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
                    && activity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                activity.requestPermissions(
                        new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1001);
                activity.runOnUiThread(() -> AmiriFont.makeText(activity,
                        "يلزم موافقة الحفظ لإكمال تنزيل Blob",
                        Toast.LENGTH_LONG).show());
                return;
            }

            try {
                Uri savedUri;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.DISPLAY_NAME, pendingName);
                    values.put(MediaStore.Downloads.MIME_TYPE, pendingMime);
                    values.put(MediaStore.Downloads.RELATIVE_PATH,
                            Environment.DIRECTORY_DOWNLOADS + "/Muslim Media");
                    values.put(MediaStore.Downloads.IS_PENDING, 1);
                    savedUri = activity.getContentResolver().insert(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (savedUri == null) throw new IllegalStateException("تعذّر إنشاء الملف");
                    try (java.io.InputStream input =
                                 new java.io.FileInputStream(pendingFile);
                         OutputStream output =
                                 activity.getContentResolver().openOutputStream(savedUri)) {
                        if (output == null) throw new IllegalStateException("تعذّر فتح الملف");
                        byte[] buffer = new byte[16384];
                        int count;
                        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                    }
                    values.clear();
                    values.put(MediaStore.Downloads.IS_PENDING, 0);
                    activity.getContentResolver().update(savedUri, values, null, null);
                } else {
                    File dir = new File(Environment.getExternalStoragePublicDirectory(
                            Environment.DIRECTORY_DOWNLOADS), "Muslim Media");
                    if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("تعذّر مجلد التنزيل");
                    File destination = uniqueFile(dir, pendingName);
                    try (java.io.InputStream input =
                                 new java.io.FileInputStream(pendingFile);
                         FileOutputStream output = new FileOutputStream(destination)) {
                        byte[] buffer = new byte[16384];
                        int count;
                        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                    }
                    savedUri = Uri.fromFile(destination);
                }
                Uri finalUri = savedUri;
                activity.runOnUiThread(() -> AmiriFont.makeText(activity,
                        "تم الحفظ في التنزيلات", Toast.LENGTH_LONG).show());
                DownloadCenterStore.recordBlob(activity, pendingName, pendingMime, finalUri);
            } catch (Exception error) {
                fail(error.toString());
            } finally {
                if (pendingFile != null) pendingFile.delete();
                pendingFile = null;
            }
        }

        void resumeAfterPermission() {
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
                    && activity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED) {
                saveTempFile();
            }
        }

        private static File uniqueFile(File dir, String name) {
            File file = new File(dir, name);
            int index = 1;
            while (file.exists()) {
                int dot = name.lastIndexOf('.');
                String stem = dot > 0 ? name.substring(0, dot) : name;
                String ext = dot > 0 ? name.substring(dot) : "";
                file = new File(dir, stem + " (" + index++ + ")" + ext);
            }
            return file;
        }

        private static String safeName(String name) {
            String value = new File(name == null ? "download.bin" : name).getName();
            value = value.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
            return value.isEmpty() ? "download.bin" : value;
        }
    }
}
