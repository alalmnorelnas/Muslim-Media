// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.youtube;

import android.annotation.SuppressLint;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.MuslimMedia.ans.R;
import com.MuslimMedia.ans.mahjoob.MahjoobThumbnailFilter;
import com.MuslimMedia.ans.ui.AppTheme;
import com.MuslimMedia.ans.ui.ThemeManager;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.MultiTransformation;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** محوّلات القوائم لشاشة صَوْن الجديدة. كلها في ملف واحد لتسهيل النسخ. */
final class SawnAdapters {
    private SawnAdapters() {
    }

    /** يضيف تأثير "الضغط" الناعم على أي عنصر دون منع النقر. */
    @SuppressLint("ClickableViewAccessibility")
    static void addPressEffect(View view) {
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    static String firstLetter(String name) {
        if (name == null) {
            return "؟";
        }
        String trimmed = name.trim();
        return trimmed.isEmpty() ? "؟" : trimmed.substring(0, trimmed.offsetByCodePoints(0, 1));
    }

    static String formatDuration(long seconds) {
        if (seconds < 0) {
            return "مباشر";
        }
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        long s = seconds % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, s)
                : String.format(Locale.US, "%d:%02d", m, s);
    }

    static String formatViews(long views) {
        if (views < 0) {
            return "";
        }
        if (views >= 1_000_000) {
            return String.format(Locale.US, "%.1f مليون مشاهدة", views / 1_000_000.0);
        }
        if (views >= 1_000) {
            return String.format(Locale.US, "%d ألف مشاهدة", views / 1_000);
        }
        return views + " مشاهدة";
    }

    // ------------------------------------------------------------------ الفيديوهات
    interface VideoListener {
        void onOpen(SawnYoutubeExtractor.VideoResult video);

        void onToggleSubscribe(SawnYoutubeExtractor.VideoResult video);

        void onDownload(SawnYoutubeExtractor.VideoResult video);

        boolean isSubscribed(SawnYoutubeExtractor.VideoResult video);
    }

    static final class VideosAdapter extends RecyclerView.Adapter<VideosAdapter.Holder> {
        private final List<SawnYoutubeExtractor.VideoResult> items = new ArrayList<>();
        private final VideoListener listener;
        private String playingUrl;

        VideosAdapter(VideoListener listener) {
            this.listener = listener;
        }

        @SuppressLint("NotifyDataSetChanged")
        void submit(List<SawnYoutubeExtractor.VideoResult> list) {
            items.clear();
            items.addAll(list);
            notifyDataSetChanged();
        }

        @SuppressLint("NotifyDataSetChanged")
        void setPlayingUrl(String url) {
            playingUrl = url;
            notifyDataSetChanged();
        }

        @SuppressLint("NotifyDataSetChanged")
        void refreshSubscriptionIcons() {
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_video, parent, false);
            return new Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            SawnYoutubeExtractor.VideoResult item = items.get(position);
            h.title.setText(item.getTitle());
            String uploader = item.getUploader() == null ? "" : item.getUploader();
            String views = formatViews(item.getViewCount());
            h.meta.setText(views.isEmpty() ? uploader : uploader + " · " + views);
            h.duration.setText(formatDuration(item.getDurationSeconds()));
            h.avatar.setText(firstLetter(uploader));
            if (MahjoobThumbnailFilter.isEnabled(h.thumb.getContext())) {
                Glide.with(h.thumb)
                        .load(item.getThumbnailUrl())
                        .placeholder(new ColorDrawable(Color.BLACK))
                        .error(new ColorDrawable(Color.BLACK))
                        .diskCacheStrategy(DiskCacheStrategy.NONE)
                        .transform(new MultiTransformation<>(
                                new CenterCrop(),
                                new MahjoobThumbnailFilter(h.thumb.getContext(), item.getThumbnailUrl())))
                        .into(h.thumb);
            } else {
                Glide.with(h.thumb).load(item.getThumbnailUrl()).centerCrop().into(h.thumb);
            }

            boolean playing = item.getUrl() != null && item.getUrl().equals(playingUrl);
            h.playingBadge.setVisibility(playing ? View.VISIBLE : View.GONE);
            AppTheme theme = ThemeManager.get(h.itemView.getContext()).theme();
            h.card.setStrokeColor(playing ? theme.primary : theme.stroke);
            float density = h.itemView.getResources().getDisplayMetrics().density;
            h.card.setStrokeWidth(Math.round(density * (playing ? 2.5f : 1f)));

            boolean subscribed = listener.isSubscribed(item);
            h.btnSubscribe.setImageResource(subscribed
                    ? R.drawable.ic_sawn_check_circle : R.drawable.ic_sawn_add_circle);
            h.btnSubscribe.setColorFilter(subscribed ? theme.primary : theme.muted);
            h.btnDownload.setColorFilter(theme.muted);

