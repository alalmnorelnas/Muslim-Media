package com.MuslimMedia.ans.mahjoob;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

import androidx.annotation.NonNull;

import com.bumptech.glide.load.Key;
import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool;
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation;

import dev.mahjoob.core.Decision;

import java.nio.ByteBuffer;
import java.security.MessageDigest;

/** تصفية محلية للصور المصغّرة في قوائم يوتيوب باستخدام محرك Mahjoob نفسه. */
public final class MahjoobThumbnailFilter extends BitmapTransformation {
	private static final String ID = "MuslimMedia.MahjoobThumbnailFilter.v1";
	private final String cacheKey;
	private final SharedPreferences preferences;
	private final MahjoobManager manager;

	public MahjoobThumbnailFilter(Context context, String cacheKey) {
		this.preferences = context.getSharedPreferences("sv", Context.MODE_PRIVATE);
		this.manager = MahjoobManager.getInstance(context);
		this.cacheKey = cacheKey;
	}

	public static boolean isEnabled(Context context) {
		SharedPreferences preferences = context.getSharedPreferences("sv", Context.MODE_PRIVATE);
		return MahjoobSettings.readMode(preferences) != MahjoobSettings.Mode.OFF;
	}

	@Override
	protected Bitmap transform(@NonNull BitmapPool pool, @NonNull Bitmap source,
			int outWidth, int outHeight) {
		if (MahjoobSettings.readMode(preferences) == MahjoobSettings.Mode.OFF) {
			return source;
		}
		if (!manager.awaitReady(15000L)) {
			return blockedBitmap(pool, source);
		}
		try {
			Decision decision = manager.check(source, "sawn-thumbnail|" + cacheKey);
			return decision != null && !decision.isBlocked()
					? source
					: blockedBitmap(pool, source);
		} catch (RuntimeException | OutOfMemoryError failure) {
			return blockedBitmap(pool, source);
		}
	}

	private Bitmap blockedBitmap(BitmapPool pool, Bitmap source) {
		Bitmap output = pool.get(source.getWidth(), source.getHeight(), Bitmap.Config.ARGB_8888);
		if (source.getWidth() <= 0 || source.getHeight() <= 0) {
			return output;
		}
		Canvas canvas = new Canvas(output);
		canvas.drawColor(Color.BLACK);
		Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
		paint.setAlpha(110);
		canvas.drawBitmap(source, 0f, 0f, paint);
		Paint veil = new Paint();
		veil.setColor(Color.argb(180, 12, 18, 28));
		canvas.drawRect(0f, 0f, output.getWidth(), output.getHeight(), veil);
		return output;
	}

	@Override
	public void updateDiskCacheKey(@NonNull MessageDigest messageDigest) {
		messageDigest.update(ID.getBytes(Key.CHARSET));
		messageDigest.update(ByteBuffer.allocate(4)
				.putInt(MahjoobSettings.readMode(preferences).preferenceValue().hashCode())
				.array());
		if (cacheKey != null) {
			messageDigest.update(cacheKey.getBytes(Key.CHARSET));
		}
	}
}
