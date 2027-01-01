// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.youtube;

import android.app.DownloadManager;
import android.app.PictureInPictureParams;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Rational;
import android.text.InputType;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.MuslimMedia.ans.R;
import com.MuslimMedia.ans.crash.CrashActivity;
import com.MuslimMedia.ans.crash.CrashReporter;
import com.MuslimMedia.ans.mahjoob.MahjoobManager;
import com.MuslimMedia.ans.mahjoob.MahjoobSettings;
import com.MuslimMedia.ans.media.AppMediaController;
import com.MuslimMedia.ans.ui.ThemeManager;
import com.MuslimMedia.ans.ui.Themed;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import org.schabi.newpipe.extractor.exceptions.ExtractionException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * شاشة صَوْن · يوتيوب (تصميم Material 3 الجديد).
 *
 * منطق التشغيل وإزالة الموسيقى والتكرار A-B والتنزيل كما هو من النسخة السابقة؛
 * الذي تغيّر هو الواجهة بالكامل (XML بدل الأزرار المبنية بالكود) + قوائم RecyclerView
 * مع صور مصغّرة وتبويبات سفلية وأنيميشن.
 */
@androidx.media3.common.util.UnstableApi
public final class SawnYoutubeActivity extends AppCompatActivity implements Themed {
    public static final String EXTRA_URL = "com.MuslimMedia.ans.youtube.URL";
    private static final String TAG = "SawnYouTube";
    private static final String PREFERENCES_NAME = "sawn_youtube";
    private static final String INVIDIOUS_INSTANCE_KEY = "invidious_instance";

