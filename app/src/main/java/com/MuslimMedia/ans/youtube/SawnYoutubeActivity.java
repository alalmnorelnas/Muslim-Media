// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.youtube;

import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import org.schabi.newpipe.extractor.exceptions.ExtractionException;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public final class SawnYoutubeActivity extends AppCompatActivity {
    public static final String EXTRA_URL = "com.MuslimMedia.ans.youtube.URL";
    private static final String TAG = "SawnYouTube";
    private static final String PREFERENCES_NAME = "sawn_youtube";
    private static final String INVIDIOUS_INSTANCE_KEY = "invidious_instance";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger requestSequence = new AtomicInteger();
    private ExecutorService extractionExecutor;
    private EditText searchInput;
    private TextView statusView;
    private LinearLayout resultsContainer;
    private PlayerView playerView;
    private ExoPlayer player;
    private String invidiousInstance = "";

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        extractionExecutor = Executors.newSingleThreadExecutor();
        invidiousInstance = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
                .getString(INVIDIOUS_INSTANCE_KEY, "");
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
        if (player != null) {
            player.pause();
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        requestSequence.incrementAndGet();
        mainHandler.removeCallbacksAndMessages(null);
        if (extractionExecutor != null) {
            extractionExecutor.shutdownNow();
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
        backButton.setText("Back");
        backButton.setOnClickListener(view -> finish());
        titleRow.addView(backButton, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView title = new TextView(this);
        title.setText("YouTube · Sawn migration");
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
        searchInput.setHint("Search YouTube or paste a video link");
        searchInput.setTextColor(Color.WHITE);
        searchInput.setHintTextColor(Color.LTGRAY);
        searchRow.addView(searchInput, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Button searchButton = new Button(this);
        searchButton.setText("Search");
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

        Button invidiousButton = new Button(this);
        invidiousButton.setText("Optional Invidious fallback");
        invidiousButton.setOnClickListener(view -> showInvidiousSettings());
        root.addView(invidiousButton);

        TextView mahjoobNotice = new TextView(this);
        mahjoobNotice.setText(
                "Mahjoob filtering currently remains available in the existing WebView tabs; "
                        + "native YouTube playback is not filtered in this migration stage.");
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

        statusView = new TextView(this);
        statusView.setText("Search YouTube or paste a video URL to begin.");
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
        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(dataSource))
                .build();
        playerView.setPlayer(player);
        player.addListener(new Player.Listener() {
            @Override
            public void onPlayerError(PlaybackException error) {
                Log.e(TAG, "YouTube playback failed", error);
                statusView.setText("Playback failed: " + error.getErrorCodeName());
            }
        });
    }

    private void submitSearch() {
        String query = searchInput.getText().toString().trim();
        if (query.isEmpty()) {
            statusView.setText("Enter a search term or YouTube link.");
            return;
        }
        if (SawnYoutubeExtractor.isYoutubeUrl(query)) {
            openVideo(query);
        } else if (query.startsWith("http://") || query.startsWith("https://")) {
            statusView.setText("Only YouTube video links are supported here.");
        } else {
            search(query);
        }
    }

    private void search(String query) {
        final int requestId = requestSequence.incrementAndGet();
        resultsContainer.removeAllViews();
        statusView.setText("Searching YouTube…");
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
                        statusView.setText("Search failed: " + readableError(error));
                    }
                });
            }
        });
    }

    private void showResults(List<SawnYoutubeExtractor.VideoResult> results) {
        resultsContainer.removeAllViews();
        if (results.isEmpty()) {
            statusView.setText("No videos found.");
            return;
        }
        statusView.setText(results.size() + " videos");
        for (SawnYoutubeExtractor.VideoResult result : results) {
            TextView item = new TextView(this);
            String uploader = result.getUploader() == null ? "" : result.getUploader();
            item.setText(result.getTitle() + "\n" + uploader + " · "
                    + formatDuration(result.getDurationSeconds()));
            item.setTextColor(Color.WHITE);
            item.setTextSize(16);
            item.setPadding(dp(12), dp(12), dp(12), dp(12));
            item.setBackgroundResource(android.R.drawable.list_selector_background);
            item.setOnClickListener(view -> openVideo(result.getUrl()));
            resultsContainer.addView(item, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
    }

    private void openVideo(String url) {
        if (!SawnYoutubeExtractor.isYoutubeUrl(url)) {
            statusView.setText("This is not a supported YouTube video URL.");
            return;
        }
        final int requestId = requestSequence.incrementAndGet();
        final String configuredInstance = invidiousInstance;
        statusView.setText("Loading video…");
        playerView.setVisibility(android.view.View.VISIBLE);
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
                    player.prepare();
                    player.play();
                });
            } catch (IOException | ExtractionException | RuntimeException error) {
                Log.e(TAG, "YouTube video extraction failed for " + url, error);
                mainHandler.post(() -> {
                    if (requestId == requestSequence.get()) {
                        String message = "Could not load this video: " + readableError(error);
                        if (configuredInstance.isEmpty()) {
                            message += "\nIf YouTube is blocking anonymous playback, configure "
                                    + "an Invidious instance you trust.";
                        }
                        statusView.setText(message);
                        playerView.setVisibility(android.view.View.GONE);
                    }
                });
            }
        });
    }

    private void showInvidiousSettings() {
        EditText instanceInput = new EditText(this);
        instanceInput.setSingleLine(true);
        instanceInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        instanceInput.setHint("https://your-invidious-instance.example");
        instanceInput.setText(invidiousInstance);
        new AlertDialog.Builder(this)
                .setTitle("Optional playback fallback")
                .setMessage("If YouTube blocks direct playback, you may enter an Invidious "
                        + "instance. Its operator will receive the video ID and playback request. "
                        + "Use only an instance you trust; no fallback is used unless you save one.")
                .setView(instanceInput)
                .setPositiveButton("Save", (dialog, which) -> {
                    try {
                        invidiousInstance = SawnYoutubeExtractor.normalizeInvidiousInstance(
                                instanceInput.getText().toString());
                        getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit()
                                .putString(INVIDIOUS_INSTANCE_KEY, invidiousInstance)
                                .apply();
                        statusView.setText("Invidious fallback configured: " + invidiousInstance);
                    } catch (IllegalArgumentException error) {
                        Log.w(TAG, "Invalid Invidious instance URL", error);
                        new AlertDialog.Builder(this)
                                .setTitle("Invalid instance")
                                .setMessage(error.getMessage())
                                .setPositiveButton("OK", null)
                                .show();
                    }
                })
                .setNeutralButton("Disable", (dialog, which) -> {
                    invidiousInstance = "";
                    getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE).edit()
                            .remove(INVIDIOUS_INSTANCE_KEY)
                            .apply();
                    statusView.setText("Invidious fallback disabled.");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static String readableError(Exception error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? error.getClass().getSimpleName() : message;
    }

    private static String formatDuration(long durationSeconds) {
        if (durationSeconds < 0) {
            return "Live or duration unavailable";
        }
        long hours = durationSeconds / 3600;
        long minutes = (durationSeconds % 3600) / 60;
        long seconds = durationSeconds % 60;
        if (hours > 0) {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format("%d:%02d", minutes, seconds);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
