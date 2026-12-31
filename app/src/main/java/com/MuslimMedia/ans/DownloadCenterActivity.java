package com.MuslimMedia.ans;

import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.MuslimMedia.ans.ui.ThemeManager;
import com.MuslimMedia.ans.ui.Themed;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class DownloadCenterActivity extends AppCompatActivity implements Themed {
    private DownloadManager downloadManager;
    private Adapter adapter;
    private TextView emptyView;
    private TextView summaryView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresher = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ThemeManager.applyTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_download_center);

        downloadManager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        emptyView = findViewById(R.id.download_empty);
        summaryView = findViewById(R.id.download_summary_text);
        RecyclerView recycler = findViewById(R.id.download_recycler);
        recycler.setLayoutManager(new LinearLayoutManager(this));
        adapter = new Adapter();
        recycler.setAdapter(adapter);

        findViewById(R.id.download_back).setOnClickListener(view -> finish());
        findViewById(R.id.download_clear).setOnClickListener(view -> clearCompleted());
    }

    @Override
    protected void onStart() {
        super.onStart();
        refresher.run();
    }

    @Override
    protected void onStop() {
        handler.removeCallbacks(refresher);
        super.onStop();
    }

    @Override
    public boolean handleThemeChange() {
        recreate();
        return true;
    }

    @Override
    public void onThemeChanged() {
        recreate();
    }

    private void refresh() {
        Map<Long, DownloadCenterStore.Item> stored =
                new HashMap<>();
        for (DownloadCenterStore.Item item : DownloadCenterStore.read(this)) {
            if (item.downloadId >= 0) stored.put(item.downloadId, item);
        }

        List<DownloadItem> items = new ArrayList<>();
        int active = 0;
        int completed = 0;
        int failed = 0;

        if (downloadManager != null) {
            try (Cursor cursor = downloadManager.query(new DownloadManager.Query())) {
                if (cursor != null) {
                    while (cursor.moveToNext()) {
                        long id = cursor.getLong(cursor.getColumnIndexOrThrow(
                                DownloadManager.COLUMN_ID));
                        String title = cursor.getString(cursor.getColumnIndexOrThrow(
                                DownloadManager.COLUMN_TITLE));
                        int status = cursor.getInt(cursor.getColumnIndexOrThrow(
                                DownloadManager.COLUMN_STATUS));
                        long done = cursor.getLong(cursor.getColumnIndexOrThrow(
                                DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                        long total = cursor.getLong(cursor.getColumnIndexOrThrow(
                                DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                        int reason = cursor.getInt(cursor.getColumnIndexOrThrow(
                                DownloadManager.COLUMN_REASON));

                        int progress = total > 0 ? (int) Math.min(100, done * 100 / total) : -1;
                        boolean indeterminate = progress < 0
                                && (status == DownloadManager.STATUS_RUNNING
                                || status == DownloadManager.STATUS_PENDING);
                        boolean retryable = status == DownloadManager.STATUS_FAILED;
                        String label = statusLabel(status, reason, done, total);
                        if (status == DownloadManager.STATUS_RUNNING
                                || status == DownloadManager.STATUS_PENDING
                                || status == DownloadManager.STATUS_PAUSED) active++;
                        if (status == DownloadManager.STATUS_SUCCESSFUL) completed++;
                        if (status == DownloadManager.STATUS_FAILED) failed++;

                        DownloadCenterStore.Item known = stored.get(id);
                        items.add(new DownloadItem(id,
                                title == null || title.isEmpty() ? "ملف" : title,
                                label, progress, indeterminate, retryable,
                                known == null ? "" : known.url,
                                "", false, ""));
                    }
                }
            }
        }

        for (DownloadCenterStore.Item item : DownloadCenterStore.read(this)) {
            if (item.downloadId < 0 && !item.uri.isEmpty()) {
                items.add(new DownloadItem(-1, item.title, "مكتمل · محفوظ في التنزيلات",
                        100, false, false, "", item.uri, true, item.mime));
                completed++;
            }
        }

        adapter.submit(items);
        emptyView.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        summaryView.setText("نشط " + active + "  ·  مكتمل " + completed + "  ·  فشل " + failed);
    }

    private void clearCompleted() {
        if (downloadManager == null) return;
        try (Cursor cursor = downloadManager.query(new DownloadManager.Query())) {
            if (cursor != null) {
                while (cursor.moveToNext()) {
                    int status = cursor.getInt(cursor.getColumnIndexOrThrow(
                            DownloadManager.COLUMN_STATUS));
                    if (status == DownloadManager.STATUS_SUCCESSFUL) {
                        long id = cursor.getLong(cursor.getColumnIndexOrThrow(
                                DownloadManager.COLUMN_ID));
                        downloadManager.remove(id);
                        for (DownloadCenterStore.Item item : DownloadCenterStore.read(this)) {
                            if (item.downloadId == id) DownloadCenterStore.remove(this, item);
                        }
                    }
                }
            }
        }
        for (DownloadCenterStore.Item item : DownloadCenterStore.read(this)) {
            if (item.downloadId < 0) {
                deleteBlobFile(item.uri);
                DownloadCenterStore.remove(this, item);
            }
        }
        refresh();
    }

    private void openDownload(DownloadItem item) {
        if (item.blob) {
            Uri uri = Uri.parse(item.blobUri);
            Intent intent = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, item.mime.isEmpty() ? "*/*" : item.mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try { startActivity(intent); } catch (Exception ignored) {
                AmiriFont.makeText(this, "لا يوجد تطبيق لفتح الملف", android.widget.Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (downloadManager == null) return;
        Uri uri = downloadManager.getUriForDownloadedFile(item.id);
        if (uri == null) {
            AmiriFont.makeText(this, "الملف غير جاهز بعد",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        openUri(uri, "*/*");
    }

    private void openUri(Uri uri, String mime) {
        Intent intent = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(intent); } catch (Exception ignored) {
            AmiriFont.makeText(this, "لا يوجد تطبيق لفتح الملف",
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void retry(DownloadItem item) {
        if (item.downloadId < 0 || item.url.isEmpty()) {
            AmiriFont.makeText(this, "لا يمكن إعادة هذا التنزيل",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        if (downloadManager == null) return;
        downloadManager.remove(item.downloadId);
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(item.url));
        request.setTitle(item.title);
        request.setDescription("Downloading file...");
        request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, item.title);
        long id = downloadManager.enqueue(request);
        DownloadCenterStore.recordDownload(this, id, item.title, item.url);
        refresh();
    }

    private void deleteBlobFile(String value) {
        if (value == null || value.isEmpty()) return;
        Uri uri = Uri.parse(value);
        if ("content".equalsIgnoreCase(uri.getScheme())) {
            getContentResolver().delete(uri, null, null);
        } else if ("file".equalsIgnoreCase(uri.getScheme()) && uri.getPath() != null) {
            new File(uri.getPath()).delete();
        }
    }

    private void delete(DownloadItem item) {
        if (item.downloadId >= 0 && downloadManager != null) {
            downloadManager.remove(item.downloadId);
        }
        if (item.blob) deleteBlobFile(item.blobUri);
        for (DownloadCenterStore.Item stored : DownloadCenterStore.read(this)) {
            if ((item.downloadId >= 0 && stored.downloadId == item.downloadId)
                    || (item.blob && item.blobUri.equals(stored.uri))) {
                DownloadCenterStore.remove(this, stored);
            }
        }
        refresh();
    }

    private static String statusLabel(int status, int reason, long done, long total) {
        if (status == DownloadManager.STATUS_PENDING) return "قيد الانتظار";
        if (status == DownloadManager.STATUS_RUNNING) {
            if (total > 0) {
                long mbDone = done / 1048576;
                long mbTotal = total / 1048576;
                return "جارٍ التنزيل · " + mbDone + " من " + mbTotal + " ميغابايت";
            }
            return "جارٍ التنزيل";
        }
        if (status == DownloadManager.STATUS_PAUSED) return "متوقف مؤقتًا";
        if (status == DownloadManager.STATUS_SUCCESSFUL) return "مكتمل · اضغط لفتح الملف";
        if (status == DownloadManager.STATUS_FAILED) return "فشل التنزيل · كود " + reason;
        return "حالة غير معروفة";
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {
        private final List<DownloadItem> items = new ArrayList<>();

        void submit(List<DownloadItem> list) {
            items.clear();
            items.addAll(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_download_center, parent, false);
            return new Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            DownloadItem item = items.get(position);
            holder.title.setText(item.title);
            holder.status.setText(item.status);
            holder.retry.setVisibility(item.retryable ? View.VISIBLE : View.GONE);
            holder.open.setVisibility(item.progress == 100
                    || item.status.startsWith("مكتمل") ? View.VISIBLE : View.GONE);
            holder.progress.setIndeterminate(item.indeterminate);
            holder.progress.setVisibility(item.progress >= 0 || item.indeterminate
                    ? View.VISIBLE : View.GONE);
            if (item.progress >= 0) holder.progress.setProgress(item.progress);
            holder.open.setOnClickListener(view -> openDownload(item));
            holder.retry.setOnClickListener(view -> retry(item));
            holder.delete.setOnClickListener(view -> delete(item));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final TextView title;
        final TextView status;
        final LinearProgressIndicator progress;
        final MaterialButton retry;
        final MaterialButton open;
        final ImageButton delete;

        Holder(@NonNull View view) {
            super(view);
            title = view.findViewById(R.id.download_item_title);
            status = view.findViewById(R.id.download_item_status);
            progress = view.findViewById(R.id.download_item_progress);
            retry = view.findViewById(R.id.download_item_retry);
            open = view.findViewById(R.id.download_item_open);
            delete = view.findViewById(R.id.download_item_delete);
        }
    }

    private static final class DownloadItem {
        final long id;
        final String title;
        final String status;
        final int progress;
        final boolean indeterminate;
        final boolean retryable;
        final String url;
        final String blobUri;
        final boolean blob;
        final String mime;
        final long downloadId;

        DownloadItem(long id, String title, String status, int progress,
                     boolean indeterminate, boolean retryable, String url,
                     String blobUri, boolean blobUriBoolean, String mime) {
            this.id = id;
            this.title = title;
            this.status = status;
            this.progress = progress;
            this.indeterminate = indeterminate;
            this.retryable = retryable;
            this.url = url;
            this.blobUri = blobUri;
            this.blob = blobUriBoolean;
            this.downloadId = id;
            this.mime = mime;
        }

    }
}
