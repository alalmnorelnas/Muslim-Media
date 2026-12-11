// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.youtube;

import android.app.DownloadManager;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Environment;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.content.Context;

import androidx.appcompat.app.AlertDialog;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import androidx.media3.common.audio.AudioProcessor;

import org.schabi.newpipe.extractor.exceptions.ExtractionException;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

@androidx.media3.common.util.UnstableApi
public final class SawnYoutubeActivity extends AppCompatActivity {
    public static final String EXTRA_URL = "com.MuslimMedia.ans.youtube.URL";
    private static final String TAG = "SawnYouTube";
    private static final String PREFERENCES_NAME = "sawn_youtube";
    private static final String INVIDIOUS_INSTANCE_KEY = "invidious_instance";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger requestSequence = new AtomicInteger();
    private final ABRepeatLoop abRepeatLoop = new ABRepeatLoop();
    private final Runnable repeatLoopTick = new Runnable() {
        @Override
        public void run() {
            if (player != null && player.isPlaying()
                    && abRepeatLoop.shouldRestart(player.getCurrentPosition())) {
                player.seekTo(abRepeatLoop.getStartMs());
            }
            mainHandler.postDelayed(this, 150);
        }
    };
    private final Runnable sleepTimerTick = new Runnable() {
        @Override
        public void run() {
            long remainingMs = sleepTimerDeadlineMs - SystemClock.elapsedRealtime();
            if (remainingMs <= 0) {
                sleepTimerDeadlineMs = 0;
                if (player != null) {
                    player.pause();
                }
                sleepTimerStatus.setText("انتهى المؤقت، أُوقف التشغيل.");
                return;
            }
            sleepTimerStatus.setText("يتوقف التشغيل بعد " + formatPosition(remainingMs));
            mainHandler.postDelayed(this, Math.min(1000, remainingMs));
        }
    };
    private ExecutorService extractionExecutor;
    private EditText searchInput;
    private TextView statusView;
    private LinearLayout resultsContainer;
    private PlayerView playerView;
    private ExoPlayer player;
    private DownloadManager downloadManager;
    private Button downloadCurrentButton;
    private Button musiclessButton;
    private MusiclessModels musiclessModels;
    private boolean musiclessEnabled;
    private boolean musiclessEngineLoading;
    private String pendingMusiclessUrl;
    private final MusiclessModels.Listener musiclessModelListener =
            this::onMusiclessModelStatusChanged;
    private String invidiousInstance = "";
    private String currentVideoUrl;
    private Button markStartButton;
    private Button markEndButton;
    private Button clearLoopButton;
    private TextView sleepTimerStatus;
    private long sleepTimerDeadlineMs;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        extractionExecutor = Executors.newSingleThreadExecutor();
        invidiousInstance = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
                .getString(INVIDIOUS_INSTANCE_KEY, "");
        downloadManager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        musiclessEnabled = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
                .getBoolean("remove_music_enabled", true);
        musiclessModels = MusiclessModels.get(this);
        musiclessModels.addListener(musiclessModelListener);
        buildScreen();
        createPlayer();

