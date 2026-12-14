// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** معاينة مصغّرة لشاشة بألوان ثيم معيّن (تُرسم ولا تعتمد على أي صورة). */
final class ThemePreviewView extends View {
    private final AppTheme theme;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    ThemePreviewView(Context context, AppTheme theme) {
        super(context);
        this.theme = theme;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float u = Ui.dpf(getContext(), 1);
        float r = 14 * u;

        paint.setShader(new LinearGradient(0, 0, w, h, theme.bg0, theme.bg2, Shader.TileMode.CLAMP));
        rect.set(0, 0, w, h);
        canvas.drawRoundRect(rect, r, r, paint);
        paint.setShader(null);

        // شريط علوي
        paint.setColor(theme.surface);
        rect.set(10 * u, 10 * u, w - 10 * u, 28 * u);
        canvas.drawRoundRect(rect, 8 * u, 8 * u, paint);
        paint.setColor(theme.primary);
        canvas.drawCircle(w - 20 * u, 19 * u, 4 * u, paint);
        paint.setColor(theme.muted);
        rect.set(14 * u, 17 * u, 14 * u + w * 0.3f, 21 * u);
        canvas.drawRoundRect(rect, 2 * u, 2 * u, paint);

        // بطاقتان
        float cardTop = 36 * u;
        float cardH = (h - cardTop - 36 * u) / 2f - 3 * u;
        for (int i = 0; i < 2; i++) {
            float top = cardTop + i * (cardH + 6 * u);
            paint.setColor(theme.surface);
            rect.set(10 * u, top, w - 10 * u, top + cardH);
            canvas.drawRoundRect(rect, 8 * u, 8 * u, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(u);
            paint.setColor(theme.stroke);
            canvas.drawRoundRect(rect, 8 * u, 8 * u, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(i == 0 ? theme.text : theme.muted);
            rect.set(w - 22 * u - w * 0.4f, top + cardH * 0.3f, w - 22 * u, top + cardH * 0.3f + 4 * u);
            canvas.drawRoundRect(rect, 2 * u, 2 * u, paint);
            paint.setColor(theme.accent);
            canvas.drawCircle(18 * u, top + cardH / 2f, 5 * u, paint);
        }

        // زر رئيسي
        paint.setColor(theme.primary);
        rect.set(w - 10 * u - w * 0.42f, h - 28 * u, w - 10 * u, h - 10 * u);
        canvas.drawRoundRect(rect, 9 * u, 9 * u, paint);
        paint.setColor(theme.onPrimary);
        rect.set(rect.centerX() - 12 * u, rect.centerY() - 2 * u, rect.centerX() + 12 * u, rect.centerY() + 2 * u);
        canvas.drawRoundRect(rect, 2 * u, 2 * u, paint);
    }
}
