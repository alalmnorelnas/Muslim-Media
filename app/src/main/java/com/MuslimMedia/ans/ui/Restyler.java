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
import android.graphics.drawable.DrawableContainer;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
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
 *
 * <ul>
 *   <li>يفهم الخلفيات المركّبة (Ripple / Layer / StateList / Inset / تدرّجات) عبر الوصول لورقتها.</li>
 *   <li>يتذكر ما طبّقه على كل View فيُعيد التلوين بأمان عند تغيّر الثيم أو عند تغيير الكود القديم للألوان.</li>
 *   <li>يراقب إضافة عناصر جديدة (قوائم، حوارات) فيلوّنها قبل أول رسم لها.</li>
 * </ul>
 */
final class Restyler {
    private static final int ROLE_NONE = 0;
    private static final int ROLE_TEXT = 1;
    private static final int ROLE_MUTED = 2;
    private static final int ROLE_BG = 3;
    private static final int ROLE_SURFACE = 4;
    private static final int ROLE_PRIMARY = 5;

    /** سياق الخلفية للأبناء: بلا خلفية، داخل خلفية عادية، داخل تعبئة بلون أساسي. */
    private static final int CTX_NONE = 0;
    private static final int CTX_BG = 1;
    private static final int CTX_PRIMARY = 2;

    private static final ViewGroup.OnHierarchyChangeListener WATCHER =
            new ViewGroup.OnHierarchyChangeListener() {
                @Override
                public void onChildViewAdded(View parent, View child) {
                    styleSubtree(child);
                }

                @Override
                public void onChildViewRemoved(View parent, View child) {
                }
            };

    /** ما طبّقناه على خلفية View. */
    private static final class BgState {
        final Drawable drawable;
        final int role;
        final float radius;
        final boolean filled;
        final int version;
        /** لون ColorDrawable الذي طبّقناه (لاكتشاف تعديله في مكانه بـ setBackgroundColor). */
        final int appliedColor;

        BgState(Drawable drawable, int role, float radius, boolean filled, int version) {
            this.drawable = drawable;
            this.role = role;
            this.radius = radius;
            this.filled = filled;
            this.version = version;
            this.appliedColor = drawable instanceof ColorDrawable ? ((ColorDrawable) drawable).getColor() : 0;
        }
    }

    private static final class IconState {
        final Drawable drawable;
        final int color;
        final int version;

        IconState(Drawable drawable, int color, int version) {
            this.drawable = drawable;
            this.color = color;
            this.version = version;
        }
    }

    /** ورقة الخلفية الفعلية بعد فكّ الأغلفة. */
    private static final class Leaf {
        boolean hasColor;
        int color;
        float radius;
        boolean ripple;
    }

    private static final class Ctx {
        final Context context;
        final AppTheme theme;
        final Typeface regular;
        final Typeface bold;
        final boolean fontsOnly;
        final int version;

        Ctx(Context context, AppTheme theme, Typeface regular, Typeface bold, boolean fontsOnly, int version) {
            this.context = context;
            this.theme = theme;
            this.regular = regular;
            this.bold = bold;
            this.fontsOnly = fontsOnly;
            this.version = version;
        }

        int dp(float value) {
            return Ui.dp(context, value);
        }

        int stroke() {
            return Math.max(1, Ui.dp(context, 1));
        }
    }

    private Restyler() {
    }

    private static Ctx contextFor(Context context, boolean fontsOnly) {
        ThemeManager manager = ThemeManager.get(context);
        Fonts.Option font = manager.font();
        return new Ctx(context, manager.theme(), Fonts.regular(context, font), Fonts.bold(context, font),
                fontsOnly, manager.version());
    }

    static void apply(Activity activity, boolean fontsOnly) {
        View root = activity.findViewById(android.R.id.content);
        if (root == null) {
            return;
        }
        walk(root, contextFor(activity, fontsOnly), CTX_NONE);
    }

    /** يلوّن شجرة فرعية فورًا (تُستدعى من مراقب العناصر المضافة ومن الكود القديم). */
    static void styleSubtree(View root) {
        if (root == null) {
            return;
        }
        try {
            walk(root, contextFor(root.getContext(), false), CTX_BG);
        } catch (RuntimeException ignored) {
            // تجميلي
        }
    }

    /** يطبّق الخط فقط على أي شجرة Views (للـ Toast ونحوه). */
    static void applyFonts(View root, Context context) {
        walk(root, contextFor(context, true), CTX_NONE);
    }

