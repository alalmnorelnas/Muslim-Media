package com.MuslimMedia.ans.media;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.MuslimMedia.ans.R;

@androidx.media3.common.util.UnstableApi
public final class MediaPlaybackService extends Service {
	public static final String CHANNEL_ID = "muslim_media_playback";
	public static final String ACTION_UPDATE = "com.MuslimMedia.ans.media.UPDATE";
	public static final String ACTION_TOGGLE = "com.MuslimMedia.ans.media.TOGGLE";
	public static final String ACTION_SEEK_BACK = "com.MuslimMedia.ans.media.SEEK_BACK";
	public static final String ACTION_SEEK_FORWARD = "com.MuslimMedia.ans.media.SEEK_FORWARD";
	public static final String ACTION_STOP = "com.MuslimMedia.ans.media.STOP";
	public static final String EXTRA_TITLE = "title";
	public static final String EXTRA_PLAYING = "playing";
	private static final int NOTIFICATION_ID = 8201;

	public static Intent intent(Context context, String title, boolean playing) {
		return new Intent(context, MediaPlaybackService.class)
				.setAction(ACTION_UPDATE)
				.putExtra(EXTRA_TITLE, title)
				.putExtra(EXTRA_PLAYING, playing);
	}

	public static void start(Context context, Intent intent) {
		if (Build.VERSION.SDK_INT >= 26) {
			context.startForegroundService(intent);
		} else {
			context.startService(intent);
		}
	}

	public static void update(Context context, Intent intent) {
		if (Build.VERSION.SDK_INT >= 26) {
			context.startForegroundService(intent);
	} else {
			context.startService(intent);
		}
	}

	@Override
	public void onCreate() {
		super.onCreate();
		createChannel();
	}

	@Override
	public int onStartCommand(Intent intent, int flags, int startId) {
		String action = intent == null ? null : intent.getAction();
		if (ACTION_STOP.equals(action)) {
			AppMediaController.stop();
			stopForeground(true);
			stopSelf();
			return START_NOT_STICKY;
		}
		if (ACTION_TOGGLE.equals(action)) AppMediaController.toggle();
		else if (ACTION_SEEK_BACK.equals(action)) AppMediaController.seekBack();
		else if (ACTION_SEEK_FORWARD.equals(action)) AppMediaController.seekForward();

		String title = intent == null ? "تشغيل الوسائط"
				: intent.getStringExtra(EXTRA_TITLE);
		boolean playing = intent != null && intent.getBooleanExtra(EXTRA_PLAYING, true);
		startForeground(NOTIFICATION_ID, buildNotification(
				title == null || title.isEmpty() ? "تشغيل الوسائط" : title, playing));
		return START_STICKY;
	}

	@Override
	public IBinder onBind(Intent intent) {
		return null;
	}

	private void createChannel() {
		if (Build.VERSION.SDK_INT < 26) return;
		NotificationManager manager =
				(NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
		if (manager == null) return;
		NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
				"تشغيل الوسائط", NotificationManager.IMPORTANCE_LOW);
		channel.setDescription("التحكم بالصوت والفيديو أثناء تشغيله من التطبيق");
		channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
		manager.createNotificationChannel(channel);
	}

	private Notification buildNotification(String title, boolean playing) {
		PendingIntent open = AppMediaController.openAppIntent(this);
		NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
				.setSmallIcon(R.drawable.app_icon)
				.setContentTitle(title)
				.setContentText(playing ? "قيد التشغيل · استخدم أزرار التحكم" : "متوقف مؤقتًا")
				.setContentIntent(open)
				.setCategory(NotificationCompat.CATEGORY_TRANSPORT)
				.setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
				.setOnlyAlertOnce(true)
				.setOngoing(true)
				.addAction(R.drawable.ic_sawn_restart, "تراجع 15 ثانية",
						action(ACTION_SEEK_BACK, 8202))
				.addAction(playing ? R.drawable.ic_sawn_timer : R.drawable.ic_sawn_play,
						playing ? "إيقاف مؤقت" : "تشغيل",
						action(ACTION_TOGGLE, 8203))
				.addAction(R.drawable.ic_autorenew_white, "تقديم 15 ثانية",
						action(ACTION_SEEK_FORWARD, 8204))
				.addAction(R.drawable.ic_sawn_delete, "إيقاف نهائي",
						action(ACTION_STOP, 8205));
		return builder.build();
	}

	private PendingIntent action(String action, int requestCode) {
		Intent intent = new Intent(this, MediaPlaybackService.class).setAction(action);
		int flags = PendingIntent.FLAG_UPDATE_CURRENT
				| (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
		return PendingIntent.getService(this, requestCode, intent, flags);
	}
}
