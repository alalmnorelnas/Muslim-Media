// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;

/** أدوات رسم صغيرة مشتركة (بدون أي اعتماد خارج إطار أندرويد). */
public final class Ui {
    private Ui() {
    }

    public static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    public static float dpf(Context context, float value) {
        return value * context.getResources().getDisplayMetrics().density;
    }

    public static int withAlpha(int color, float fraction) {
        int alpha = Math.max(0, Math.min(255, Math.round(255 * fraction)));
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    /** مزج لونين (t=0 الأول، t=1 الثاني) مع الشفافية. */
    public static int mix(int from, int to, float t) {
        float u = 1f - t;
        return Color.argb(
                Math.round(Color.alpha(from) * u + Color.alpha(to) * t),
                Math.round(Color.red(from) * u + Color.red(to) * t),
                Math.round(Color.green(from) * u + Color.green(to) * t),
                Math.round(Color.blue(from) * u + Color.blue(to) * t));
    }

    private static double channel(int value) {
        double v = value / 255.0;
        return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    /** سطوع نسبي حسب WCAG (0..1). */
    public static double luminance(int color) {
        return 0.2126 * channel(Color.red(color)) + 0.7152 * channel(Color.green(color))
                + 0.0722 * channel(Color.blue(color));
    }

    public static double contrast(int a, int b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    public static float saturation(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        return hsv[1];
    }

    public static GradientDrawable rect(int fill, float radiusPx) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(fill);
        drawable.setCornerRadius(radiusPx);
        return drawable;
    }

    public static GradientDrawable rect(int fill, float radiusPx, int strokeColor, int strokePx) {
        GradientDrawable drawable = rect(fill, radiusPx);
        drawable.setStroke(strokePx, strokeColor);
        return drawable;
    }

    public static GradientDrawable gradient(int from, int to, GradientDrawable.Orientation orientation,
            float radiusPx) {
        GradientDrawable drawable = new GradientDrawable(orientation, new int[] {from, to});
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(radiusPx);
        return drawable;
    }

    public static GradientDrawable oval(int fill) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(fill);
        return drawable;
    }

    /** يضيف تأثير الموجة (Ripple) فوق خلفية معيّنة بحواف مدوّرة. */
    public static Drawable ripple(int rippleColor, Drawable content, float radiusPx) {
        GradientDrawable mask = rect(Color.WHITE, radiusPx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    public static ViewOutlineProvider roundOutline(final float radiusPx) {
        return new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        };
    }

    /** ظل بلون الثيم (يتجلّى على أندرويد 9+؛ وعلى الأقدم يبقى ظلًا عاديًا). */
    public static void elevate(View view, float elevationPx, int shadowColor) {
        view.setElevation(elevationPx);
        if (Build.VERSION.SDK_INT >= 28) {
            view.setOutlineAmbientShadowColor(shadowColor);
            view.setOutlineSpotShadowColor(shadowColor);
        }
    }
}
