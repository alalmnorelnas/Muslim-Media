// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

import com.MuslimMedia.ans.R;

/** شعار التطبيق داخل قرص متوهّج مع حلقات نبض متتابعة. */
final class GlowLogoView extends View {
    private final AppTheme theme;
    private final boolean animated;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF target = new RectF();
    private final Bitmap logo;
    private ValueAnimator animator;
    private float progress;

    GlowLogoView(Context context, AppTheme theme, boolean animated) {
        super(context);
        this.theme = theme;
        this.animated = animated;
        this.logo = BitmapFactory.decodeResource(context.getResources(), R.drawable.app_icon);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (animated && animator == null) {
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(3000L);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(a -> {
                progress = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float base = Math.min(getWidth(), getHeight()) * 0.30f;
        float u = Ui.dpf(getContext(), 1);

        // توهّج ناعم
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(cx, cy, base * 2.1f, Ui.withAlpha(theme.primary, 0.42f),
                0x00000000, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, base * 2.1f, paint);
        paint.setShader(null);

        // حلقات النبض
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f * u);
        for (int index = 0; index < 3; index++) {
            float p = (progress + index / 3f) % 1f;
            paint.setColor(Ui.withAlpha(index % 2 == 0 ? theme.primary : theme.accent, (1f - p) * 0.6f));
            canvas.drawCircle(cx, cy, base * (1.05f + 0.95f * p), paint);
        }

        // القرص
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(theme.surface);
        canvas.drawCircle(cx, cy, base, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.5f * u);
        paint.setColor(theme.primary);
        canvas.drawCircle(cx, cy, base, paint);

        if (logo != null) {
            float inner = base - 6 * u;
            clip.reset();
            clip.addCircle(cx, cy, inner, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clip);
            target.set(cx - inner, cy - inner, cx + inner, cy + inner);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawBitmap(logo, null, target, paint);
            canvas.restore();
        }
    }
}
