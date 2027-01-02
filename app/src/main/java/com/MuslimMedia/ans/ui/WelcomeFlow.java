// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.MuslimMedia.ans.R;

/**
 * شاشة البداية: شعار متوهّج على خلفية "شفق" متحركة، ثم (عند أول تشغيل فقط) صفحات ترحيب
 * تنتهي باختيار المظهر والخط.
 */
public final class WelcomeFlow {
    public interface Callback {
        void onFinished();
    }

    private static final int PAGE_COUNT = 4;

    private final Activity activity;
    private final ThemeManager manager;
    private final AppTheme t;
    private final boolean firstRun;
    private final Callback callback;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final FrameLayout root;
    private final AuroraDrawable aurora;
    private final FrameLayout splashLayer;
    private final LinearLayout pagesLayer;
    private final FrameLayout pageHost;
    private final LinearLayout dots;
    private final TextView nextButton;
    private final TextView skipButton;
    private View currentPage;
    private int page = -1;
    private boolean finished;

    public WelcomeFlow(Activity activity, boolean firstRun, int startPage, boolean skipSplash,
            Callback callback) {
        this.activity = activity;
        this.manager = ThemeManager.get(activity);
        this.t = manager.theme();
        this.firstRun = firstRun;
        this.callback = callback;

        root = new FrameLayout(activity);
        aurora = new AuroraDrawable(t, Motion.level(activity) == Motion.FULL);
        root.setBackground(aurora);

        pagesLayer = Builders.column(activity);
        pageHost = new FrameLayout(activity);
        pagesLayer.addView(pageHost, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        dots = new LinearLayout(activity);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER);
        nextButton = Builders.text(activity, "", 16, t.onPrimary, true);
        skipButton = Builders.text(activity, "تخطي", 14, t.muted, true);
        pagesLayer.addView(buildBottomBar());
        pagesLayer.setVisibility(View.GONE);
        root.addView(pagesLayer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        splashLayer = buildSplash();
        root.addView(splashLayer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        manager.applyFonts(root);

        if (skipSplash && firstRun) {
            splashLayer.setVisibility(View.GONE);
            pagesLayer.setVisibility(View.VISIBLE);
            go(Math.max(0, Math.min(PAGE_COUNT - 1, startPage)));
        } else {
            runSplash();
        }
    }

    public View root() {
        return root;
    }

    public int page() {
        return Math.max(0, page);
    }

    public void onStart() {
        aurora.start();
    }

    public void onStop() {
        aurora.stop();
    }

    public void release() {
        handler.removeCallbacksAndMessages(null);
        aurora.stop();
    }

    /** @return true إذا استهلكت زر الرجوع. */
    public boolean onBack() {
        if (pagesLayer.getVisibility() == View.VISIBLE && page > 0) {
            go(page - 1);
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ Splash
    private FrameLayout buildSplash() {
        FrameLayout layer = new FrameLayout(activity);
        LinearLayout column = Builders.column(activity);
        column.setGravity(Gravity.CENTER);
        GlowLogoView logo = new GlowLogoView(activity, t, Motion.level(activity) == Motion.FULL);
        int size = Ui.dp(activity, 240);
        logo.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        logo.setTag(R.id.ui_skip, Boolean.TRUE);
        TextView title = Builders.text(activity, activity.getString(R.string.app_name), 28, t.text, true);
        title.setTypeface(Fonts.bold(activity, Fonts.byId("amiri")));
        title.setGravity(Gravity.CENTER);
        TextView tagline = Builders.text(activity, activity.getString(R.string.welcome_tagline), 15, t.muted, false);
        tagline.setTypeface(Fonts.regular(activity, Fonts.byId("amiri")));
        tagline.setGravity(Gravity.CENTER);
        column.addView(logo);
        column.addView(title);
        column.addView(tagline);
        column.setTag(R.id.ui_skip, Boolean.TRUE);
        layer.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        layer.setTag(R.id.ui_skip, Boolean.TRUE);
        return layer;
    }

    private void runSplash() {
        int level = Motion.level(activity);
        View column = splashLayer.getChildAt(0);
        if (level != Motion.OFF && column instanceof LinearLayout) {
            LinearLayout group = (LinearLayout) column;
            View logo = group.getChildAt(0);
            logo.setScaleX(0.55f);
            logo.setScaleY(0.55f);
            logo.setAlpha(0f);
            logo.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(760L)
                    .setInterpolator(new OvershootInterpolator(1.4f)).start();
            for (int index = 1; index < group.getChildCount(); index++) {
                View child = group.getChildAt(index);
                child.setAlpha(0f);
                child.setTranslationY(Ui.dpf(activity, 18));
                child.animate().alpha(1f).translationY(0f).setStartDelay(260L + 140L * index)
                        .setDuration(520L).setInterpolator(new DecelerateInterpolator(2f)).start();
            }
        }
        long hold = level == Motion.OFF ? 250L : (firstRun ? 1500L : 1250L);
        handler.postDelayed(() -> {
            if (firstRun) {
                showPages();
            } else {
                finish();
            }
        }, hold);
    }

    private void showPages() {
        pagesLayer.setVisibility(View.VISIBLE);
        go(0);
        if (Motion.level(activity) == Motion.OFF) {
            splashLayer.setVisibility(View.GONE);
            return;
        }
        pagesLayer.setAlpha(0f);
        pagesLayer.animate().alpha(1f).setDuration(420L).start();
        splashLayer.animate().alpha(0f).setDuration(380L)
                .withEndAction(() -> splashLayer.setVisibility(View.GONE)).start();
    }

    private void finish() {
        if (finished) {
            return;
        }
        finished = true;
        callback.onFinished();
    }

    // ------------------------------------------------------------------ شريط الأزرار السفلي
    private View buildBottomBar() {
        int pad = Ui.dp(activity, 18);
        nextButton.setGravity(Gravity.CENTER);
        float radius = Ui.dpf(activity, 20);
        nextButton.setBackground(Ui.ripple(Ui.withAlpha(t.onPrimary, 0.25f),
                Ui.gradient(t.primary, Ui.mix(t.primary, t.accent, 0.5f),
                        GradientDrawable.Orientation.LEFT_RIGHT, radius), radius));
        Ui.elevate(nextButton, Ui.dpf(activity, 6), t.primary);
        nextButton.setPadding(Ui.dp(activity, 26), 0, Ui.dp(activity, 26), 0);
        nextButton.setMinWidth(Ui.dp(activity, 150));
        nextButton.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                Ui.dp(activity, 54)));
        nextButton.setTag(R.id.ui_skip, Boolean.TRUE);
        nextButton.setOnClickListener(v -> {
            if (page >= PAGE_COUNT - 1) {
                finish();
            } else {
                go(page + 1);
            }
        });
        Motion.pressable(nextButton);

        skipButton.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 12), Ui.dp(activity, 14), Ui.dp(activity, 12));
        skipButton.setTag(R.id.ui_skip, Boolean.TRUE);
        skipButton.setOnClickListener(v -> go(PAGE_COUNT - 1));

        LinearLayout.LayoutParams dotsParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        dots.setLayoutParams(dotsParams);
        dots.setTag(R.id.ui_skip, Boolean.TRUE);

        LinearLayout bar = Builders.row(activity, nextButton, dots, skipButton);
        bar.setPadding(pad, Ui.dp(activity, 8), pad, Ui.dp(activity, 20));
        return bar;
    }