            h.itemView.setOnClickListener(v -> listener.onOpen(item));
            h.btnSubscribe.setOnClickListener(v -> listener.onToggleSubscribe(item));
            h.btnDownload.setOnClickListener(v -> listener.onDownload(item));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final MaterialCardView card;
            final ImageView thumb;
            final TextView title;
            final TextView meta;
            final TextView duration;
            final TextView avatar;
            final TextView playingBadge;
            final ImageButton btnSubscribe;
            final ImageButton btnDownload;

            Holder(@NonNull View view) {
                super(view);
                card = view.findViewById(R.id.videoCard);
                thumb = view.findViewById(R.id.thumb);
                title = view.findViewById(R.id.title);
                meta = view.findViewById(R.id.meta);
                duration = view.findViewById(R.id.duration);
                avatar = view.findViewById(R.id.avatar);
                playingBadge = view.findViewById(R.id.playingBadge);
                btnSubscribe = view.findViewById(R.id.btnSubscribe);
                btnDownload = view.findViewById(R.id.btnDownload);
                addPressEffect(view);
            }
        }
    }

    // ------------------------------------------------------------------ القنوات
    interface ChannelListener {
        void onOpen(YouTubeSubscriptionStore.Subscription subscription);

        void onRemove(YouTubeSubscriptionStore.Subscription subscription);
    }

    static final class ChannelsAdapter extends RecyclerView.Adapter<ChannelsAdapter.Holder> {
        private final List<YouTubeSubscriptionStore.Subscription> items = new ArrayList<>();
        private final ChannelListener listener;

        ChannelsAdapter(ChannelListener listener) {
            this.listener = listener;
        }

        @SuppressLint("NotifyDataSetChanged")
        void submit(List<YouTubeSubscriptionStore.Subscription> list) {
            items.clear();
            items.addAll(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_channel, parent, false);
            return new Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            YouTubeSubscriptionStore.Subscription item = items.get(position);
            h.name.setText(item.getName());
            h.avatar.setText(firstLetter(item.getName()));
            h.itemView.setOnClickListener(v -> listener.onOpen(item));
            h.btnRemove.setOnClickListener(v -> listener.onRemove(item));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final TextView name;
            final TextView avatar;
            final ImageButton btnRemove;

            Holder(@NonNull View view) {
                super(view);
                name = view.findViewById(R.id.name);
                avatar = view.findViewById(R.id.avatar);
                btnRemove = view.findViewById(R.id.btnRemove);
                addPressEffect(view);
            }
        }
    }

    // ------------------------------------------------------------------ التنزيلات
    static final class DownloadItem {
        final long id;
        final String title;
        final String statusLabel;
        final int progressPercent; // -1 = لا يُعرض شريط تقدّم
        final boolean indeterminate;

        DownloadItem(long id, String title, String statusLabel, int progressPercent,
                boolean indeterminate) {
            this.id = id;
            this.title = title;
            this.statusLabel = statusLabel;
            this.progressPercent = progressPercent;
            this.indeterminate = indeterminate;
        }
    }

    interface DownloadListener {
        void onOpen(long id);

        void onDelete(long id);
    }

    static final class DownloadsAdapter extends RecyclerView.Adapter<DownloadsAdapter.Holder> {
        private final List<DownloadItem> items = new ArrayList<>();
        private final DownloadListener listener;

        DownloadsAdapter(DownloadListener listener) {
            this.listener = listener;
        }

        @SuppressLint("NotifyDataSetChanged")
        void submit(List<DownloadItem> list) {
            items.clear();
            items.addAll(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_download, parent, false);
            return new Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            DownloadItem item = items.get(position);
            h.title.setText(item.title);
            h.status.setText(item.statusLabel);
            if (item.progressPercent >= 0 || item.indeterminate) {
                h.progress.setVisibility(View.VISIBLE);
                if (item.indeterminate) {
                    h.progress.setIndeterminate(true);
                } else {
                    h.progress.setIndeterminate(false);
                    h.progress.setProgressCompat(item.progressPercent, false);
                }
            } else {
                h.progress.setVisibility(View.GONE);
            }
            h.itemView.setOnClickListener(v -> listener.onOpen(item.id));
            h.btnDelete.setOnClickListener(v -> listener.onDelete(item.id));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final TextView title;
            final TextView status;
            final LinearProgressIndicator progress;
            final ImageButton btnDelete;

            Holder(@NonNull View view) {
                super(view);
                title = view.findViewById(R.id.title);
                status = view.findViewById(R.id.status);
                progress = view.findViewById(R.id.progress);
                btnDelete = view.findViewById(R.id.btnDelete);
                addPressEffect(view);
            }
        }
    }
}
