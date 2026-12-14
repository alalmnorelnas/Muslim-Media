// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import com.MuslimMedia.ans.R;

/**
 * يوحّد شكل الشاشات القديمة (المبنية بألوان ثابتة) مع الثيم الحالي دون تعديل كل شاشة:
 * يمرّ على شجرة الـ Views ويُعيد تلوين الخلفيات والنصوص والأزرار والحقول والأيقونات.
 * يتذكر ما طبّقه على كل View، فيُعيد التلوين بأمان عند تغيّر الثيم أو عند تغيير الكود القديم للألوان.
 */
final class Restyler {
    private static final int ROLE_NONE = 0;
    private static final int ROLE_TEXT = 1;
    private static final int ROLE_MUTED = 2;
    private static final int ROLE_BG = 3;
    private static final int ROLE_SURFACE = 4;
    private static final int ROLE_PRIMARY = 5;

    /** ما طبّقناه على خلفية View. */
    private static final class BgState {
        final Drawable drawable;
        final int role;
        final float radius;
        final boolean filled;

        BgState(Drawable drawable, int role, float radius, boolean filled) {
            this.drawable = drawable;
            this.role = role;
            this.radius = radius;
            this.filled = filled;
        }
    }

    private static final class Ctx {
        final Context context;
        final AppTheme theme;
        final Typeface regular;
        final Typeface bold;
        final boolean fontsOnly;

        Ctx(Context context, AppTheme theme, Typeface regular, Typeface bold, boolean fontsOnly) {
            this.context = context;
            this.theme = theme;
            this.regular = regular;
            this.bold = bold;
            this.fontsOnly = fontsOnly;
        }

        int dp(float value) {
            return Ui.dp(context, value);
        }
    }

    private Restyler() {
    }

    static void apply(Activity activity, AppTheme theme, Fonts.Option font, boolean fontsOnly) {
        View root = activity.findViewById(android.R.id.content);
        if (root == null) {
            return;
        }
        Ctx ctx = new Ctx(activity, theme, Fonts.regular(activity, font), Fonts.bold(activity, font),
                fontsOnly);
        walk(root, ctx, false);
    }

    /** يطبّق الخط فقط على أي شجرة Views (للـ Toast ونحوه). */
    static void applyFonts(View root, Context context, Fonts.Option font) {
        Ctx ctx = new Ctx(context, Themes.byId(Themes.DEFAULT_DARK), Fonts.regular(context, font),
                Fonts.bold(context, font), true);
        walk(root, ctx, false);
    }