    private void updateChrome() {
        dots.removeAllViews();
        for (int index = 0; index < PAGE_COUNT; index++) {
            View dot = new View(activity);
            boolean active = index == page;
            int w = Ui.dp(activity, active ? 22 : 8);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(w, Ui.dp(activity, 8));
            params.setMargins(Ui.dp(activity, 3), 0, Ui.dp(activity, 3), 0);
            dot.setLayoutParams(params);
            dot.setBackground(Ui.rect(active ? t.primary : Ui.withAlpha(t.muted, 0.45f), Ui.dpf(activity, 4)));
            dots.addView(dot);
        }
        boolean last = page >= PAGE_COUNT - 1;
        nextButton.setText(last ? activity.getString(R.string.welcome_start) : "التالي");
        skipButton.setVisibility(last ? View.INVISIBLE : View.VISIBLE);
    }

    // ------------------------------------------------------------------ الصفحات
    private void go(int target) {
        if (target == page) {
            return;
        }
        boolean forward = target > page;
        View old = currentPage;
        View next = buildPage(target);
        pageHost.addView(next, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        manager.applyFonts(next);
        page = target;
        currentPage = next;
        updateChrome();

        int level = Motion.level(activity);
        if (old == null || level == Motion.OFF) {
            if (old != null) {
                pageHost.removeView(old);
            }
            return;
        }
        // العربية: الصفحة التالية تدخل من اليسار والقديمة تخرج لليمين
        float dx = Ui.dpf(activity, 52) * (forward ? 1 : -1);
        next.setAlpha(0f);
        next.setTranslationX(-dx);
        next.animate().alpha(1f).translationX(0f).setDuration(380L)
                .setInterpolator(new DecelerateInterpolator(2f)).start();
        final View outgoing = old;
        outgoing.animate().alpha(0f).translationX(dx).setDuration(260L)
                .withEndAction(() -> pageHost.removeView(outgoing)).start();
        if (next instanceof ViewGroup) {
            ViewGroup content = (ViewGroup) next;
            View inner = content.getChildCount() > 0 ? content.getChildAt(0) : null;
            if (inner instanceof ViewGroup) {
                ViewGroup list = (ViewGroup) inner;
                for (int index = 0; index < list.getChildCount(); index++) {
                    Motion.enter(list.getChildAt(index), index + 1);
                }
            }
        }
    }

    private View buildPage(int index) {
        switch (index) {
            case 0:
                return heroPage();
            case 1:
                return featuresPage();
            case 2:
                return themePage();
            default:
                return startPage();
        }
    }

    private ScrollView scrollPage(LinearLayout content) {
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        int pad = Ui.dp(activity, 20);
        content.setPadding(pad, Ui.dp(activity, 28), pad, Ui.dp(activity, 12));
        scroll.addView(content, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private View heroPage() {
        LinearLayout content = Builders.column(activity);
        content.setGravity(Gravity.CENTER);
        GlowLogoView logo = new GlowLogoView(activity, t, Motion.level(activity) == Motion.FULL);
        logo.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(activity, 230), Ui.dp(activity, 230)));
        logo.setTag(R.id.ui_skip, Boolean.TRUE);
        TextView eyebrow = Builders.text(activity, activity.getString(R.string.welcome_eyebrow), 15, t.accent, true);
        eyebrow.setGravity(Gravity.CENTER);
        TextView title = Builders.text(activity, activity.getString(R.string.app_name), 32, t.text, true);
        title.setTypeface(Fonts.bold(activity, Fonts.byId("amiri")));
        title.setGravity(Gravity.CENTER);
        TextView tagline = Builders.text(activity, activity.getString(R.string.welcome_tagline), 17, t.muted, false);
        tagline.setTypeface(Fonts.regular(activity, Fonts.byId("amiri")));
        tagline.setGravity(Gravity.CENTER);
        TextView footer = Builders.text(activity, activity.getString(R.string.welcome_footer), 13, t.muted, false);
        footer.setGravity(Gravity.CENTER);
        footer.setLayoutParams(Builders.margins(Builders.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), activity, 0, 22, 0, 0));
        content.addView(logo);
        content.addView(eyebrow);
        content.addView(title);
        content.addView(tagline);
        content.addView(footer);
        ScrollView scroll = scrollPage(content);
        return scroll;
    }

