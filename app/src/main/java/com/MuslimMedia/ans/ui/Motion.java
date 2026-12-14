// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.ui;

import android.animation.Animator;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.annotation.SuppressLint;
import android.content.Context;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/** حركات موحّدة تحترم اختيار المستخدم (كاملة/خفيفة/بدون) وإعدادات النظام. */
public final class Motion {
    public static final int OFF = 0;
    public static final int LIGHT = 1;
    public static final int FULL = 2;

    private Motion() {
    }

    public static int level(Context context) {
        try {
            float scale = Settings.Global.getFloat(context.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            if (scale == 0f) {
                return OFF;
            }
        } catch (RuntimeException ignored) {
            // نكمل باختيار المستخدم
        }
        return ThemeManager.get(context).motion();
    }

    /** ظهور عنصر بالتتابع: index يحدد التأخير. */
    public static void enter(View view, int index) {
        Context context = view.getContext();
        int level = level(context);
        if (level == OFF) {
            return;
        }
        view.animate().cancel();
        view.setAlpha(0f);
        if (level == FULL) {
            view.setTranslationY(Ui.dpf(context, 22));
            view.setScaleX(0.96f);
            view.setScaleY(0.96f);
            view.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                    .setStartDelay(Math.min(600L, 60L * index)).setDuration(460L)
                    .setInterpolator(new DecelerateInterpolator(2f)).start();
        } else {
            view.animate().alpha(1f).setStartDelay(Math.min(300L, 30L * index))
                    .setDuration(220L).start();
        }
    }

    /** تأثير الضغط الناعم؛ لا يمنع النقر. */
    @SuppressLint("ClickableViewAccessibility")
    public static void pressable(View view) {
        view.setOnTouchListener((v, event) -> {
            int level = level(v.getContext());
            if (level == OFF) {
                return false;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(level == FULL ? 260 : 120)
                            .setInterpolator(new OvershootInterpolator(2.2f)).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    /** نبضة تأكيد عند الاختيار. */
    public static void pop(View view) {
        if (level(view.getContext()) != FULL) {
            return;
        }
        view.animate().cancel();
        view.setScaleX(0.9f);
        view.setScaleY(0.9f);
        view.animate().scaleX(1f).scaleY(1f).setDuration(320)
                .setInterpolator(new OvershootInterpolator(3f)).start();
    }

    /** تنفّس هادئ ومستمر (للشعار). يعيد الـ Animator لإيقافه. */
    public static Animator breathe(View view) {
        ObjectAnimator animator = ObjectAnimator.ofPropertyValuesHolder(view,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.05f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.05f));
        animator.setDuration(2200);
        animator.setRepeatCount(ObjectAnimator.INFINITE);
        animator.setRepeatMode(ObjectAnimator.REVERSE);
        animator.setInterpolator(new AccelerateDecelerateInterpolator());
        if (level(view.getContext()) == FULL) {
            animator.start();
        }
        return animator;
    }
}