    static void applyToDialog(Dialog dialog, AppTheme theme, Fonts.Option font) {
        if (dialog.getWindow() == null) {
            return;
        }
        Context context = dialog.getContext();
        Ctx ctx = new Ctx(context, theme, Fonts.regular(context, font), Fonts.bold(context, font), false);
        View decor = dialog.getWindow().getDecorView();
        dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.InsetDrawable(
                Ui.rect(theme.surface, ctx.dp(24), theme.stroke, Math.max(1, ctx.dp(1))), ctx.dp(18)));
        walkDialog(decor, ctx);
    }

    private static void walkDialog(View view, Ctx ctx) {
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            boolean isButton = view instanceof Button;
            text.setTextColor(isButton ? ctx.theme.primary : ctx.theme.text);
            Typeface current = text.getTypeface();
            boolean bold = current != null && current.isBold();
            text.setTypeface(isButton || bold ? ctx.bold : ctx.regular);
            if (isButton) {
                view.setBackground(Ui.ripple(Ui.withAlpha(ctx.theme.primary, 0.2f), null, ctx.dp(14)));
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                walkDialog(group.getChildAt(index), ctx);
            }
        }
    }

    // ------------------------------------------------------------------ المرور على الشجرة
    private static void walk(View view, Ctx ctx, boolean insideBg) {
        if (view.getTag(R.id.ui_skip) != null || view instanceof WebView
                || view instanceof SurfaceView || view instanceof TextureView
                || view.getClass().getName().contains("PlayerView")) {
            return;
        }
        boolean childrenInside = insideBg;
        try {
            if (!ctx.fontsOnly) {
                childrenInside = styleBackground(view, ctx, insideBg);
            }
            if (view instanceof TextView) {
                styleText((TextView) view, ctx);
            }
            if (!ctx.fontsOnly) {
                styleControls(view, ctx);
            }
        } catch (RuntimeException ignored) {
            // التنسيق تجميلي: لا يجوز أن يُسقط الشاشة أبدًا
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                walk(group.getChildAt(index), ctx, childrenInside);
            }
        }
    }

    // ------------------------------------------------------------------ الخلفيات
    private static boolean styleBackground(View view, Ctx ctx, boolean insideBg) {
        if (view instanceof EditText) {
            styleEdit((EditText) view, ctx);
            return insideBg;
        }
        if (view instanceof Button && !(view instanceof CompoundButton)) {
            styleButton((Button) view, ctx);
            return insideBg;
        }
        if (view instanceof ImageView || view instanceof ProgressBar) {
            return insideBg;
        }
        Drawable bg = view.getBackground();
        if (bg == null) {
            return insideBg;
        }
        Object tag = view.getTag(R.id.ui_bg_applied);
        int role;
        float radius = 0f;
        if (tag instanceof BgState && ((BgState) tag).drawable == bg) {
            role = ((BgState) tag).role;
            radius = ((BgState) tag).radius;
        } else {
            role = ROLE_NONE;
            if (bg instanceof ColorDrawable) {
                int color = ((ColorDrawable) bg).getColor();
                if ((color >>> 24) >= 0x30 && Ui.saturation(color) < 0.2f) {
                    role = insideBg ? ROLE_SURFACE : ROLE_BG;
                }
            } else if (bg instanceof GradientDrawable) {
                GradientDrawable shape = (GradientDrawable) bg;
                ColorStateList colors = shape.getColor();
                if (colors != null) {
                    int color = colors.getDefaultColor();
                    if ((color >>> 24) >= 0x30) {
                        radius = shape.getCornerRadius();
                        role = Ui.saturation(color) < 0.2f ? ROLE_SURFACE : ROLE_PRIMARY;
                    }
                }
            }
            if (role == ROLE_NONE) {
                return insideBg;
            }
        }
        Drawable replacement;
        if (role == ROLE_BG) {
            replacement = new ColorDrawable(ctx.theme.bg0);
        } else if (role == ROLE_PRIMARY) {
            replacement = Ui.rect(ctx.theme.primary, radius);
        } else {
            replacement = radius > 0
                    ? Ui.rect(ctx.theme.surface, radius, ctx.theme.stroke, Math.max(1, ctx.dp(1)))
                    : new ColorDrawable(ctx.theme.surface);
        }
        view.setBackground(replacement);
        view.setTag(R.id.ui_bg_applied, new BgState(replacement, role, radius, false));
        return true;
    }

    private static void styleButton(Button button, Ctx ctx) {
        AppTheme t = ctx.theme;
        Object tag = button.getTag(R.id.ui_bg_applied);
        Drawable bg = button.getBackground();
        boolean filled;
        if (tag instanceof BgState && ((BgState) tag).drawable == bg) {
            filled = ((BgState) tag).filled;
        } else {
            filled = false;
            if (bg instanceof GradientDrawable) {
                ColorStateList colors = ((GradientDrawable) bg).getColor();
                filled = colors != null && Ui.saturation(colors.getDefaultColor()) >= 0.2f;
            } else if (bg instanceof ColorDrawable) {
                filled = Ui.saturation(((ColorDrawable) bg).getColor()) >= 0.2f;
            }
        }
        float radius = ctx.dp(16);
        Drawable content = filled
                ? Ui.gradient(t.primary, Ui.mix(t.primary, t.accent, 0.45f),
                        GradientDrawable.Orientation.LEFT_RIGHT, radius)
                : Ui.rect(t.surface2, radius, t.stroke, Math.max(1, ctx.dp(1)));
        Drawable background = Ui.ripple(Ui.withAlpha(filled ? t.onPrimary : t.primary, 0.25f), content, radius);
        button.setBackground(background);
        button.setTag(R.id.ui_bg_applied, new BgState(background, ROLE_PRIMARY, radius, filled));
        button.setStateListAnimator(null);
        button.setAllCaps(false);
        button.setMinHeight(ctx.dp(44));
        button.setTextColor(filled ? t.onPrimary : t.text);
        button.setTag(R.id.ui_txt_applied, filled ? t.onPrimary : t.text);
    }

    private static void styleEdit(EditText edit, Ctx ctx) {
        AppTheme t = ctx.theme;
        float radius = ctx.dp(14);
        edit.setBackground(Ui.rect(t.surface, radius, t.stroke, Math.max(1, ctx.dp(1))));
        edit.setTextColor(t.text);
        edit.setHintTextColor(Ui.withAlpha(t.muted, 0.9f));
        edit.setHighlightColor(Ui.withAlpha(t.primary, 0.35f));
        edit.setPadding(Math.max(edit.getPaddingLeft(), ctx.dp(12)),
                Math.max(edit.getPaddingTop(), ctx.dp(8)),
                Math.max(edit.getPaddingRight(), ctx.dp(12)),
                Math.max(edit.getPaddingBottom(), ctx.dp(8)));
    }

    // ------------------------------------------------------------------ النصوص والخطوط
    private static void styleText(TextView text, Ctx ctx) {
        // الخط
        Typeface current = text.getTypeface();
        boolean bold;
        Object boldTag = text.getTag(R.id.ui_bold);
        if (boldTag instanceof Boolean && Fonts.isManaged(current)) {
            bold = (Boolean) boldTag;
        } else {
            bold = current != null && current.isBold();
            text.setTag(R.id.ui_bold, bold);
        }
        text.setTypeface(bold ? ctx.bold : ctx.regular);
        if (ctx.fontsOnly || text instanceof EditText
                || (text instanceof Button && !(text instanceof CompoundButton))) {
            return;
        }
        // اللون
        int currentColor = text.getCurrentTextColor();
        Object applied = text.getTag(R.id.ui_txt_applied);
        int role;
        Object roleTag = text.getTag(R.id.ui_txt_role);
        if (applied instanceof Integer && (Integer) applied == currentColor && roleTag instanceof Integer) {
            role = (Integer) roleTag;
        } else if (text.getTextColors() != null && text.getTextColors().isStateful()) {
            role = ROLE_NONE;
        } else {
            float saturation = Ui.saturation(currentColor);
            double luminance = Ui.luminance(currentColor);
            if (saturation >= 0.25f) {
                role = ROLE_NONE;
            } else if (luminance < 0.12 || luminance > 0.75) {
                role = ROLE_TEXT;
            } else {
                role = ROLE_MUTED;
            }
        }
        if (role == ROLE_NONE) {
            text.setTag(R.id.ui_txt_role, ROLE_NONE);
            text.setTag(R.id.ui_txt_applied, currentColor);
            return;
        }
        int color = role == ROLE_TEXT ? ctx.theme.text : ctx.theme.muted;
        text.setTextColor(color);
        text.setLinkTextColor(ctx.theme.primary);
        text.setTag(R.id.ui_txt_role, role);
        text.setTag(R.id.ui_txt_applied, color);
    }

    // ------------------------------------------------------------------ عناصر التحكم
    private static void styleControls(View view, Ctx ctx) {
        AppTheme t = ctx.theme;
        if (view instanceof CompoundButton) {
            CompoundButton compound = (CompoundButton) view;
            ColorStateList main = states(t.primary, t.muted);
            if (view instanceof Switch) {
                Switch toggle = (Switch) view;
                toggle.setThumbTintList(states(t.primary, Ui.mix(t.muted, t.text, 0.25f)));
                toggle.setTrackTintList(states(Ui.withAlpha(t.primary, 0.45f), Ui.withAlpha(t.muted, 0.35f)));
            } else if (view.getClass().getName().contains("Switch")) {
                tintSwitchByReflection(view, t);
            } else {
                compound.setButtonTintList(main);
            }
        } else if (view instanceof SeekBar) {
            SeekBar seek = (SeekBar) view;
            seek.setProgressTintList(ColorStateList.valueOf(t.primary));
            seek.setThumbTintList(ColorStateList.valueOf(t.primary));
            seek.setProgressBackgroundTintList(ColorStateList.valueOf(Ui.withAlpha(t.muted, 0.4f)));
        } else if (view instanceof ProgressBar) {
            ProgressBar progress = (ProgressBar) view;
            progress.setIndeterminateTintList(ColorStateList.valueOf(t.primary));
            progress.setProgressTintList(ColorStateList.valueOf(t.primary));
        } else if (view instanceof ImageView) {
            styleIcon((ImageView) view, ctx);
        }
    }

    private static ColorStateList states(int checked, int unchecked) {
        return new ColorStateList(
                new int[][] {{android.R.attr.state_checked}, {}},
                new int[] {checked, unchecked});
    }

    private static void tintSwitchByReflection(View view, AppTheme t) {
        try {
            view.getClass().getMethod("setThumbTintList", ColorStateList.class)
                    .invoke(view, states(t.primary, Ui.mix(t.muted, t.text, 0.25f)));
            view.getClass().getMethod("setTrackTintList", ColorStateList.class)
                    .invoke(view, states(Ui.withAlpha(t.primary, 0.45f), Ui.withAlpha(t.muted, 0.35f)));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // مكوّن لا يدعم التلوين
        }
    }

    /** الأيقونات الصغيرة (≤ 56dp بأبعاد صريحة) تُلوَّن بلون النص؛ الصور الكبيرة تبقى كما هي. */
    private static void styleIcon(ImageView icon, Ctx ctx) {
        ViewGroup.LayoutParams params = icon.getLayoutParams();
        if (params == null || params.width <= 0 || params.height <= 0) {
            return;
        }
        int limit = ctx.dp(56);
        if (params.width <= limit && params.height <= limit && icon.getDrawable() != null) {
            icon.setColorFilter(ctx.theme.text, PorterDuff.Mode.SRC_IN);
        }
    }
}