    private View featureCard(int icon, int titleRes, int bodyRes) {
        LinearLayout text = Builders.column(activity);
        text.addView(Builders.text(activity, activity.getString(titleRes), 17, t.text, true));
        text.addView(Builders.text(activity, activity.getString(bodyRes), 13, t.muted, false));
        text.setLayoutParams(Builders.margins(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f), activity, 0, 0, 12, 0));
        FrameLayout badge = Builders.badge(activity, Ui.withAlpha(t.primary, 0.18f), icon, t.primary, 50, 26);
        LinearLayout row = Builders.row(activity, badge, text);
        int pad = Ui.dp(activity, 14);
        row.setPadding(pad, pad, pad, pad);
        float radius = Ui.dpf(activity, 22);
        row.setBackground(Ui.rect(t.surface, radius, t.stroke, Math.max(1, Ui.dp(activity, 1))));
        row.setLayoutParams(Builders.margins(Builders.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), activity, 0, 6, 0, 6));
        return row;
    }

    private View featuresPage() {
        LinearLayout content = Builders.column(activity);
        content.addView(Builders.text(activity, activity.getString(R.string.welcome_section_title), 26, t.text, true));
        TextView intro = Builders.text(activity, activity.getString(R.string.welcome_section_intro), 14, t.muted, false);
        intro.setLayoutParams(Builders.margins(Builders.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), activity, 0, 4, 0, 10));
        content.addView(intro);
        content.addView(featureCard(R.drawable.ic_sawn_search, R.string.welcome_browser_title, R.string.welcome_browser_body));
        content.addView(featureCard(R.drawable.ic_ui_eye_off, R.string.welcome_blur_title, R.string.welcome_blur_body));
        content.addView(featureCard(R.drawable.ic_ui_face, R.string.welcome_filter_title, R.string.welcome_filter_body));
        content.addView(featureCard(R.drawable.ic_sawn_timer, R.string.welcome_time_title, R.string.welcome_time_body));
        content.addView(featureCard(R.drawable.ic_ui_dhikr, R.string.welcome_dhikr_title, R.string.welcome_dhikr_body));
        return scrollPage(content);
    }

    private View swatch(final AppTheme option) {
        boolean selected = option.id.equals(t.id);
        LinearLayout cell = Builders.column(activity);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout disc = new FrameLayout(activity);
        int size = Ui.dp(activity, 58);
        GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {option.bg0, option.bg2});
        fill.setShape(GradientDrawable.OVAL);
        fill.setStroke(Ui.dp(activity, selected ? 3 : 1), selected ? t.primary : t.stroke);
        disc.setBackground(fill);
        View dot = new View(activity);
        dot.setBackground(Ui.oval(option.primary));
        FrameLayout.LayoutParams dotParams = new FrameLayout.LayoutParams(Ui.dp(activity, 22), Ui.dp(activity, 22),
                Gravity.CENTER);
        disc.addView(dot, dotParams);
        View accent = new View(activity);
        accent.setBackground(Ui.oval(option.accent));
        FrameLayout.LayoutParams accentParams = new FrameLayout.LayoutParams(Ui.dp(activity, 12), Ui.dp(activity, 12),
                Gravity.BOTTOM | Gravity.RIGHT);
        accentParams.setMargins(0, 0, Ui.dp(activity, 8), Ui.dp(activity, 8));
        disc.addView(accent, accentParams);
        disc.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        TextView name = Builders.text(activity, option.name, 11, selected ? t.text : t.muted, selected);
        name.setGravity(Gravity.CENTER);
        cell.addView(disc);
        cell.addView(name);
        cell.setTag(R.id.ui_skip, Boolean.TRUE);
        name.setTag(R.id.ui_skip, Boolean.TRUE);
        cell.setOnClickListener(v -> {
            Motion.pop(v);
            manager.setTheme(option.id);
        });
        Motion.pressable(cell);
        return cell;
    }

    private View themePage() {
        LinearLayout content = Builders.column(activity);
        content.addView(Builders.text(activity, "اختر مظهرك", 26, t.text, true));
        TextView hint = Builders.text(activity,
                "يتغيّر التطبيق كله فورًا. وتقدر تعدّله لاحقًا من زر الألوان في الشاشة الرئيسية.", 14, t.muted, false);
        hint.setLayoutParams(Builders.margins(Builders.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), activity, 0, 4, 0, 12));
        content.addView(hint);

        int columns = 5;
        for (int start = 0; start < Themes.ALL.length; start += columns) {
            LinearLayout line = new LinearLayout(activity);
            line.setOrientation(LinearLayout.HORIZONTAL);
            for (int offset = 0; offset < columns; offset++) {
                int itemIndex = start + offset;
                View cell = itemIndex < Themes.ALL.length ? swatch(Themes.ALL[itemIndex]) : new View(activity);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                params.setMargins(0, Ui.dp(activity, 6), 0, Ui.dp(activity, 6));
                cell.setLayoutParams(params);
                line.addView(cell, 0);
            }
            content.addView(line);
        }

        content.addView(Builders.text(activity, "الخط", 18, t.text, true));
        content.getChildAt(content.getChildCount() - 1).setLayoutParams(Builders.margins(
                Builders.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
                activity, 0, 14, 0, 6));
        HorizontalScrollView chipsScroll = new HorizontalScrollView(activity);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(activity);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        for (int index = Fonts.ALL.length - 1; index >= 0; index--) {
            final Fonts.Option option = Fonts.ALL[index];
            boolean selected = option.id.equals(manager.font().id);
            TextView chip = Builders.text(activity, option.name, 15, selected ? t.onPrimary : t.text, true);
            chip.setTypeface(Fonts.bold(activity, option));
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 9), Ui.dp(activity, 16), Ui.dp(activity, 9));
            float radius = Ui.dpf(activity, 20);
            chip.setBackground(Ui.ripple(Ui.withAlpha(t.primary, 0.25f),
                    selected ? Ui.gradient(t.primary, Ui.mix(t.primary, t.accent, 0.45f),
                            GradientDrawable.Orientation.LEFT_RIGHT, radius)
                            : Ui.rect(t.surface, radius, t.stroke, Math.max(1, Ui.dp(activity, 1))), radius));
            chip.setTag(R.id.ui_skip, Boolean.TRUE);
            chip.setOnClickListener(v -> {
                Motion.pop(v);
                manager.setFont(option.id);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMargins(Ui.dp(activity, 4), 0, Ui.dp(activity, 4), 0);
            chips.addView(chip, params);
        }
        chipsScroll.addView(chips);
        content.addView(chipsScroll);
        chipsScroll.post(() -> chipsScroll.fullScroll(View.FOCUS_RIGHT));

        TextView sample = Builders.text(activity, "بسم الله الرحمن الرحيم", 24, t.text, true);
        sample.setGravity(Gravity.CENTER);
        float radius = Ui.dpf(activity, 22);
        sample.setBackground(Ui.rect(t.surface, radius, t.stroke, Math.max(1, Ui.dp(activity, 1))));
        sample.setPadding(0, Ui.dp(activity, 22), 0, Ui.dp(activity, 22));
        sample.setLayoutParams(Builders.margins(Builders.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), activity, 0, 16, 0, 0));
        content.addView(sample);
        return scrollPage(content);
    }

    private View startPage() {
        LinearLayout content = Builders.column(activity);
        content.setGravity(Gravity.CENTER);
        FrameLayout check = Builders.badge(activity, t.primary, R.drawable.ic_ui_check, t.onPrimary, 96, 52);
        check.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(activity, 96), Ui.dp(activity, 96)));
        Ui.elevate(check, Ui.dpf(activity, 10), t.primary);
        TextView title = Builders.text(activity, "كل شيء جاهز", 28, t.text, true);
        title.setGravity(Gravity.CENTER);
        title.setLayoutParams(Builders.margins(Builders.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), activity, 0, 18, 0, 8));
        TextView tip = Builders.text(activity, activity.getString(R.string.welcome_tip), 14, t.muted, false);
        tip.setGravity(Gravity.CENTER);
        float radius = Ui.dpf(activity, 22);
        tip.setBackground(Ui.rect(t.surface, radius, t.stroke, Math.max(1, Ui.dp(activity, 1))));
        int pad = Ui.dp(activity, 18);
        tip.setPadding(pad, pad, pad, pad);
        content.addView(check);
        content.addView(title);
        content.addView(tip);
        check.setScaleX(0f);
        check.setScaleY(0f);
        check.animate().scaleX(1f).scaleY(1f).setStartDelay(260L).setDuration(520L)
                .setInterpolator(new OvershootInterpolator(2.4f)).start();
        return scrollPage(content);
    }
}
