package com.MuslimMedia.ans.youtube;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.view.View;
import android.widget.TextView;

import com.MuslimMedia.ans.mahjoob.MahjoobManager;
import com.MuslimMedia.ans.mahjoob.MahjoobSettings;

import dev.mahjoob.core.Decision;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** فحص إطار يوتيوب محليًّا؛ أي فشل أو إطار غير قابل للفحص يبقى الإطار محجوبًا. */
final class SawnNativeMahjoobFilter {
	private static final long CHECK_INTERVAL_MS = 650L;
	private static final int REQUIRED_SAFE_FRAMES = 3;

	private final Activity activity;
	private final View playerView;
	private final TextView overlay;
	private final Handler handler;
	private final MahjoobManager manager;
	private final Runnable checkRunnable;
	private final ExecutorService executor = Executors.newSingleThreadExecutor();
	private boolean started;
	private boolean checking;
	private int consecutiveSafeFrames;
	private long prebufferDeadline;

	SawnNativeMahjoobFilter(Activity activity, View playerView, TextView overlay) {
		this.activity = activity;
		this.playerView = playerView;
		this.overlay = overlay;
		this.handler = new Handler(activity.getMainLooper());
		this.manager = MahjoobManager.getInstance(activity);
		this.checkRunnable = new Runnable() {
			@Override
			public void run() {
				if (started) {
					checkCurrentFrame();
					handler.postDelayed(this, CHECK_INTERVAL_MS);
				}
			}
		};
	}

	void start() {
		MahjoobSettings.Mode mode = MahjoobSettings.readMode(
				activity.getSharedPreferences("sv", Activity.MODE_PRIVATE));
		if (mode == MahjoobSettings.Mode.OFF) {
			stop();
			return;
		}
		started = true;
		consecutiveSafeFrames = 0;
		prebufferDeadline = SystemClock.elapsedRealtime() + 4200L;
		setBlocked("جارٍ فحص إطار الفيديو...");
		handler.removeCallbacks(checkRunnable);
		handler.postDelayed(checkRunnable, 600L);
	}

	void stop() {
		started = false;
		checking = false;
		consecutiveSafeFrames = 0;
		handler.removeCallbacks(checkRunnable);
		overlay.setVisibility(View.GONE);
	}

	void resetPrebuffer() {
		consecutiveSafeFrames = 0;
		prebufferDeadline = SystemClock.elapsedRealtime() + 4200L;
		if (started) {
			setBlocked("جارٍ تجهيز الفحص الاستباقي للفيديو...");
		}
	}

	void close() {
		stop();
		executor.shutdownNow();
	}

	void reinitializeIfNeeded() {
		MahjoobSettings.Mode mode = MahjoobSettings.readMode(
				activity.getSharedPreferences("sv", Activity.MODE_PRIVATE));
		if (mode == MahjoobSettings.Mode.OFF) {
			stop();
		} else {
			manager.initialize(mode.targetGender(),
					MahjoobSettings.readStrict(activity.getSharedPreferences("sv", Activity.MODE_PRIVATE)),
					null);
			start();
		}
	}

	private void checkCurrentFrame() {
		if (!started || checking || playerView == null || playerView.getWidth() <= 0
				|| playerView.getHeight() <= 0) {
			return;
		}
		if (Build.VERSION.SDK_INT < 26) {
			setBlocked("فحص الفيديو غير متاح على هذا الإصدار؛ تم حجب الفيديو.");
			started = false;
			return;
		}
		checking = true;
		Bitmap bitmap = Bitmap.createBitmap(playerView.getWidth(), playerView.getHeight(),
				Bitmap.Config.ARGB_8888);
		int[] location = new int[2];
		playerView.getLocationInWindow(location);
		android.graphics.Rect source = new android.graphics.Rect(
				location[0], location[1], location[0] + playerView.getWidth(),
				location[1] + playerView.getHeight());
		PixelCopy.request(activity.getWindow(), source, bitmap, copyResult -> {
			if (copyResult == PixelCopy.SUCCESS) {
				checkOnWorkerThread(bitmap);
			} else {
				bitmap.recycle();
				checking = false;
				consecutiveSafeFrames = 0;
				setBlocked("جارٍ إعادة فحص الإطار بعد تجهيز العرض...");
			}
		}, handler);
	}

	private void checkOnWorkerThread(Bitmap bitmap) {
		executor.execute(() -> {
			boolean allowed = false;
			try {
				if (manager.awaitReady(15000L)) {
					Decision decision = manager.check(bitmap, "sawn-player|" + System.currentTimeMillis());
					allowed = decision != null && !decision.isBlocked();
				}
			} catch (RuntimeException | OutOfMemoryError failure) {
				allowed = false;
			} finally {
				bitmap.recycle();
			}
			boolean finalAllowed = allowed;
			handler.post(() -> {
				checking = false;
				if (!started) {
					return;
				}
				if (finalAllowed) {
					consecutiveSafeFrames++;
					if (consecutiveSafeFrames >= REQUIRED_SAFE_FRAMES
							&& SystemClock.elapsedRealtime() >= prebufferDeadline - 2600L) {
						overlay.setVisibility(View.GONE);
					} else {
						setBlocked("جارٍ اكتمال الفحص الاستباقي...");
					}
				} else {
					consecutiveSafeFrames = 0;
					prebufferDeadline = SystemClock.elapsedRealtime() + 4200L;
					setBlocked("تم حجب الإطار الحالي حتى اكتمال الفحص الآمن.");
				}
			});
		});
	}

	private void setBlocked(String text) {
		overlay.setText(text);
		overlay.setVisibility(View.VISIBLE);
	}
}