    private static final int TAB_EXPLORE = 0;
    private static final int TAB_SUBS = 1;
    private static final int TAB_DOWNLOADS = 2;
    private static final int TAB_SETTINGS = 3;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    /** عدّاد طلبات القوائم (بحث/قناة) — منفصل عن التشغيل حتى لا يُلغي أحدهما الآخر. */
    private final AtomicInteger listSequence = new AtomicInteger();
    /** عدّاد طلبات التشغيل. */
    private final AtomicInteger playSequence = new AtomicInteger();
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
                chipSleep.setText("مؤقت النوم");
                return;
            }
            String left = formatPosition(remainingMs);
            sleepTimerStatus.setText("يتوقف التشغيل بعد " + left);
            chipSleep.setText("النوم · " + left);
            mainHandler.postDelayed(this, Math.min(1000, remainingMs));
        }
    };
    private final Runnable downloadsRefreshTick = new Runnable() {
        @Override
        public void run() {
            if (currentTab != TAB_DOWNLOADS) {
                return;
            }
            refreshDownloads();
            mainHandler.postDelayed(this, 1500);
        }
    };

    private ExecutorService extractionExecutor;
    private DownloadManager downloadManager;
    private ExoPlayer player;
    private final AppMediaController.Delegate mediaDelegate = new AppMediaController.Delegate() {
        @Override public void togglePlayback() {
            if (player == null) return;
            if (player.isPlaying()) player.pause(); else player.play();
            AppMediaController.update(SawnYoutubeActivity.this,
                    nowPlaying == null ? "تشغيل يوتيوب" : nowPlaying.getText().toString(),
                    player.isPlaying());
        }
        @Override public void seekForward() {
            if (player != null) player.seekTo(Math.min(player.getDuration(),
                    player.getCurrentPosition() + 15000));
        }
        @Override public void seekBack() {
            if (player != null) player.seekTo(Math.max(0, player.getCurrentPosition() - 15000));
        }
        @Override public void stopPlayback() {
            if (player != null) player.stop();
            AppMediaController.stopPodcast(SawnYoutubeActivity.this);
        }
        @Override public boolean isPlaying() {
            return player != null && player.isPlaying();
        }
        @Override public String title() {
            return nowPlaying == null ? "تشغيل يوتيوب" : nowPlaying.getText().toString();
        }
    };
    private MusiclessModels musiclessModels;
    private boolean musiclessEnabled;
    private boolean musiclessEngineLoading;
    private boolean updatingMusiclessUi;
    private String pendingMusiclessUrl;
    private final MusiclessModels.Listener musiclessModelListener =
            this::onMusiclessModelStatusChanged;
    private String invidiousInstance = "";
    private String currentVideoUrl;
    private long sleepTimerDeadlineMs;
    private int currentTab = TAB_EXPLORE;
    private String statusErrorReportPath;

    // الواجهة
    private PlayerView playerView;
    private TextView sawnVideoFilterOverlay;
    private MaterialCardView playerCard;
    private View playerLoading;
    private TextView nowPlaying;
    private HorizontalScrollView playerToolsScroll;
    private SawnNativeMahjoobFilter sawnNativeMahjoobFilter;
    private Chip chipMusicless;
    private Chip chipMarkA;
    private Chip chipMarkB;
    private boolean pipActive;
    private Chip chipClearLoop;
    private Chip chipSleep;
    private Chip chipDownload;
    private EditText searchInput;
    private ChipGroup categoryChips;
    private TextView statusView;
    private RecyclerView videosRecycler;
    private View listLoading;
    private View explorePanel;
    private View subsPanel;
    private View downloadsPanel;
    private View settingsPanel;
    private RecyclerView subsRecycler;
    private TextView subsEmpty;
    private RecyclerView downloadsRecycler;
    private TextView downloadsEmpty;
    private MaterialSwitch switchMusicless;
    private TextView musiclessStatus;
    private LinearProgressIndicator musiclessProgress;
    private TextView sleepTimerStatus;
    private TextView invidiousStatus;
    private BottomNavigationView bottomNav;

    private SawnAdapters.VideosAdapter videosAdapter;
    private SawnAdapters.ChannelsAdapter channelsAdapter;
    private SawnAdapters.DownloadsAdapter downloadsAdapter;

    // ------------------------------------------------------------------ دورة الحياة
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ThemeManager.applyTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sawn_youtube);

        extractionExecutor = Executors.newFixedThreadPool(2);
        SharedPreferences prefs = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE);
        invidiousInstance = prefs.getString(INVIDIOUS_INSTANCE_KEY, "");
        downloadManager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        musiclessEnabled = prefs.getBoolean("remove_music_enabled", true);
        musiclessModels = MusiclessModels.get(this);
        musiclessModels.addListener(musiclessModelListener);

        bindViews();
        sawnNativeMahjoobFilter = new SawnNativeMahjoobFilter(this, playerView, sawnVideoFilterOverlay);
        SharedPreferences mahjoobPreferences = getSharedPreferences("sv", MODE_PRIVATE);
        MahjoobSettings.Mode mahjoobMode = MahjoobSettings.readMode(mahjoobPreferences);
        if (mahjoobMode != MahjoobSettings.Mode.OFF) {
            MahjoobManager.getInstance(this).initialize(
                    mahjoobMode.targetGender(),
                    MahjoobSettings.readStrict(mahjoobPreferences),
                    null);
        }
        setupSearch();
        setupLists();
        setupCategories();
        setupPlayerTools();
        setupSettings();
        setupBottomNav();
        setupBackHandling();
        createPlayer();
        updateMusiclessUi();
        updateRepeatControls();
        updateInvidiousStatus();
        runEntranceAnimation();

        String sharedUrl = getIntent().getStringExtra(EXTRA_URL);
        if (SawnYoutubeExtractor.isYoutubeUrl(sharedUrl)) {
            searchInput.setText(sharedUrl);
            openVideo(sharedUrl);
        } else {
            loadHome();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        mainHandler.post(repeatLoopTick);
        if (playerCard != null && playerCard.getVisibility() == View.VISIBLE
                && sawnNativeMahjoobFilter != null) {
            sawnNativeMahjoobFilter.reinitializeIfNeeded();
        }
        if (currentTab == TAB_DOWNLOADS) {
            mainHandler.post(downloadsRefreshTick);
        }
    }

    @Override
    protected void onStop() {
        mainHandler.removeCallbacks(repeatLoopTick);
        mainHandler.removeCallbacks(downloadsRefreshTick);
        if (sawnNativeMahjoobFilter != null) {
            sawnNativeMahjoobFilter.stop();
        }
        boolean wasPlaying = player != null && player.isPlaying();
        if (!pipActive && wasPlaying) {
            AppMediaController.startPodcast(this,
                    nowPlaying == null ? "تشغيل يوتيوب" : nowPlaying.getText().toString());
        }
        super.onStop();
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT < 26
                || !AppMediaController.isPipEnabled(this)
                || player == null
                || !player.isPlaying()
                || playerView == null) {
            return;
        }
        pipActive = true;
        AppMediaController.setPipActive(true);
        int width = Math.max(1, playerView.getWidth());
        int height = Math.max(1, playerView.getHeight());
        PictureInPictureParams params = new PictureInPictureParams.Builder()
                .setAspectRatio(new Rational(width, height))
                .build();
        try {
            enterPictureInPictureMode(params);
        } catch (RuntimeException ignored) {
            pipActive = false;
            AppMediaController.setPipActive(false);
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode,
            android.content.res.Configuration newConfig) {
        if (Build.VERSION.SDK_INT >= 26) {
            super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        }
        pipActive = isInPictureInPictureMode;
        AppMediaController.setPipActive(isInPictureInPictureMode);
        if (isInPictureInPictureMode) {
            AppMediaController.stopPodcast(this);
        }
    }

    @Override
    protected void onDestroy() {
        playSequence.incrementAndGet();
        listSequence.incrementAndGet();
        mainHandler.removeCallbacksAndMessages(null);
        AppMediaController.stopPodcast(this);
        AppMediaController.clearDelegate(mediaDelegate);
        AppMediaController.setPipActive(false);
        if (sawnNativeMahjoobFilter != null) {
            sawnNativeMahjoobFilter.close();
        }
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

    @Override
    public void finish() {
        super.finish();
        // رجوع ناعم إلى الشاشة الرئيسية بدل الانتقال الحاد
        overridePendingTransition(R.anim.sawn_fade_in, R.anim.sawn_exit);
    }

    // ------------------------------------------------------------------ ربط الواجهة
    private void bindViews() {
        playerView = findViewById(R.id.playerView);
        sawnVideoFilterOverlay = findViewById(R.id.sawnVideoFilterOverlay);
        playerCard = findViewById(R.id.playerCard);
        playerLoading = findViewById(R.id.playerLoading);
        nowPlaying = findViewById(R.id.nowPlaying);
        playerToolsScroll = findViewById(R.id.playerToolsScroll);
        chipMusicless = findViewById(R.id.chipMusicless);
        chipMarkA = findViewById(R.id.chipMarkA);
        chipMarkB = findViewById(R.id.chipMarkB);
        chipClearLoop = findViewById(R.id.chipClearLoop);
        chipSleep = findViewById(R.id.chipSleep);
        chipDownload = findViewById(R.id.chipDownload);
        searchInput = findViewById(R.id.searchInput);
        categoryChips = findViewById(R.id.categoryChips);
        statusView = findViewById(R.id.statusView);
        videosRecycler = findViewById(R.id.videosRecycler);
        listLoading = findViewById(R.id.listLoading);
        explorePanel = findViewById(R.id.explorePanel);
        subsPanel = findViewById(R.id.subsPanel);
        downloadsPanel = findViewById(R.id.downloadsPanel);
        settingsPanel = findViewById(R.id.settingsPanel);
        subsRecycler = findViewById(R.id.subsRecycler);
        subsEmpty = findViewById(R.id.subsEmpty);
        downloadsRecycler = findViewById(R.id.downloadsRecycler);
        downloadsEmpty = findViewById(R.id.downloadsEmpty);
        switchMusicless = findViewById(R.id.switchMusicless);
        musiclessStatus = findViewById(R.id.musiclessStatus);
        musiclessProgress = findViewById(R.id.musiclessProgress);
        sleepTimerStatus = findViewById(R.id.sleepTimerStatus);
        invidiousStatus = findViewById(R.id.invidiousStatus);
        bottomNav = findViewById(R.id.bottomNav);

        findViewById(R.id.btnBack).setOnClickListener(view -> finish());
    }

    private void runEntranceAnimation() {
        View[] views = {
                findViewById(R.id.headerRow),
                findViewById(R.id.searchBar),
                findViewById(R.id.chipsScroll),
                statusView
        };
        for (int i = 0; i < views.length; i++) {
            View view = views[i];
            view.setAlpha(0f);
            view.setTranslationY(dp(18));
            view.animate().alpha(1f).translationY(0f)
                    .setStartDelay(60L * i).setDuration(380L).start();
        }
        // ابدأ من اليمين (اتجاه القراءة العربي)
        scrollToRight(findViewById(R.id.chipsScroll));
    }

    private void scrollToRight(final View scroll) {
        scroll.post(() -> ((HorizontalScrollView) scroll).fullScroll(View.FOCUS_RIGHT));
    }

    private void setupBackHandling() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (currentTab != TAB_EXPLORE) {
                    bottomNav.setSelectedItemId(R.id.nav_explore);
                } else if (playerCard.getVisibility() == View.VISIBLE) {
                    hidePlayer();
                } else {
                    finish();
                }
            }
        });
    }

    // ------------------------------------------------------------------ البحث والفئات
    private void setupSearch() {
        searchInput.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                submitSearch();
                return true;
            }
            return false;
        });
        findViewById(R.id.btnSearch).setOnClickListener(view -> submitSearch());
    }

    private void setupCategories() {
        List<IslamicContentCatalog.Entry> entries = IslamicContentCatalog.entries();
        LayoutInflater inflater = LayoutInflater.from(this);
        // نضيفها بترتيب معكوس: أول عنصر يظهر في أقصى اليمين
        for (int index = entries.size() - 1; index >= 0; index--) {
            IslamicContentCatalog.Entry entry = entries.get(index);
            Chip chip = (Chip) inflater.inflate(R.layout.item_category_chip, categoryChips, false);
            chip.setId(View.generateViewId());
            chip.setText(entry.getName());
            chip.setTag(entry.getSearchQuery());
            categoryChips.addView(chip);
        }
        categoryChips.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) {
                return;
            }
            Chip chip = group.findViewById(checkedIds.get(0));
            if (chip != null && chip.getTag() instanceof String) {
                String query = (String) chip.getTag();
                searchInput.setText(query);
                search(query);
            }
        });
    }

    /** الصفحة الرئيسية: أول فئة (تلاوات القرآن) تُحمَّل تلقائيًا. */
    private void loadHome() {
        if (categoryChips.getChildCount() > 0) {
            // أول فئة = آخر عنصر مُضاف (أقصى اليمين)
            View first = categoryChips.getChildAt(categoryChips.getChildCount() - 1);
            categoryChips.check(first.getId());
        }
    }

    private void submitSearch() {
        String query = searchInput.getText().toString().trim();
        hideKeyboard();
        if (query.isEmpty()) {
            setStatus("أدخل عبارة بحث أو رابط يوتيوب.");
            return;
        }
        if (SawnYoutubeExtractor.isYoutubeUrl(query)) {
            openVideo(query);
        } else if (query.startsWith("http://") || query.startsWith("https://")) {
            setStatus("يدعم هذا التبويب روابط يوتيوب فقط.");
        } else {
            categoryChips.clearCheck();
            search(query);
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
        }
    }

    private void setStatus(String text) {
        statusErrorReportPath = null;
        statusView.setOnClickListener(null);
        statusView.setClickable(false);
        statusView.setBackgroundResource(R.drawable.bg_status);
        statusView.setText(text);
        statusView.setVisibility(text == null || text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** يعرض الخطأ بلون أحمر ويحفظ له تقريرًا مفصّلًا يُفتح بالضغط على الرسالة. */
    private void setErrorStatus(String text, String where, Throwable error) {
        java.io.File report = CrashReporter.reportHandled(this, where, error);
        statusErrorReportPath = report.getAbsolutePath();
        statusView.setText(text + "\n⚠ اضغط هنا لعرض تقرير الخطأ ومشاركته");
        statusView.setBackgroundResource(R.drawable.bg_status_error);
        statusView.setVisibility(View.VISIBLE);
        statusView.setClickable(true);
        statusView.setOnClickListener(view -> openErrorReport(statusErrorReportPath));
    }

    private void openErrorReport(@Nullable String path) {
        Intent intent = new Intent(this, CrashActivity.class);
        if (path != null) {
            intent.putExtra(CrashReporter.EXTRA_REPORT_PATH, path);
        }
        startActivity(intent);
    }

    // ------------------------------------------------------------------ القوائم
    private void setupLists() {
        videosAdapter = new SawnAdapters.VideosAdapter(new SawnAdapters.VideoListener() {
            @Override
            public void onOpen(SawnYoutubeExtractor.VideoResult video) {
                openVideo(video.getUrl());
            }

            @Override
            public void onToggleSubscribe(SawnYoutubeExtractor.VideoResult video) {
                toggleSubscription(video);
            }

            @Override
            public void onDownload(SawnYoutubeExtractor.VideoResult video) {
                enqueueVideoDownload(video.getUrl(), video.getTitle());
            }

            @Override
            public boolean isSubscribed(SawnYoutubeExtractor.VideoResult video) {
                return isChannelSubscribed(video.getUploaderUrl());
            }
        });
        videosRecycler.setLayoutManager(new LinearLayoutManager(this));
        videosRecycler.setAdapter(videosAdapter);

        channelsAdapter = new SawnAdapters.ChannelsAdapter(new SawnAdapters.ChannelListener() {
            @Override
            public void onOpen(YouTubeSubscriptionStore.Subscription subscription) {
                bottomNav.setSelectedItemId(R.id.nav_explore);
                categoryChips.clearCheck();
                loadChannel(subscription.getUrl());
            }

            @Override
            public void onRemove(YouTubeSubscriptionStore.Subscription subscription) {
                try {
                    YouTubeSubscriptionStore.remove(SawnYoutubeActivity.this,
                            subscription.getUrl());
                    refreshSubscriptions();
                    videosAdapter.refreshSubscriptionIcons();
                } catch (IllegalArgumentException | IllegalStateException error) {
                    Log.e(TAG, "Could not remove YouTube subscription", error);
                    setStatus("تعذّرت إزالة الاشتراك.");
                }
            }
        });
        subsRecycler.setLayoutManager(new LinearLayoutManager(this));
        subsRecycler.setAdapter(channelsAdapter);

        downloadsAdapter = new SawnAdapters.DownloadsAdapter(new SawnAdapters.DownloadListener() {
            @Override
            public void onOpen(long id) {
                openDownloadedFile(id);
            }

            @Override
            public void onDelete(long id) {
                if (downloadManager != null) {
                    downloadManager.remove(id);
                    refreshDownloads();
                }
            }
        });
        downloadsRecycler.setLayoutManager(new LinearLayoutManager(this));
        downloadsRecycler.setAdapter(downloadsAdapter);
    }

    private void setListLoading(boolean loading) {
        listLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
    }

    private void search(String query) {
        CrashReporter.breadcrumb("youtube.search \"" + query + "\"");
        final int requestId = listSequence.incrementAndGet();
        videosAdapter.submit(Collections.<SawnYoutubeExtractor.VideoResult>emptyList());
        setListLoading(true);
        setStatus("جارٍ البحث في يوتيوب…");
        extractionExecutor.execute(() -> {
            try {
                List<SawnYoutubeExtractor.VideoResult> results =
                        SawnYoutubeExtractor.search(query);
                mainHandler.post(() -> {
                    if (requestId == listSequence.get()) {
                        showResults(results, null);
                    }
                });
            } catch (Throwable error) {
                Log.e(TAG, "YouTube search failed", error);
                mainHandler.post(() -> {
                    if (requestId == listSequence.get()) {
                        setListLoading(false);
                        setErrorStatus("تعذّر البحث: " + readableError(error), "youtube.search", error);
                    }
                });
            }
        });
    }

    private void showResults(List<SawnYoutubeExtractor.VideoResult> results, String headline) {
        setListLoading(false);
        videosAdapter.submit(results);
        if (results.isEmpty()) {
            setStatus("لم يُعثر على فيديوهات.");
            return;
        }
        setStatus(headline != null ? headline : "عدد النتائج: " + results.size());
        videosRecycler.scheduleLayoutAnimation();
    }

    private void loadChannel(String channelUrl) {
        final int requestId = listSequence.incrementAndGet();
        videosAdapter.submit(Collections.<SawnYoutubeExtractor.VideoResult>emptyList());
        setListLoading(true);
        setStatus("جارٍ تحميل أحدث فيديوهات القناة…");
        extractionExecutor.execute(() -> {
            try {
                SawnYoutubeExtractor.ChannelResult channel =
                        SawnYoutubeExtractor.getChannelVideos(channelUrl);
                mainHandler.post(() -> {
                    if (requestId == listSequence.get()) {
                        showResults(channel.getVideos(), "أحدث فيديوهات: " + channel.getName());
                    }
                });
            } catch (Throwable error) {
                Log.e(TAG, "Could not load subscribed YouTube channel " + channelUrl, error);
                mainHandler.post(() -> {
                    if (requestId == listSequence.get()) {
                        setListLoading(false);
                        setErrorStatus("تعذّر تحميل القناة: " + readableError(error), "youtube.loadChannel", error);
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------ الاشتراكات
    private boolean isChannelUrl(String url) {
        try {
            YouTubeSubscriptionStore.normalizeChannelUrl(url);
            return true;
        } catch (IllegalArgumentException invalidUrl) {
            return false;
        }
    }

    private boolean isChannelSubscribed(String url) {
        if (url == null || !isChannelUrl(url)) {
            return false;
        }
        try {
            String normalized = YouTubeSubscriptionStore.normalizeChannelUrl(url);
            for (YouTubeSubscriptionStore.Subscription item
                    : YouTubeSubscriptionStore.getAll(this)) {
                if (item.getUrl().equalsIgnoreCase(normalized)) {
                    return true;
                }
            }
        } catch (IllegalArgumentException | IllegalStateException ignored) {
            // بيانات تالفة: نعتبر القناة غير مشترَك بها
        }
        return false;
    }

    private void toggleSubscription(SawnYoutubeExtractor.VideoResult video) {
        String url = video.getUploaderUrl();
        if (url == null || !isChannelUrl(url)) {
            setStatus("لا يتوفر رابط قناة لهذا الفيديو.");
            return;
        }
        try {
            if (isChannelSubscribed(url)) {
                YouTubeSubscriptionStore.remove(this, url);
                setStatus("أُلغي الاشتراك بالقناة.");
            } else {
                YouTubeSubscriptionStore.add(this, video.getUploader(), url);
                setStatus("تمت إضافة القناة إلى اشتراكاتك.");
            }
            videosAdapter.refreshSubscriptionIcons();
        } catch (IllegalArgumentException | IllegalStateException error) {
            Log.e(TAG, "Could not update YouTube subscription", error);
            setStatus("تعذّر تحديث الاشتراك: " + readableError(error));
        }
    }

    private void refreshSubscriptions() {
        try {
            List<YouTubeSubscriptionStore.Subscription> subscriptions =
                    YouTubeSubscriptionStore.getAll(this);
            channelsAdapter.submit(subscriptions);
            subsEmpty.setVisibility(subscriptions.isEmpty() ? View.VISIBLE : View.GONE);
            subsRecycler.scheduleLayoutAnimation();
        } catch (IllegalStateException error) {
            Log.e(TAG, "Could not read YouTube subscriptions", error);
            channelsAdapter.submit(new ArrayList<YouTubeSubscriptionStore.Subscription>());
            subsEmpty.setText("تعذّر قراءة الاشتراكات المحفوظة.");
            subsEmpty.setVisibility(View.VISIBLE);
        }
    }

    // ------------------------------------------------------------------ التبويبات السفلية
    /** ألوان الشريط السفلي من الثيم (برمجيًا لتفادي أخطاء attrs داخل مكوّن Material). */
    private void styleBottomNav() {
        com.MuslimMedia.ans.ui.AppTheme t = ThemeManager.get(this).theme();
        android.content.res.ColorStateList states = new android.content.res.ColorStateList(
                new int[][] {{android.R.attr.state_checked}, {}}, new int[] {t.primary, t.muted});
        bottomNav.setBackgroundColor(t.bg1);
        bottomNav.setItemIconTintList(states);
        bottomNav.setItemTextColor(states);
        bottomNav.setItemActiveIndicatorColor(android.content.res.ColorStateList.valueOf(t.indicator));
    }

    private void setupBottomNav() {
        styleBottomNav();
        bottomNav.setSelectedItemId(R.id.nav_explore);
        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_explore) {
                selectTab(TAB_EXPLORE);
            } else if (id == R.id.nav_subs) {
                selectTab(TAB_SUBS);
            } else if (id == R.id.nav_downloads) {
                selectTab(TAB_DOWNLOADS);
            } else if (id == R.id.nav_settings) {
                selectTab(TAB_SETTINGS);
            }
            return true;
        });
    }

    private void selectTab(int tab) {
        currentTab = tab;
        View[] panels = {explorePanel, subsPanel, downloadsPanel, settingsPanel};
        for (int index = 0; index < panels.length; index++) {
            View panel = panels[index];
            if (index == tab) {
                if (panel.getVisibility() != View.VISIBLE) {
                    panel.setAlpha(0f);
                    panel.setTranslationY(dp(14));
                    panel.setVisibility(View.VISIBLE);
                    panel.animate().alpha(1f).translationY(0f).setDuration(240L).start();
                }
            } else {
                panel.animate().cancel();
                panel.setAlpha(1f);
                panel.setTranslationY(0f);
                panel.setVisibility(View.GONE);
            }
        }
        mainHandler.removeCallbacks(downloadsRefreshTick);
        if (tab == TAB_SUBS) {
            refreshSubscriptions();
        } else if (tab == TAB_DOWNLOADS) {
            refreshDownloads();
            mainHandler.postDelayed(downloadsRefreshTick, 1500);
        }
    }

    // ------------------------------------------------------------------ المشغّل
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
        AppMediaController.setDelegate(mediaDelegate);
        playerView.setPlayer(player);
        player.addListener(new Player.Listener() {
            @Override
            public void onMediaItemTransition(MediaItem mediaItem, int reason) {
                clearLoop();
                if (sawnNativeMahjoobFilter != null) {
                    sawnNativeMahjoobFilter.resetPrebuffer();
                }
            }

            @Override
            public void onPositionDiscontinuity(Player.PositionInfo oldPosition,
                    Player.PositionInfo newPosition, int reason) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK
                        && sawnNativeMahjoobFilter != null) {
                    sawnNativeMahjoobFilter.resetPrebuffer();
                }
            }

            @Override
            public void onPlaybackStateChanged(int playbackState) {
                CrashReporter.breadcrumb("player state=" + playbackState);
                boolean buffering = playbackState == Player.STATE_BUFFERING;
                playerLoading.setVisibility(buffering ? View.VISIBLE : View.GONE);
                if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED
                        || playbackState == Player.STATE_IDLE) {
                    AppMediaController.update(SawnYoutubeActivity.this,
                            nowPlaying == null ? "تشغيل يوتيوب" : nowPlaying.getText().toString(),
                            player != null && player.isPlaying());
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                Log.e(TAG, "YouTube playback failed", error);
                playerLoading.setVisibility(View.GONE);
                setErrorStatus("تعذّر التشغيل: " + error.getErrorCodeName(), "youtube.player.onPlayerError", error);
            }
        });
    }

    private void showPlayer() {
        if (playerCard.getVisibility() != View.VISIBLE) {
            // نسبة 16:9 حسب عرض الشاشة
            int width = getResources().getDisplayMetrics().widthPixels - dp(32);
            playerCard.getLayoutParams().height = Math.round(width * 9f / 16f);
            playerCard.setAlpha(0f);
            playerCard.setTranslationY(-dp(20));
            playerCard.setVisibility(View.VISIBLE);
            playerCard.animate().alpha(1f).translationY(0f).setDuration(320L).start();
        }
        nowPlaying.setVisibility(View.VISIBLE);
        if (playerToolsScroll.getVisibility() != View.VISIBLE) {
            playerToolsScroll.setAlpha(0f);
            playerToolsScroll.setVisibility(View.VISIBLE);
            playerToolsScroll.animate().alpha(1f).setDuration(320L).start();
            scrollToRight(playerToolsScroll);
        }
    }

    private void hidePlayer() {
        playSequence.incrementAndGet();
        if (sawnNativeMahjoobFilter != null) {
            sawnNativeMahjoobFilter.stop();
        }
        if (player != null) {
            player.stop();
            player.clearMediaItems();
        }
        currentVideoUrl = null;
        pendingMusiclessUrl = null;
        playerCard.setVisibility(View.GONE);
        nowPlaying.setVisibility(View.GONE);
        playerToolsScroll.setVisibility(View.GONE);
        playerLoading.setVisibility(View.GONE);
        videosAdapter.setPlayingUrl(null);
        clearLoop();
    }

    private void openVideo(String url) {
        if (!SawnYoutubeExtractor.isYoutubeUrl(url)) {
            setStatus("رابط فيديو يوتيوب غير مدعوم.");
            return;
        }
        if (sawnNativeMahjoobFilter != null) {
            sawnNativeMahjoobFilter.reinitializeIfNeeded();
        }
        CrashReporter.breadcrumb("youtube.openVideo " + url + " (musicless=" + musiclessEnabled + ")");
        currentVideoUrl = url;
        videosAdapter.setPlayingUrl(url);
        showPlayer();
        if (musiclessEnabled && (musiclessModels.status != MusiclessModels.Status.READY
                || !MusiclessSeparator.isReady())) {
            pendingMusiclessUrl = url;
            nowPlaying.setText("جارٍ تجهيز إزالة الموسيقى…");
            musiclessModels.start();
            onMusiclessModelStatusChanged();
            return;
        }
        pendingMusiclessUrl = null;
        clearLoop();
        final int requestId = playSequence.incrementAndGet();
        final String configuredInstance = invidiousInstance;
        nowPlaying.setText("جارٍ تحميل الفيديو…");
        playerLoading.setVisibility(View.VISIBLE);
        extractionExecutor.execute(() -> {
            try {
                SawnYoutubeExtractor.PlaybackInfo playback =
                        SawnYoutubeExtractor.getPlaybackInfo(url, configuredInstance);
                mainHandler.post(() -> {
                    if (requestId != playSequence.get() || player == null) {
                        return;
                    }
                    CrashReporter.breadcrumb("youtube.extracted ok mime=" + playback.getMimeType());
                    String uploader = playback.getUploader() == null
                            ? "" : "\n" + playback.getUploader();
                    nowPlaying.setText(playback.getTitle() + uploader);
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
            } catch (Throwable error) {
                Log.e(TAG, "YouTube video extraction failed for " + url, error);
                mainHandler.post(() -> {
                    if (requestId == playSequence.get()) {
                        String message = "تعذّر تحميل الفيديو: " + readableError(error);
                        if (configuredInstance.isEmpty()) {
                            message += "\nإذا تعذّر التشغيل المباشر، يمكنك إعداد خادم Invidious "
                                    + "من تبويب الإعدادات.";
                        }
                        setErrorStatus(message, "youtube.openVideo", error);
                        hidePlayer();
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------ أدوات المشغّل
    private void setupPlayerTools() {
        chipMusicless.setOnClickListener(view -> toggleMusicless());
        chipMarkA.setOnClickListener(view -> markLoopStart());
        chipMarkB.setOnClickListener(view -> markLoopEnd());
        chipClearLoop.setOnClickListener(view -> clearLoop());
        chipSleep.setOnClickListener(view -> showSleepTimerOptions());
        chipDownload.setOnClickListener(view -> {
            if (currentVideoUrl != null) {
                enqueueVideoDownload(currentVideoUrl, null);
            }
        });
    }

    private void markLoopStart() {
        if (player == null || player.getMediaItemCount() == 0) {
            setStatus("شغّل فيديو أولًا لتحديد بداية المقطع.");
            return;
        }
        abRepeatLoop.markStart(player.getCurrentPosition());
        updateRepeatControls();
        setStatus("تم تحديد بداية المقطع A عند " + formatPosition(abRepeatLoop.getStartMs())
                + ". انتقل إلى النهاية وحدد B.");
    }

    private void markLoopEnd() {
        if (player == null || player.getMediaItemCount() == 0) {
            setStatus("شغّل فيديو أولًا لتحديد نهاية المقطع.");
            return;
        }
        if (!abRepeatLoop.markEnd(player.getCurrentPosition())) {
            setStatus("حدد A أولًا، واجعل المقطع بين A وB نصف ثانية على الأقل.");
            return;
        }
        updateRepeatControls();
        setStatus("يتكرر المقطع من " + formatPosition(abRepeatLoop.getStartMs())
                + " إلى " + formatPosition(abRepeatLoop.getEndMs()) + ".");
    }

    private void clearLoop() {
        abRepeatLoop.clear();
        updateRepeatControls();
    }

    private void updateRepeatControls() {
        if (chipMarkA == null) {
            return;
        }
        boolean hasVideo = player != null && player.getMediaItemCount() > 0;
        boolean hasStart = abRepeatLoop.getStartMs() >= 0;
        chipMarkA.setEnabled(hasVideo);
        chipMarkB.setEnabled(hasVideo && hasStart);
        chipClearLoop.setEnabled(abRepeatLoop.isEnabled() || hasStart);
        chipMarkA.setText(hasStart ? "A · " + formatPosition(abRepeatLoop.getStartMs())
                : "تحديد A");
        chipMarkB.setText(abRepeatLoop.isEnabled()
                ? "B · " + formatPosition(abRepeatLoop.getEndMs()) : "تحديد B");
    }

    // ------------------------------------------------------------------ مؤقت النوم
    private void showSleepTimerOptions() {
        String[] durations = {"15 دقيقة", "30 دقيقة", "45 دقيقة", "60 دقيقة"};
        new MaterialAlertDialogBuilder(this)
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
        chipSleep.setText("مؤقت النوم");
    }

    // ------------------------------------------------------------------ إزالة الموسيقى
    private void toggleMusicless() {
        musiclessEnabled = !musiclessEnabled;
        getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit()
                .putBoolean("remove_music_enabled", musiclessEnabled)
                .apply();
        pendingMusiclessUrl = null;
        updateMusiclessUi();
        String videoUrl = currentVideoUrl;
        playSequence.incrementAndGet();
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
            setStatus("إزالة الموسيقى متوقفة.");
        }
    }

    private void onMusiclessModelStatusChanged() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        // قد يُستدعى من خيط التنزيل: ننقله للخيط الرئيسي
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(this::onMusiclessModelStatusChanged);
            return;
        }
        updateMusiclessUi();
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
                    setErrorStatus("تعذّر تهيئة إزالة الموسيقى: " + readableError(failure), "youtube.musicless.init", failure);
                }
            });
        } else if (musiclessModels.status == MusiclessModels.Status.DOWNLOADING) {
            setStatus("جارٍ تنزيل نموذج إزالة الموسيقى: " + musiclessModels.progress
                    + "% · لن يبدأ الفيديو حتى يكتمل.");
        } else if (musiclessModels.status == MusiclessModels.Status.FAILED) {
            Log.e(TAG, "Musicless model download failed: " + musiclessModels.error);
            setStatus(musiclessModels.error + " اضغط «بدون موسيقى» لإعادة المحاولة.");
        }
    }

    private void updateMusiclessUi() {
        if (switchMusicless == null) {
            return;
        }
        updatingMusiclessUi = true;
        switchMusicless.setChecked(musiclessEnabled);
        chipMusicless.setChecked(musiclessEnabled);
        updatingMusiclessUi = false;

        boolean downloading = musiclessEnabled && musiclessModels != null
                && musiclessModels.status == MusiclessModels.Status.DOWNLOADING;
        musiclessProgress.setVisibility(downloading ? View.VISIBLE : View.GONE);
        if (downloading) {
            musiclessProgress.setProgressCompat(musiclessModels.progress, true);
            chipMusicless.setText("بدون موسيقى · " + musiclessModels.progress + "%");
        } else {
            chipMusicless.setText(musiclessEnabled ? "بدون موسيقى" : "الموسيقى مفعّلة");
        }
    }

    // ------------------------------------------------------------------ الإعدادات
    private void setupSettings() {
        switchMusicless.setOnCheckedChangeListener((button, checked) -> {
            if (!updatingMusiclessUi && checked != musiclessEnabled) {
                toggleMusicless();
            }
        });
        findViewById(R.id.btnSleepTimer).setOnClickListener(view -> showSleepTimerOptions());
        findViewById(R.id.btnInvidious).setOnClickListener(view -> showInvidiousSettings());
        findViewById(R.id.btnErrorReports).setOnClickListener(view -> openErrorReport(null));
        findViewById(R.id.btnTheme).setOnClickListener(view -> ThemeManager.openPicker(this));
    }

    private void updateInvidiousStatus() {
        invidiousStatus.setText(invidiousInstance.isEmpty()
                ? "اختياري: يُستخدم فقط إذا تعذّر التشغيل المباشر. استخدم خادمًا تثق به."
                : "الخادم الحالي: " + invidiousInstance);
    }

    private void showInvidiousSettings() {
        EditText instanceInput = new EditText(this);
        instanceInput.setSingleLine(true);
        instanceInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        instanceInput.setHint("https://invidious.example");
        instanceInput.setText(invidiousInstance);
        new MaterialAlertDialogBuilder(this)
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
                        updateInvidiousStatus();
                    } catch (IllegalArgumentException error) {
                        Log.w(TAG, "Invalid Invidious instance URL", error);
                        new MaterialAlertDialogBuilder(this)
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
                    updateInvidiousStatus();
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    // ------------------------------------------------------------------ التنزيلات
    private void enqueueVideoDownload(String videoUrl, String requestedTitle) {
        if (downloadManager == null) {
            setStatus("خدمة التنزيل غير متاحة على هذا الجهاز.");
            return;
        }
        setStatus("جارٍ تجهيز تنزيل متوافق للفيديو…");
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
                                        .setDescription(info.isAudioOnly()
                                                ? "ملف صوتي أصلي؛ لا تُزال منه الموسيقى"
                                                : "نسخة الفيديو الأصلية؛ لا تُزال الموسيقى من التنزيل")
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
                        downloadManager.enqueue(request);
                        setStatus(info.isAudioOnly()
                                ? "لم يوفّر يوتيوب فيديو كاملًا متوافقًا، فبدأ تنزيل الصوت فقط (بموسيقاه). تابعه من تبويب التنزيلات."
                                : "بدأ تنزيل الفيديو الأصلي (بموسيقاه). تابعه من تبويب التنزيلات.");
                    } catch (IllegalArgumentException | IllegalStateException error) {
                        Log.e(TAG, "Could not enqueue YouTube download", error);
                        setErrorStatus("تعذّر بدء التنزيل: " + readableError(error), "youtube.enqueueDownload", error);
                    }
                });
            } catch (Throwable error) {
                Log.e(TAG, "Could not prepare YouTube download for " + videoUrl, error);
                mainHandler.post(() ->
                        setErrorStatus("تعذّر تجهيز التنزيل: " + readableError(error),
                                "youtube.prepareDownload", error));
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

    private void refreshDownloads() {
        if (downloadManager == null) {
            downloadsEmpty.setText("خدمة التنزيل غير متاحة على هذا الجهاز.");
            downloadsEmpty.setVisibility(View.VISIBLE);
            return;
        }
        List<SawnAdapters.DownloadItem> items = new ArrayList<>();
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
                    boolean active = status == DownloadManager.STATUS_RUNNING
                            || status == DownloadManager.STATUS_PENDING
                            || status == DownloadManager.STATUS_PAUSED;
                    int percent = -1;
                    boolean indeterminate = false;
                    if (active) {
                        if (total > 0) {
                            percent = (int) Math.min(100, done * 100 / total);
                        } else {
                            indeterminate = true;
                        }
                    }
                    items.add(new SawnAdapters.DownloadItem(id,
                            title == null ? "فيديو" : title,
                            downloadStatusLabel(status), percent, indeterminate));
                }
            }
        } catch (IllegalStateException error) {
            Log.e(TAG, "Could not query YouTube downloads", error);
            setStatus("تعذّر قراءة قائمة التنزيلات.");
        }
        downloadsAdapter.submit(items);
        downloadsEmpty.setText("لا توجد تنزيلات بعد.");
        downloadsEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void openDownloadedFile(long id) {
        Uri downloadedFile = downloadManager.getUriForDownloadedFile(id);
        if (downloadedFile == null) {
            setStatus("لم يكتمل التنزيل بعد أو تعذّر فتح الملف.");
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
            setStatus("لا يوجد تطبيق لفتح هذا الفيديو.");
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

    // ------------------------------------------------------------------ أدوات مساعدة
    private static String readableError(Throwable error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? error.getClass().getSimpleName() : message;
    }

    private static String formatPosition(long positionMs) {
        long totalSeconds = positionMs / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (hours > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.US, "%d:%02d", minutes, seconds);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