    static void applyToDialog(Dialog dialog) {
        if (dialog.getWindow() == null) {
            return;
        }
        Ctx ctx = contextFor(dialog.getContext(), false);
        View decor = dialog.getWindow().getDecorView();
        dialog.getWindow().setBackgroundDrawable(new InsetDrawable(
                Ui.rect(ctx.theme.surface, ctx.dp(24), ctx.theme.stroke, ctx.stroke()), ctx.dp(18)));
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
    private static void walk(View view, Ctx ctx, int bgCtx) {
        if (view.getTag(R.id.ui_skip) != null || view instanceof WebView
                || view instanceof SurfaceView || view instanceof TextureView
                || view.getClass().getName().contains("PlayerView")) {
            return;
        }
        int childrenCtx = bgCtx;
        try {
            if (!ctx.fontsOnly) {
                childrenCtx = styleBackground(view, ctx, bgCtx);
            }
            if (view instanceof TextView) {
                styleText((TextView) view, ctx, bgCtx);
            }
            if (!ctx.fontsOnly) {
                styleControls(view, ctx, childrenCtx);
            }
        } catch (RuntimeException ignored) {
            // التنسيق تجميلي: لا يجوز أن يُسقط الشاشة أبدًا
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            if (!ctx.fontsOnly && group.getTag(R.id.ui_listener) == null) {
                group.setOnHierarchyChangeListener(WATCHER);
                group.setTag(R.id.ui_listener, Boolean.TRUE);
            }
            for (int index = 0; index < group.getChildCount(); index++) {
                walk(group.getChildAt(index), ctx, childrenCtx);
            }
        }
    }

    // ------------------------------------------------------------------ الخلفيات
    /** يفكّ الأغلفة (Ripple/Layer/StateList/Inset) ويصل لورقة اللون الفعلية. */
    private static Leaf leafOf(Drawable drawable) {
        Leaf leaf = new Leaf();
        Drawable current = drawable;
        for (int guard = 0; current != null && guard < 8; guard++) {
            if (current instanceof RippleDrawable) {
                leaf.ripple = true;
                LayerDrawable layers = (LayerDrawable) current;
                current = layers.getNumberOfLayers() > 0 ? layers.getDrawable(0) : null;
            } else if (current instanceof LayerDrawable) {
                LayerDrawable layers = (LayerDrawable) current;
                current = layers.getNumberOfLayers() > 0 ? layers.getDrawable(0) : null;
            } else if (current instanceof DrawableContainer) {
                Drawable next = current.getCurrent();
                if (next == null || next == current) {
                    break;
                }
                current = next;
            } else if (current instanceof InsetDrawable) {
                current = ((InsetDrawable) current).getDrawable();
            } else {
                break;
            }
        }
        if (current instanceof ColorDrawable) {
            leaf.color = ((ColorDrawable) current).getColor();
            leaf.hasColor = (leaf.color >>> 24) >= 0x30;
        } else if (current instanceof GradientDrawable) {
            GradientDrawable shape = (GradientDrawable) current;
            ColorStateList solid = shape.getColor();
            if (solid != null) {
                leaf.color = solid.getDefaultColor();
                leaf.hasColor = (leaf.color >>> 24) >= 0x30;
            } else {
                int[] colors = shape.getColors();
                if (colors != null && colors.length > 0) {
                    leaf.color = colors[0];
                    leaf.hasColor = (leaf.color >>> 24) >= 0x30;
                }
            }
            leaf.radius = shape.getCornerRadius();
            if (leaf.radius <= 0f) {
                float[] radii = shape.getCornerRadii();
                if (radii != null && radii.length > 0) {
                    leaf.radius = radii[0];
                }
            }
        }
        return leaf;
    }

    private static int styleBackground(View view, Ctx ctx, int bgCtx) {
        if (view instanceof EditText) {
            styleEdit((EditText) view, ctx);
            return bgCtx;
        }
        if (view instanceof Button && !(view instanceof CompoundButton)) {
            styleButton((Button) view, ctx);
            return bgCtx;
        }
        if (view instanceof ProgressBar) {
            return bgCtx;
        }
        Drawable bg = view.getBackground();
        if (bg == null) {
            return bgCtx;
        }
        Object tag = view.getTag(R.id.ui_bg_applied);
        int role;
        float radius;
        boolean ripple = false;
        // View.setBackgroundColor() يغيّر لون الـ ColorDrawable الحالي "في مكانه" دون استبداله،
        // فنفس الكائن لا يعني أنه ما زال لوننا: نقارن اللون أيضًا.
        boolean ours = tag instanceof BgState && ((BgState) tag).drawable == bg
                && !(bg instanceof ColorDrawable
                        && ((ColorDrawable) bg).getColor() != ((BgState) tag).appliedColor);
        if (ours) {
            BgState state = (BgState) tag;
            if (state.version == ctx.version) {
                return state.role == ROLE_PRIMARY ? CTX_PRIMARY : CTX_BG;
            }
            role = state.role;
            radius = state.radius;
            ripple = state.filled; // نعيد استخدام الحقل لتذكّر وجود Ripple
        } else {
            Leaf leaf = leafOf(bg);
            if (!leaf.hasColor) {
                return bgCtx;
            }
            radius = leaf.radius;
            ripple = leaf.ripple;
            role = Ui.saturation(leaf.color) < 0.2f
                    ? (bgCtx == CTX_NONE ? ROLE_BG : ROLE_SURFACE) : ROLE_PRIMARY;
        }
        AppTheme t = ctx.theme;
        Drawable content;
        if (role == ROLE_BG) {
            // تدرّج الثيم (وليس لونًا مفردًا): أوضح ظهورًا، ولا يتأثر بتعديل اللون في مكانه
            content = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[] {t.bg0, t.bg1, t.bg2});
        } else if (role == ROLE_PRIMARY) {
            content = Ui.rect(t.primary, radius);
        } else {
            content = radius > 0
                    ? Ui.rect(t.surface, radius, t.stroke, ctx.stroke())
                    : new ColorDrawable(t.surface);
        }
        Drawable replacement = ripple && role != ROLE_BG
                ? Ui.ripple(Ui.withAlpha(role == ROLE_PRIMARY ? t.onPrimary : t.primary, 0.25f), content,
                        Math.max(radius, 1f))
                : content;
        view.setBackground(replacement);
        view.setTag(R.id.ui_bg_applied, new BgState(replacement, role, radius, ripple, ctx.version));
        return role == ROLE_PRIMARY ? CTX_PRIMARY : CTX_BG;
    }

