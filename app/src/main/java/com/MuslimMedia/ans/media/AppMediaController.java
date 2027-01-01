package com.MuslimMedia.ans.media;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.MuslimMedia.ans.R;
import com.MuslimMedia.ans.SocialMediaActivity;

@androidx.media3.common.util.UnstableApi
public final class AppMediaController {
	public interface Delegate {
		void togglePlayback();
		void seekForward();
		void seekBack();
		void stopPlayback();
		boolean isPlaying();
		String title();
	}

	private static volatile Delegate delegate;
	private static volatile String lastTitle = "تشغيل الوسائط";
	private static volatile boolean lastPlaying;
	private static volatile boolean pipActive;

	private AppMediaController() {}

	public static boolean isPipEnabled(Context context) {
		return context.getSharedPreferences("sv", Context.MODE_PRIVATE)
				.getBoolean("pip_enabled", true);
	}

	public static boolean isPodcastEnabled(Context context) {
		return context.getSharedPreferences("sv", Context.MODE_PRIVATE)
				.getBoolean("podcast_enabled", false);
	}

	public static void setPipActive(boolean active) {
		pipActive = active;
	}

	public static void setDelegate(Delegate value) {
		delegate = value;
	}

	public static void clearDelegate(Delegate value) {
		if (delegate == value) delegate = null;
	}

	public static void update(Context context, String title, boolean playing) {
		lastTitle = title == null || title.trim().isEmpty()
				? "تشغيل الوسائط" : title.trim();
		lastPlaying = playing;
		if (!isPodcastEnabled(context) || pipActive) return;
		Intent intent = MediaPlaybackService.intent(context, lastTitle, lastPlaying);
		MediaPlaybackService.update(context, intent);
	}

	public static void startPodcast(Context context, String title) {
		if (!isPodcastEnabled(context) || pipActive) return;
		lastTitle = title == null || title.trim().isEmpty()
				? "تشغيل الوسائط" : title.trim();
		lastPlaying = delegate == null || delegate.isPlaying();
		Intent intent = MediaPlaybackService.intent(context, lastTitle, lastPlaying);
		MediaPlaybackService.start(context, intent);
	}

	public static void stopPodcast(Context context) {
		context.startService(new Intent(context, MediaPlaybackService.class)
				.setAction(MediaPlaybackService.ACTION_STOP));
	}

	public static void toggle() {
		Delegate active = delegate;
		if (active != null) active.togglePlayback();
	}

	public static void seekForward() {
		Delegate active = delegate;
		if (active != null) active.seekForward();
	}

	public static void seekBack() {
		Delegate active = delegate;
		if (active != null) active.seekBack();
	}

	public static void stop() {
		Delegate active = delegate;
		if (active != null) active.stopPlayback();
	}

	public static PendingIntent openAppIntent(Context context) {
		Intent intent = new Intent(context, SocialMediaActivity.class)
				.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
		int flags = PendingIntent.FLAG_UPDATE_CURRENT
				| (android.os.Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
		return PendingIntent.getActivity(context, 2401, intent, flags);
	}
}
