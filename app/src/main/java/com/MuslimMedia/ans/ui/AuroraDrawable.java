// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.ui;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.view.animation.LinearInterpolator;

/** خلفية "شفق" متحركة: تدرّج أساسي مع 3 بقع ضوء تنساب ببطء بألوان الثيم. */
public final class AuroraDrawable extends Drawable implements Animatable {
    private static final int BLOBS = 3;

    private final Paint basePaint = new Paint();
    private final Paint[] blobPaints = new Paint[BLOBS];
    private final RadialGradient[] shaders = new RadialGradient[BLOBS];
    private final Matrix matrix = new Matrix();
    private final boolean animated;
    private int bg0;
    private int bg1;
    private int[] blobColors = new int[BLOBS];
    private ValueAnimator animator;
    private float phase;

    public AuroraDrawable(AppTheme theme, boolean animated) {
        this.animated = animated;
        for (int i = 0; i < BLOBS; i++) {
            blobPaints[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
        }
        setTheme(theme);
    }

    public void setTheme(AppTheme theme) {
        bg0 = theme.bg0;
        bg1 = theme.bg1;
        float strong = theme.dark ? 0.36f : 0.30f;
        float soft = theme.dark ? 0.26f : 0.22f;
        blobColors[0] = Ui.withAlpha(theme.primary, strong);
        blobColors[1] = Ui.withAlpha(theme.accent, soft);
        blobColors[2] = Ui.withAlpha(theme.bg2, theme.dark ? 0.95f : 0.8f);
        rebuild();
        invalidateSelf();
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        rebuild();
    }

    private void rebuild() {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) {
            return;
        }
        basePaint.setShader(new LinearGradient(0, bounds.top, 0, bounds.bottom, bg0, bg1,
                Shader.TileMode.CLAMP));
        float radius = Math.max(bounds.width(), bounds.height()) * 0.62f;
        for (int i = 0; i < BLOBS; i++) {
            shaders[i] = new RadialGradient(0, 0, radius, blobColors[i], 0x00000000,
                    Shader.TileMode.CLAMP);
            blobPaints[i].setShader(shaders[i]);
        }
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) {
            return;
        }
        canvas.drawRect(bounds, basePaint);
        double angle = phase * 2 * Math.PI;
        for (int i = 0; i < BLOBS; i++) {
            if (shaders[i] == null) {
                continue;
            }
            double offset = i * 2.1;
            float cx = (float) (bounds.left + bounds.width() * (0.5 + 0.38 * Math.cos(angle * (i + 1) * 0.5 + offset)));
            float cy = (float) (bounds.top + bounds.height() * (0.5 + 0.34 * Math.sin(angle * (i + 1) * 0.5 + offset * 1.3)));
            matrix.setTranslate(cx, cy);
            shaders[i].setLocalMatrix(matrix);
            canvas.drawRect(bounds, blobPaints[i]);
        }
    }

    @Override
    public void start() {
        if (!animated || (animator != null && animator.isRunning())) {
            return;
        }
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(36000L);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            phase = (float) a.getAnimatedValue();
            invalidateSelf();
        });
        animator.start();
    }

    @Override
    public void stop() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    @Override
    public boolean isRunning() {
        return animator != null && animator.isRunning();
    }

    @Override
    public boolean setVisible(boolean visible, boolean restart) {
        boolean changed = super.setVisible(visible, restart);
        if (visible) {
            start();
        } else {
            stop();
        }
        return changed;
    }

    @Override
    public void setAlpha(int alpha) {
        basePaint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        basePaint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }
}