    private static void styleButton(Button button, Ctx ctx) {
        AppTheme t = ctx.theme;
        Object tag = button.getTag(R.id.ui_bg_applied);
        Drawable bg = button.getBackground();
        boolean filled;
        boolean ours = tag instanceof BgState && ((BgState) tag).drawable == bg;
        if (ours) {
            filled = ((BgState) tag).filled;
        } else {
            Leaf leaf = leafOf(bg);
            filled = leaf.hasColor && Ui.saturation(leaf.color) >= 0.2f;
        }
        int wantedText = filled ? t.onPrimary : t.text;
        if (button.getCurrentTextColor() != wantedText) {
            button.setTextColor(wantedText);
        }
        if (ours && ((BgState) tag).version == ctx.version) {
            return;
        }
        float radius = ctx.dp(16);
        Drawable content = filled
                ? Ui.gradient(t.primary, Ui.mix(t.primary, t.accent, 0.45f),
                        GradientDrawable.Orientation.LEFT_RIGHT, radius)
                : Ui.rect(t.surface2, radius, t.stroke, ctx.stroke());
        Drawable background = Ui.ripple(Ui.withAlpha(filled ? t.onPrimary : t.primary, 0.25f), content, radius);
        button.setBackground(background);
        button.setTag(R.id.ui_bg_applied, new BgState(background, ROLE_PRIMARY, radius, filled, ctx.version));
        button.setStateListAnimator(null);
        button.setAllCaps(false);
        button.setMinHeight(ctx.dp(44));
    }

    private static void styleEdit(EditText edit, Ctx ctx) {
        AppTheme t = ctx.theme;
        Object tag = edit.getTag(R.id.ui_bg_applied);
        if (tag instanceof BgState && ((BgState) tag).drawable == edit.getBackground()
                && ((BgState) tag).version == ctx.version) {
            return;
        }
        float radius = ctx.dp(14);
        Drawable background = Ui.rect(t.surface, radius, t.stroke, ctx.stroke());
        edit.setBackground(background);
        edit.setTag(R.id.ui_bg_applied, new BgState(background, ROLE_SURFACE, radius, false, ctx.version));
        edit.setTextColor(t.text);
        edit.setHintTextColor(Ui.withAlpha(t.muted, 0.9f));
        edit.setHighlightColor(Ui.withAlpha(t.primary, 0.35f));
        edit.setPadding(Math.max(edit.getPaddingLeft(), ctx.dp(12)),
                Math.max(edit.getPaddingTop(), ctx.dp(8)),
                Math.max(edit.getPaddingRight(), ctx.dp(12)),
                Math.max(edit.getPaddingBottom(), ctx.dp(8)));
    }