        String sharedUrl = getIntent().getStringExtra(EXTRA_URL);
        if (SawnYoutubeExtractor.isYoutubeUrl(sharedUrl)) {
            searchInput.setText(sharedUrl);
            openVideo(sharedUrl);
        }
    }

    @Override
    protected void onStop() {
        mainHandler.removeCallbacks(repeatLoopTick);
        if (player != null) {
            player.pause();
        }
        super.onStop();
    }

    @Override
    protected void onStart() {
        super.onStart();
        mainHandler.post(repeatLoopTick);
    }

    @Override
    protected void onDestroy() {
        requestSequence.incrementAndGet();
        mainHandler.removeCallbacksAndMessages(null);
        if (extractionExecutor != null) {
            extractionExecutor.shutdownNow();
        }
        if (musiclessModels != null) {
            musiclessModels.removeListener(musiclessModelListener);
        }
        if (playerView != null) {
            playerView.setPlayer(null);
        }
        if (player != null) {
            player.release();
            player = null;
        }
        super.onDestroy();
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(18, 18, 18));
        int padding = dp(12);
        root.setPadding(padding, padding, padding, padding);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        Button backButton = new Button(this);
        backButton.setText("رجوع");
        backButton.setOnClickListener(view -> finish());
        titleRow.addView(backButton, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView title = new TextView(this);
        title.setText("يوتيوب · صَوْن");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setPadding(dp(8), 0, 0, 0);
        titleRow.addView(title, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        root.addView(titleRow);

        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setInputType(InputType.TYPE_CLASS_TEXT);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInput.setHint("ابحث في يوتيوب أو ألصق رابط فيديو");
        searchInput.setTextColor(Color.WHITE);
        searchInput.setHintTextColor(Color.LTGRAY);
        searchRow.addView(searchInput, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Button searchButton = new Button(this);
        searchButton.setText("بحث");
        searchButton.setOnClickListener(view -> submitSearch());
        searchRow.addView(searchButton);
        root.addView(searchRow);
        searchInput.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                submitSearch();
                return true;
            }
            return false;
        });

        LinearLayout libraryActions = new LinearLayout(this);
        libraryActions.setGravity(Gravity.CENTER);
        Button subscriptionsButton = new Button(this);
        subscriptionsButton.setText("اشتراكاتي");
        subscriptionsButton.setOnClickListener(view -> showSubscriptions());
        libraryActions.addView(subscriptionsButton, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Button islamicCatalogButton = new Button(this);
        islamicCatalogButton.setText("قرآن ودروس");
        islamicCatalogButton.setOnClickListener(view -> showIslamicCatalog());
        libraryActions.addView(islamicCatalogButton, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Button downloadsButton = new Button(this);
        downloadsButton.setText("التنزيلات");
        downloadsButton.setOnClickListener(view -> showDownloads());
        libraryActions.addView(downloadsButton, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        root.addView(libraryActions);

        musiclessButton = new Button(this);
        musiclessButton.setOnClickListener(view -> toggleMusicless());
        root.addView(musiclessButton);
        updateMusiclessButton();

        Button invidiousButton = new Button(this);
        invidiousButton.setText("إعداد بديل اختياري (Invidious)");
        invidiousButton.setOnClickListener(view -> showInvidiousSettings());
        root.addView(invidiousButton);

        TextView mahjoobNotice = new TextView(this);
        mahjoobNotice.setText(
                "تنبيه: التصفية الذكية الحالية تعمل في تبويبات WebView فقط، ولا تشمل مشغّل "
                        + "يوتيوب الأصلي في هذه المرحلة.");
        mahjoobNotice.setTextColor(Color.LTGRAY);
        mahjoobNotice.setTextSize(12);
        mahjoobNotice.setPadding(0, dp(4), 0, dp(8));
        root.addView(mahjoobNotice);

        playerView = new PlayerView(this);
        playerView.setUseController(true);
        playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
        playerView.setVisibility(android.view.View.GONE);
        root.addView(playerView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(230)));

        TextView coverageNotice = new TextView(this);
        coverageNotice.setText("تنبيه: تغطية الأشخاص عبر Mahjoob لا تعمل على مشغل يوتيوب الأصلي بعد.");
        coverageNotice.setTextColor(Color.LTGRAY);
        coverageNotice.setTextSize(12);
        root.addView(coverageNotice);

        downloadCurrentButton = new Button(this);
        downloadCurrentButton.setText("تنزيل الفيديو الأصلي");
        downloadCurrentButton.setVisibility(android.view.View.GONE);
        downloadCurrentButton.setOnClickListener(view -> {
            if (currentVideoUrl != null) {
                enqueueVideoDownload(currentVideoUrl, null);
            }
        });
        root.addView(downloadCurrentButton);

        LinearLayout repeatControls = new LinearLayout(this);
        repeatControls.setGravity(Gravity.CENTER);
        markStartButton = new Button(this);
        markStartButton.setText("تحديد A");
        markStartButton.setOnClickListener(view -> markLoopStart());
        repeatControls.addView(markStartButton, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        markEndButton = new Button(this);
        markEndButton.setText("تحديد B");
        markEndButton.setOnClickListener(view -> markLoopEnd());
        repeatControls.addView(markEndButton, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        clearLoopButton = new Button(this);
        clearLoopButton.setText("إلغاء");
        clearLoopButton.setOnClickListener(view -> clearLoop());
        repeatControls.addView(clearLoopButton, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        root.addView(repeatControls);
        updateRepeatControls();

        Button sleepTimerButton = new Button(this);
        sleepTimerButton.setText("مؤقت النوم");
        sleepTimerButton.setOnClickListener(view -> showSleepTimerOptions());
        root.addView(sleepTimerButton);
        sleepTimerStatus = new TextView(this);
        sleepTimerStatus.setTextColor(Color.LTGRAY);
        sleepTimerStatus.setTextSize(12);
        root.addView(sleepTimerStatus);

        statusView = new TextView(this);
        statusView.setText("ابحث عن فيديو أو ألصق رابطه للبدء.");
        statusView.setTextColor(Color.WHITE);
        statusView.setTextSize(14);
        statusView.setPadding(0, dp(8), 0, dp(8));
        root.addView(statusView);

        ScrollView resultsScroll = new ScrollView(this);
        resultsContainer = new LinearLayout(this);
        resultsContainer.setOrientation(LinearLayout.VERTICAL);
        resultsScroll.addView(resultsContainer);
        root.addView(resultsScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        setContentView(root);
    }

    private void createPlayer() {
        DefaultHttpDataSource.Factory httpDataSource = new DefaultHttpDataSource.Factory()
                .setUserAgent(SawnYoutubeExtractor.USER_AGENT)
                .setAllowCrossProtocolRedirects(true);
        DefaultDataSource.Factory dataSource =
                new DefaultDataSource.Factory(this, httpDataSource);
        DefaultRenderersFactory renderersFactory = new DefaultRenderersFactory(this) {
            @Override
            protected AudioSink buildAudioSink(Context context, boolean enableFloatOutput,
                    boolean enableAudioTrackPlaybackParams) {
                MusiclessAudioProcessor audioProcessor =
                        new MusiclessAudioProcessor(context, musiclessEnabled);
                return new DefaultAudioSink.Builder(context)
                        .setEnableFloatOutput(false)
                        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                        .setAudioProcessors(new AudioProcessor[] {audioProcessor})
                        .build();
            }
        };
        player = new ExoPlayer.Builder(this, renderersFactory)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(dataSource))
                .build();
        playerView.setPlayer(player);
        player.addListener(new Player.Listener() {
            @Override
            public void onMediaItemTransition(MediaItem mediaItem, int reason) {
                clearLoop();
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                Log.e(TAG, "YouTube playback failed", error);
                statusView.setText("تعذّر التشغيل: " + error.getErrorCodeName());
            }
        });
    }

    private void markLoopStart() {
        if (player == null || player.getMediaItemCount() == 0) {
            statusView.setText("شغّل فيديو أولًا لتحديد بداية المقطع.");
            return;
        }
        abRepeatLoop.markStart(player.getCurrentPosition());
        updateRepeatControls();
        statusView.setText("تم تحديد بداية المقطع A عند " + formatPosition(abRepeatLoop.getStartMs())
                + ". انتقل إلى النهاية وحدد B.");
    }

    private void markLoopEnd() {
        if (player == null || player.getMediaItemCount() == 0) {
            statusView.setText("شغّل فيديو أولًا لتحديد نهاية المقطع.");
            return;
        }
        if (!abRepeatLoop.markEnd(player.getCurrentPosition())) {
            statusView.setText("حدد A أولًا، واجعل المقطع بين A وB نصف ثانية على الأقل.");
            return;
        }
        updateRepeatControls();
        statusView.setText("يتكرر المقطع من " + formatPosition(abRepeatLoop.getStartMs())
                + " إلى " + formatPosition(abRepeatLoop.getEndMs()) + ".");
    }

    private void clearLoop() {
        abRepeatLoop.clear();
        updateRepeatControls();
    }

    private void showSleepTimerOptions() {
        String[] durations = {"15 دقيقة", "30 دقيقة", "45 دقيقة", "60 دقيقة"};
        new AlertDialog.Builder(this)
                .setTitle("إيقاف التشغيل بعد")
                .setItems(durations, (dialog, which) ->
                        startSleepTimer((which + 1L) * 15 * 60 * 1000))
                .setNeutralButton("إلغاء المؤقت", (dialog, which) -> cancelSleepTimer())
                .setNegativeButton("رجوع", null)
                .show();
    }

    private void startSleepTimer(long durationMs) {
        mainHandler.removeCallbacks(sleepTimerTick);
        sleepTimerDeadlineMs = SystemClock.elapsedRealtime() + durationMs;
        sleepTimerTick.run();
    }

    private void cancelSleepTimer() {
        mainHandler.removeCallbacks(sleepTimerTick);
        sleepTimerDeadlineMs = 0;
        sleepTimerStatus.setText("تم إلغاء مؤقت النوم.");
    }

    private void updateRepeatControls() {
        boolean hasVideo = player != null && player.getMediaItemCount() > 0;
        if (markStartButton != null) {
            markStartButton.setEnabled(hasVideo);
            markEndButton.setEnabled(hasVideo && abRepeatLoop.getStartMs() >= 0);
            clearLoopButton.setEnabled(abRepeatLoop.isEnabled()
                    || abRepeatLoop.getStartMs() >= 0);
        }
    }

    private void submitSearch() {
        String query = searchInput.getText().toString().trim();
        if (query.isEmpty()) {
            statusView.setText("أدخل عبارة بحث أو رابط يوتيوب.");
            return;
        }
        if (SawnYoutubeExtractor.isYoutubeUrl(query)) {
            openVideo(query);
        } else if (query.startsWith("http://") || query.startsWith("https://")) {
            statusView.setText("يدعم هذا التبويب روابط يوتيوب فقط.");
        } else {
            search(query);
        }
    }

    private void search(String query) {
        final int requestId = requestSequence.incrementAndGet();
        resultsContainer.removeAllViews();
        statusView.setText("جارٍ البحث في يوتيوب…");
        extractionExecutor.execute(() -> {
            try {
                List<SawnYoutubeExtractor.VideoResult> results =
                        SawnYoutubeExtractor.search(query);
                mainHandler.post(() -> {
                    if (requestId == requestSequence.get()) {
                        showResults(results);
                    }
                });
            } catch (IOException | ExtractionException | RuntimeException error) {
                Log.e(TAG, "YouTube search failed", error);
                mainHandler.post(() -> {
                    if (requestId == requestSequence.get()) {
                        statusView.setText("تعذّر البحث: " + readableError(error));
                    }
                });
            }
        });
    }

    private void showResults(List<SawnYoutubeExtractor.VideoResult> results) {
        resultsContainer.removeAllViews();
        if (results.isEmpty()) {
            statusView.setText("لم يُعثر على فيديوهات.");
            return;
        }
        statusView.setText("عدد النتائج: " + results.size());
        for (SawnYoutubeExtractor.VideoResult result : results) {
            addVideoResult(result);
        }
    }

    private void addVideoResult(SawnYoutubeExtractor.VideoResult result) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(8), dp(8), dp(8), dp(8));
        card.setBackgroundResource(android.R.drawable.list_selector_background);

        TextView item = new TextView(this);
        String uploader = result.getUploader() == null ? "" : result.getUploader();
        item.setText(result.getTitle() + "\n" + uploader + " · "
                + formatDuration(result.getDurationSeconds()));
        item.setTextColor(Color.WHITE);
        item.setTextSize(16);
        item.setOnClickListener(view -> openVideo(result.getUrl()));
        card.addView(item, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.END);
        String uploaderUrl = result.getUploaderUrl();
        if (isChannelUrl(uploaderUrl)) {
            Button subscribeButton = new Button(this);
            subscribeButton.setText("اشتراك بالقناة");
            subscribeButton.setOnClickListener(view ->
                    addSubscription(result.getUploader(), uploaderUrl));
            actions.addView(subscribeButton);
        }
        Button downloadButton = new Button(this);
        downloadButton.setText("تنزيل الأصل");
        downloadButton.setOnClickListener(view -> enqueueVideoDownload(result.getUrl(), result.getTitle()));
        actions.addView(downloadButton);
        card.addView(actions);
        resultsContainer.addView(card, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private boolean isChannelUrl(String url) {
        try {
            YouTubeSubscriptionStore.normalizeChannelUrl(url);
            return true;
        } catch (IllegalArgumentException invalidUrl) {
            return false;
        }
    }

    private void addSubscription(String name, String url) {
        try {
            YouTubeSubscriptionStore.add(this, name, url);
            statusView.setText("تمت إضافة القناة إلى اشتراكاتك.");
        } catch (IllegalArgumentException | IllegalStateException error) {
            Log.e(TAG, "Could not save YouTube subscription", error);
            statusView.setText("تعذّر حفظ الاشتراك: " + readableError(error));
        }
    }

    private void showSubscriptions() {
        List<YouTubeSubscriptionStore.Subscription> subscriptions;
        try {
            subscriptions = YouTubeSubscriptionStore.getAll(this);
        } catch (IllegalStateException error) {
            Log.e(TAG, "Could not read YouTube subscriptions", error);
            statusView.setText("تعذّر قراءة الاشتراكات المحفوظة.");
            return;
        }
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        if (subscriptions.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("لا توجد اشتراكات محفوظة. أضف قناة من نتائج البحث.");
            empty.setPadding(dp(16), dp(16), dp(16), dp(16));
            list.addView(empty);
        }
        ScrollView scrollView = new ScrollView(this);
        scrollView.addView(list);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("اشتراكات يوتيوب")
                .setView(scrollView)
                .setNegativeButton("إغلاق", null)
                .create();
        for (YouTubeSubscriptionStore.Subscription subscription : subscriptions) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView channel = new TextView(this);
            channel.setText(subscription.getName());
            channel.setTextSize(16);
            channel.setPadding(dp(12), dp(8), dp(8), dp(8));
            channel.setOnClickListener(view -> {
                dialog.dismiss();
                loadChannel(subscription.getUrl());
            });
            row.addView(channel, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            Button remove = new Button(this);
            remove.setText("إزالة");
            remove.setOnClickListener(view -> {
                try {
                    YouTubeSubscriptionStore.remove(this, subscription.getUrl());
                    dialog.dismiss();
                    showSubscriptions();
                } catch (IllegalArgumentException | IllegalStateException error) {
                    Log.e(TAG, "Could not remove YouTube subscription", error);
                    statusView.setText("تعذّرت إزالة الاشتراك.");
                }
            });
            row.addView(remove);
            list.addView(row);
        }
        dialog.show();
    }

    private void loadChannel(String channelUrl) {
        final int requestId = requestSequence.incrementAndGet();
        resultsContainer.removeAllViews();
        statusView.setText("جارٍ تحميل أحدث فيديوهات القناة…");
        extractionExecutor.execute(() -> {
            try {
                SawnYoutubeExtractor.ChannelResult channel =
                        SawnYoutubeExtractor.getChannelVideos(channelUrl);
                mainHandler.post(() -> {
                    if (requestId == requestSequence.get()) {
                        statusView.setText("أحدث فيديوهات: " + channel.getName());
                        showResults(channel.getVideos());
                    }
                });
            } catch (IOException | ExtractionException | RuntimeException error) {
                Log.e(TAG, "Could not load subscribed YouTube channel " + channelUrl, error);
                mainHandler.post(() -> {
                    if (requestId == requestSequence.get()) {
                        statusView.setText("تعذّر تحميل القناة: " + readableError(error));
                    }
                });
            }
        });
    }

    private void showIslamicCatalog() {
        List<IslamicContentCatalog.Entry> entries = IslamicContentCatalog.entries();
        String[] names = new String[entries.size()];
        for (int index = 0; index < entries.size(); index++) {
            names[index] = entries.get(index).getName();
        }
        new AlertDialog.Builder(this)
                .setTitle("قرآن ودروس · بحث يوتيوب")
                .setMessage("هذه قائمة مصادر وعبارات بحث في يوتيوب، وليست كتالوج إضافات.")
                .setItems(names, (dialog, index) -> {
                    String query = entries.get(index).getSearchQuery();
                    searchInput.setText(query);
                    search(query);
                })
                .setNegativeButton("إغلاق", null)
                .show();
    }

    private void enqueueVideoDownload(String videoUrl, String requestedTitle) {
        if (downloadManager == null) {
            statusView.setText("خدمة التنزيل غير متاحة على هذا الجهاز.");
            return;
        }
        statusView.setText("جارٍ تجهيز تنزيل متوافق للفيديو…");
        extractionExecutor.execute(() -> {
            try {
                SawnYoutubeExtractor.DownloadInfo info =
                        SawnYoutubeExtractor.getProgressiveDownloadInfo(videoUrl);
                mainHandler.post(() -> {
                    try {
                        String title = requestedTitle == null || requestedTitle.trim().isEmpty()
                                ? info.getTitle() : requestedTitle;
                        DownloadManager.Request request =
                                new DownloadManager.Request(Uri.parse(info.getUrl()))
                                        .setTitle(title)
                                        .setDescription("نسخة الفيديو الأصلية؛ لا تُزال الموسيقى من التنزيل")
                                        .addRequestHeader("User-Agent",
                                                SawnYoutubeExtractor.USER_AGENT)
                                        .setNotificationVisibility(
                                                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                        .setDestinationInExternalFilesDir(
                                                this, Environment.DIRECTORY_DOWNLOADS,
                                                createDownloadFileName(title, info.getExtension()));
                        if (info.getMimeType() != null) {
                            request.setMimeType(info.getMimeType());
                        }
                        long downloadId = downloadManager.enqueue(request);
                        statusView.setText("بدأ تنزيل الفيديو الأصلي بالموسيقى (رقم "
                                + downloadId + ").");
                    } catch (IllegalArgumentException | IllegalStateException error) {
                        Log.e(TAG, "Could not enqueue YouTube download", error);
                        statusView.setText("تعذّر بدء التنزيل: " + readableError(error));
                    }
                });
            } catch (IOException | ExtractionException | RuntimeException error) {
                Log.e(TAG, "Could not prepare YouTube download for " + videoUrl, error);
                mainHandler.post(() ->
                        statusView.setText("تعذّر تجهيز التنزيل: " + readableError(error)));
            }
        });
    }

    private String createDownloadFileName(String title, String extension) {
        String safeTitle = title == null ? "youtube-video"
                : title.replaceAll("[^\\p{L}\\p{N}._-]", "_");
        if (safeTitle.length() > 80) {
            safeTitle = safeTitle.substring(0, 80);
        }
        String safeExtension = extension == null ? "" : extension.toLowerCase(Locale.ROOT);
        if (!safeExtension.matches("[a-z0-9]{1,8}")) {
            safeExtension = "bin";
        }
        return safeTitle + "-" + System.currentTimeMillis() + "." + safeExtension;
    }

    private void showDownloads() {
        if (downloadManager == null) {
            statusView.setText("خدمة التنزيل غير متاحة على هذا الجهاز.");
            return;
        }
        DownloadManager.Query query = new DownloadManager.Query();
        try (Cursor cursor = downloadManager.query(query)) {
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            if (cursor == null || !cursor.moveToFirst()) {
                TextView empty = new TextView(this);
                empty.setText("لا توجد تنزيلات بعد.");
                empty.setPadding(dp(16), dp(16), dp(16), dp(16));
                list.addView(empty);
            } else {
                do {
                    long id = cursor.getLong(cursor.getColumnIndexOrThrow(
                            DownloadManager.COLUMN_ID));
                    String title = cursor.getString(cursor.getColumnIndexOrThrow(
                            DownloadManager.COLUMN_TITLE));
                    int downloadStatus = cursor.getInt(cursor.getColumnIndexOrThrow(
                            DownloadManager.COLUMN_STATUS));
                    String fileStatus = downloadStatusLabel(downloadStatus);
                    LinearLayout row = new LinearLayout(this);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    TextView item = new TextView(this);
                    item.setText(title + "\n" + fileStatus);
                    item.setPadding(dp(12), dp(8), dp(8), dp(8));
                    item.setOnClickListener(view -> openDownloadedFile(id));
                    row.addView(item, new LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                    Button remove = new Button(this);
                    remove.setText("حذف");
                    remove.setOnClickListener(view -> {
                        downloadManager.remove(id);
                        showDownloads();
                    });
                    row.addView(remove);
                    list.addView(row);
                } while (cursor.moveToNext());
            }
            ScrollView scrollView = new ScrollView(this);
            scrollView.addView(list);
            new AlertDialog.Builder(this)
                    .setTitle("التنزيلات")
                    .setView(scrollView)
                    .setNegativeButton("إغلاق", null)
                    .show();
        } catch (IllegalStateException error) {
            Log.e(TAG, "Could not query YouTube downloads", error);
            statusView.setText("تعذّر قراءة قائمة التنزيلات.");
        }
    }

    private void openDownloadedFile(long id) {
        Uri downloadedFile = downloadManager.getUriForDownloadedFile(id);
        if (downloadedFile == null) {
            statusView.setText("لم يكتمل التنزيل بعد أو تعذّر فتح الملف.");
            return;
        }
        DownloadManager.Query query = new DownloadManager.Query().setFilterById(id);
        String mimeType = "video/*";
        try (Cursor cursor = downloadManager.query(query)) {
            if (cursor != null && cursor.moveToFirst()) {
                String detectedType = cursor.getString(cursor.getColumnIndexOrThrow(
                        DownloadManager.COLUMN_MEDIA_TYPE));
                if (detectedType != null && !detectedType.isEmpty()) {
                    mimeType = detectedType;
                }
            }
        }
        Intent intent = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(downloadedFile, mimeType)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(intent);
        } catch (android.content.ActivityNotFoundException error) {
            Log.w(TAG, "No app can open downloaded video", error);
            statusView.setText("لا يوجد تطبيق لفتح هذا الفيديو.");
        }
    }

    private static String downloadStatusLabel(int status) {
        switch (status) {
            case DownloadManager.STATUS_PENDING:
                return "قيد الانتظار";
            case DownloadManager.STATUS_RUNNING:
                return "جارٍ التنزيل";
            case DownloadManager.STATUS_PAUSED:
                return "متوقف مؤقتًا";
            case DownloadManager.STATUS_SUCCESSFUL:
                return "مكتمل · اضغط للتشغيل";
            case DownloadManager.STATUS_FAILED:
                return "فشل التنزيل";
            default:
                return "حالة غير معروفة";
        }
    }

    private void openVideo(String url) {
        if (!SawnYoutubeExtractor.isYoutubeUrl(url)) {
            statusView.setText("رابط فيديو يوتيوب غير مدعوم.");
            return;
        }
        currentVideoUrl = url;
        if (musiclessEnabled && (musiclessModels.status != MusiclessModels.Status.READY
                || !MusiclessSeparator.isReady())) {
            pendingMusiclessUrl = url;
            musiclessModels.start();
            onMusiclessModelStatusChanged();
            return;
        }
        pendingMusiclessUrl = null;
        clearLoop();
        final int requestId = requestSequence.incrementAndGet();
        final String configuredInstance = invidiousInstance;
        statusView.setText("جارٍ تحميل الفيديو…");
        playerView.setVisibility(android.view.View.VISIBLE);
        downloadCurrentButton.setVisibility(android.view.View.VISIBLE);
        extractionExecutor.execute(() -> {
            try {
                SawnYoutubeExtractor.PlaybackInfo playback =
                        SawnYoutubeExtractor.getPlaybackInfo(url, configuredInstance);
                mainHandler.post(() -> {
                    if (requestId != requestSequence.get() || player == null) {
                        return;
                    }
                    String uploader = playback.getUploader() == null
                            ? "" : " · " + playback.getUploader();
                    statusView.setText(playback.getTitle() + uploader);
                    MediaItem.Builder mediaItem = new MediaItem.Builder()
                            .setUri(playback.getStreamUrl());
                    if (playback.getMimeType() != null) {
                        mediaItem.setMimeType(playback.getMimeType());
                    }
                    player.setMediaItem(mediaItem.build());
                    updateRepeatControls();
                    player.prepare();
                    player.play();
                });
            } catch (IOException | ExtractionException | RuntimeException error) {
                Log.e(TAG, "YouTube video extraction failed for " + url, error);
                mainHandler.post(() -> {
                    if (requestId == requestSequence.get()) {
                        String message = "تعذّر تحميل الفيديو: " + readableError(error);
                        if (configuredInstance.isEmpty()) {
                            message += "\nإذا تعذّر التشغيل المباشر، يمكنك إعداد خادم Invidious "
                                    + "تثق به من الزر أعلاه.";
                        }
                        statusView.setText(message);
                        playerView.setVisibility(android.view.View.GONE);
                    }
                });
            }
        });
    }

    private void toggleMusicless() {
        musiclessEnabled = !musiclessEnabled;
        getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit()
                .putBoolean("remove_music_enabled", musiclessEnabled)
                .apply();
        pendingMusiclessUrl = null;
        updateMusiclessButton();
        String videoUrl = currentVideoUrl;
        requestSequence.incrementAndGet();
        if (playerView != null) {
            playerView.setPlayer(null);
        }
        if (player != null) {
            player.release();
            player = null;
        }
        createPlayer();
        if (videoUrl != null) {
            openVideo(videoUrl);
        } else if (musiclessEnabled) {
            musiclessModels.start();
            onMusiclessModelStatusChanged();
        } else {
            statusView.setText("إزالة الموسيقى متوقفة.");
        }
    }

    private void onMusiclessModelStatusChanged() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        updateMusiclessButton();
        if (musiclessModels.status == MusiclessModels.Status.READY
                && pendingMusiclessUrl != null && !musiclessEngineLoading) {
            musiclessEngineLoading = true;
            MusiclessSeparator.preload(this, new MusiclessSeparator.PreloadCallback() {
                @Override
                public void onReady() {
                    musiclessEngineLoading = false;
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (musiclessEnabled && pendingMusiclessUrl != null) {
                        String readyUrl = pendingMusiclessUrl;
                        pendingMusiclessUrl = null;
                        openVideo(readyUrl);
                    }
                }

                @Override
                public void onFailure(Exception failure) {
                    musiclessEngineLoading = false;
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    Log.e(TAG, "Could not initialize music-separation engine", failure);
                    statusView.setText("تعذّر تهيئة إزالة الموسيقى: " + readableError(failure));
                }
            });
        } else if (musiclessModels.status == MusiclessModels.Status.DOWNLOADING) {
            statusView.setText("جارٍ تنزيل نموذج إزالة الموسيقى: "
                    + musiclessModels.progress + "% · لن يبدأ الفيديو حتى يكتمل.");
        } else if (musiclessModels.status == MusiclessModels.Status.FAILED) {
            Log.e(TAG, "Musicless model download failed: " + musiclessModels.error);
            statusView.setText(musiclessModels.error + " اضغط زر إزالة الموسيقى لإعادة المحاولة.");
        }
    }

    private void updateMusiclessButton() {
        if (musiclessButton == null) {
            return;
        }
        String state = musiclessEnabled ? "مفعّلة" : "متوقفة";
        if (musiclessEnabled && musiclessModels != null
                && musiclessModels.status == MusiclessModels.Status.DOWNLOADING) {
            state += " (" + musiclessModels.progress + "%)";
        }
        musiclessButton.setText("إزالة الموسيقى: " + state);
        musiclessButton.setActivated(musiclessEnabled);
    }

    private void showInvidiousSettings() {
        EditText instanceInput = new EditText(this);
        instanceInput.setSingleLine(true);
        instanceInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        instanceInput.setHint("https://invidious.example");
        instanceInput.setText(invidiousInstance);
        new AlertDialog.Builder(this)
                .setTitle("خادم تشغيل بديل")
                .setMessage("إذا تعذّر تشغيل يوتيوب مباشرة، يمكنك إدخال خادم Invidious. "
                        + "سيستقبل مشغّل الخادم معرّف الفيديو وطلب التشغيل؛ استخدم خادمًا تثق به. "
                        + "لن يُستخدم هذا البديل إلا بعد حفظه.")
                .setView(instanceInput)
                .setPositiveButton("حفظ", (dialog, which) -> {
                    try {
                        invidiousInstance = SawnYoutubeExtractor.normalizeInvidiousInstance(
                                instanceInput.getText().toString());
                        getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit()
                                .putString(INVIDIOUS_INSTANCE_KEY, invidiousInstance)
                                .apply();
                        statusView.setText("تم حفظ الخادم البديل: " + invidiousInstance);
                    } catch (IllegalArgumentException error) {
                        Log.w(TAG, "Invalid Invidious instance URL", error);
                        new AlertDialog.Builder(this)
                                .setTitle("عنوان الخادم غير صالح")
                                .setMessage("أدخل عنوان HTTPS أساسيًا لخادم Invidious.")
                                .setPositiveButton("حسنًا", null)
                                .show();
                    }
                })
                .setNeutralButton("تعطيل", (dialog, which) -> {
                    invidiousInstance = "";
                    getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit()
                            .remove(INVIDIOUS_INSTANCE_KEY)
                            .apply();
                    statusView.setText("تم إيقاف الخادم البديل.");
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private static String readableError(Exception error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? error.getClass().getSimpleName() : message;
    }

    private static String formatDuration(long durationSeconds) {
        if (durationSeconds < 0) {
            return "بث مباشر أو المدة غير متاحة";
        }
        long hours = durationSeconds / 3600;
        long minutes = (durationSeconds % 3600) / 60;
        long seconds = durationSeconds % 60;
        if (hours > 0) {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format("%d:%02d", minutes, seconds);
    }

    private static String formatPosition(long positionMs) {
        long totalSeconds = positionMs / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (hours > 0) {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format("%d:%02d", minutes, seconds);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