    // ------------------------------------------------------------------ النصوص والخطوط
    private static void styleText(TextView text, Ctx ctx, int bgCtx) {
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
        AppTheme t = ctx.theme;
        int currentColor = text.getCurrentTextColor();
        Object applied = text.getTag(R.id.ui_txt_applied);
        Object roleTag = text.getTag(R.id.ui_txt_role);
        int role;
        if (applied instanceof Integer && roleTag instanceof Integer && (Integer) applied == currentColor) {
            role = (Integer) roleTag; // لم يتغيّر منذ أن لوّنّاه
        } else {
            role = classifyText(text, currentColor); // لونه الكود القديم (أو أول مرة)
        }
        int color;
        if (role == ROLE_NONE) {
            text.setTag(R.id.ui_txt_role, ROLE_NONE);
            text.setTag(R.id.ui_txt_applied, currentColor);
            return;
        } else if (role == ROLE_MUTED) {
            color = bgCtx == CTX_PRIMARY ? Ui.withAlpha(t.onPrimary, 0.8f) : t.muted;
        } else if (role == ROLE_PRIMARY) {
            color = bgCtx == CTX_PRIMARY ? t.onPrimary : t.primary;
        } else {
            color = bgCtx == CTX_PRIMARY ? t.onPrimary : t.text;
        }
        if (currentColor != color) {
            text.setTextColor(color);
            text.setLinkTextColor(t.primary);
        }
        text.setTag(R.id.ui_txt_role, role);
        text.setTag(R.id.ui_txt_applied, color);
    }

    private static int classifyText(TextView text, int color) {
        ColorStateList colors = text.getTextColors();
        if (colors != null && colors.isStateful()) {
            return ROLE_NONE;
        }
        float saturation = Ui.saturation(color);
        double luminance = Ui.luminance(color);
        if (saturation >= 0.25f) {
            return isWarm(color) ? ROLE_NONE : ROLE_PRIMARY;
        }
        if (luminance < 0.12 || luminance > 0.75) {
            return ROLE_TEXT;
        }
        return ROLE_MUTED;
    }

    /** الأحمر/البرتقالي (تنبيهات) يبقى كما هو؛ بقية الألوان المشبعة تتبع لون الثيم الأساسي. */
    private static boolean isWarm(int color) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(color, hsv);
        return hsv[0] < 40f || hsv[0] > 330f;
    }

    // ------------------------------------------------------------------ عناصر التحكم
    private static void styleControls(View view, Ctx ctx, int bgCtx) {
        AppTheme t = ctx.theme;
        if (view instanceof ImageView) {
            styleIcon((ImageView) view, ctx, bgCtx);
            return;
        }
        Object seen = view.getTag(R.id.ui_ver);
        if (seen instanceof Integer && (Integer) seen == ctx.version) {
            return;
        }
        if (view instanceof CompoundButton) {
            CompoundButton compound = (CompoundButton) view;
            if (view instanceof Switch) {
                Switch toggle = (Switch) view;
                toggle.setThumbTintList(states(t.primary, Ui.mix(t.muted, t.text, 0.25f)));
                toggle.setTrackTintList(states(Ui.withAlpha(t.primary, 0.45f), Ui.withAlpha(t.muted, 0.35f)));
            } else if (view.getClass().getName().contains("Switch")) {
                tintSwitchByReflection(view, t);
            } else {
                compound.setButtonTintList(states(t.primary, t.muted));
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
        } else {
            return;
        }
        view.setTag(R.id.ui_ver, ctx.version);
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

    /**
     * الأيقونات الصغيرة (حجم الرسمة ≤ 72dp أو صندوقها ≤ 56dp) تُلوَّن بلون الثيم الأساسي،
     * أو بلون "فوق الأساسي" إذا كانت على تعبئة بلون أساسي. الصور الكبيرة تبقى كما هي.
     */
    private static void styleIcon(ImageView icon, Ctx ctx, int bgCtx) {
        Drawable drawable = icon.getDrawable();
        if (drawable == null) {
            return;
        }
        int iw = drawable.getIntrinsicWidth();
        int ih = drawable.getIntrinsicHeight();
        boolean smallArt = iw > 0 && ih > 0 && iw <= ctx.dp(72) && ih <= ctx.dp(72);
        ViewGroup.LayoutParams params = icon.getLayoutParams();
        boolean smallBox = params != null && params.width > 0 && params.height > 0
                && params.width <= ctx.dp(56) && params.height <= ctx.dp(56);
        if (!smallArt && !smallBox) {
            return;
        }
        Object tag = icon.getTag(R.id.ui_bg_applied);
        boolean onPrimary = bgCtx == CTX_PRIMARY
                || (tag instanceof BgState && ((BgState) tag).role == ROLE_PRIMARY
                        && ((BgState) tag).drawable == icon.getBackground());
        int color = onPrimary ? ctx.theme.onPrimary : ctx.theme.primary;
        Object state = icon.getTag(R.id.ui_icon);
        if (state instanceof IconState && ((IconState) state).drawable == drawable
                && ((IconState) state).color == color && ((IconState) state).version == ctx.version) {
            return;
        }
        icon.setColorFilter(color, PorterDuff.Mode.SRC_IN);
        icon.setTag(R.id.ui_icon, new IconState(drawable, color, ctx.version));
    }
}
