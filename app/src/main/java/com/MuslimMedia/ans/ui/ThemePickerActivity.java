// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.ui;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.MuslimMedia.ans.R;

/** شاشة اختيار المظهر: الثيم والخط ومستوى الحركة مع معاينة حيّة. */
public final class ThemePickerActivity extends Activity implements Themed, ThemeManager.Listener {
    private AuroraDrawable aurora;
    private int builtVersion = -1;
    private boolean started;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.get(this).addListener(this);
        build();
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        if (aurora != null) {
            aurora.start();
        }
    }

    @Override
    protected void onStop() {
        started = false;
        if (aurora != null) {
            aurora.stop();
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        ThemeManager.get(this).removeListener(this);
        super.onDestroy();
    }

    @Override
    public boolean handleThemeChange() {
        if (builtVersion != ThemeManager.get(this).version()) {
            build();
        }
        return true;
    }

    @Override
    public void onThemeChanged() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        ThemeManager.crossfade(this, this::build);
    }

    // ------------------------------------------------------------------ البناء
    private void build() {
        final ThemeManager manager = ThemeManager.get(this);
        final AppTheme t = manager.theme();
        builtVersion = manager.version();

        if (aurora != null) {
            aurora.stop();
        }
        aurora = new AuroraDrawable(t, Motion.level(this) == Motion.FULL);
        FrameLayout root = new FrameLayout(this);
        root.setBackground(aurora);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        LinearLayout page = Builders.column(this);
        int pad = Ui.dp(this, 16);
        page.setPadding(pad, Ui.dp(this, 10), pad, Ui.dp(this, 28));
        scroll.addView(page, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        page.addView(header(t));
        page.addView(livePreview(t));
        page.addView(section(t, "الألوان", "٦ داكنة و٤ فاتحة — اضغط لتجربة الثيم فورًا"));
        page.addView(themeGrid(manager, t));
        page.addView(autoRow(manager, t));
        page.addView(section(t, "الخط", "كلها مضمّنة، تعمل دون إنترنت"));
        page.addView(fontList(manager, t));
        page.addView(section(t, "الحركة", "التأثيرات والانتقالات في كل التطبيق"));
        page.addView(motionRow(manager, t));
        page.addView(resetButton(manager, t));

        setContentView(root);
        manager.applyFonts(root);
        if (started) {
            aurora.start();
        }
        for (int index = 0; index < page.getChildCount(); index++) {
            Motion.enter(page.getChildAt(index), index);
        }
    }

    private LinearLayout.LayoutParams full(int top, int bottom) {
        return Builders.margins(Builders.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), this, 0, top, 0, bottom);
    }

    private View header(AppTheme t) {
        FrameLayout back = Builders.badge(this, t.surface2, R.drawable.ic_sawn_back, t.text, 44, 22);
        back.setOnClickListener(v -> finish());
        Motion.pressable(back);
        LinearLayout titles = Builders.column(this);
        TextView title = Builders.text(this, "المظهر والشكل", 24, t.text, true);
        TextView sub = Builders.text(this, "اجعل التطبيق على ذوقك — يتغيّر كله فورًا", 13, t.accent, false);
        titles.addView(title);
        titles.addView(sub);
        LinearLayout.LayoutParams titleParams = Builders.weight(1f);
        titleParams.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        titles.setLayoutParams(titleParams);
        back.setLayoutParams(Builders.lp(Ui.dp(this, 44), Ui.dp(this, 44)));
        LinearLayout row = Builders.row(this, back, titles);
        row.setLayoutParams(full(4, 14));
        return row;
    }

    private View livePreview(AppTheme t) {
        LinearLayout card = Builders.column(this);
        int pad = Ui.dp(this, 16);
        card.setPadding(pad, pad, pad, pad);
        card.setBackground(Ui.rect(t.surface, Ui.dpf(this, 24), t.stroke, Math.max(1, Ui.dp(this, 1))));
        Ui.elevate(card, Ui.dpf(this, 6), t.primary);
        card.addView(Builders.text(this, "معاينة حيّة", 12, t.accent, true));
        TextView headline = Builders.text(this, "بسم الله الرحمن الرحيم", 22, t.text, true);
        card.addView(headline);
        card.addView(Builders.text(this,
                "هكذا ستظهر النصوص والأزرار والبطاقات بالثيم والخط المختارين.", 14, t.muted, false));

        TextView filled = Builders.text(this, "زر رئيسي", 14, t.onPrimary, true);
        filled.setGravity(Gravity.CENTER);
        filled.setBackground(Ui.ripple(Ui.withAlpha(t.onPrimary, 0.25f),
                Ui.gradient(t.primary, Ui.mix(t.primary, t.accent, 0.45f),
                        android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, Ui.dpf(this, 16)),
                Ui.dpf(this, 16)));
        TextView tonal = Builders.text(this, "زر ثانوي", 14, t.text, true);
        tonal.setGravity(Gravity.CENTER);
        tonal.setBackground(Ui.ripple(Ui.withAlpha(t.primary, 0.25f),
                Ui.rect(t.surface2, Ui.dpf(this, 16), t.stroke, Math.max(1, Ui.dp(this, 1))), Ui.dpf(this, 16)));
        Switch toggle = new Switch(this);
        toggle.setChecked(true);
        toggle.setThumbTintList(java.util.Objects.requireNonNull(
                android.content.res.ColorStateList.valueOf(t.primary)));
        toggle.setTrackTintList(android.content.res.ColorStateList.valueOf(Ui.withAlpha(t.primary, 0.45f)));
        toggle.setTag(R.id.ui_skip, Boolean.TRUE);

        int h = Ui.dp(this, 44);
        filled.setLayoutParams(Builders.margins(new LinearLayout.LayoutParams(0, h, 1f), this, 4, 0, 4, 0));
        tonal.setLayoutParams(Builders.margins(new LinearLayout.LayoutParams(0, h, 1f), this, 4, 0, 4, 0));
        toggle.setLayoutParams(Builders.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout buttons = Builders.row(this, filled, tonal, toggle);
        buttons.setLayoutParams(full(14, 0));
        card.addView(buttons);
        card.setLayoutParams(full(0, 6));
        return card;
    }

    private View section(AppTheme t, String title, String subtitle) {
        LinearLayout box = Builders.column(this);
        box.addView(Builders.text(this, title, 18, t.text, true));
        box.addView(Builders.text(this, subtitle, 12, t.muted, false));
        box.setLayoutParams(full(18, 8));
        return box;
    }

    private View themeGrid(final ThemeManager manager, final AppTheme current) {
        LinearLayout grid = Builders.column(this);
        AppTheme[] all = Themes.ALL;
        for (int index = 0; index < all.length; index += 2) {
            LinearLayout rowLayout = new LinearLayout(this);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            for (int offset = 0; offset < 2; offset++) {
                int itemIndex = index + offset;
                // الأول يظهر على اليمين
                View cell = itemIndex < all.length
                        ? themeCard(manager, current, all[itemIndex]) : new View(this);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                params.setMargins(Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5));
                cell.setLayoutParams(params);
                rowLayout.addView(cell, 0);
            }
            grid.addView(rowLayout);
        }
        grid.setLayoutParams(full(0, 0));
        return grid;
    }

    private View themeCard(final ThemeManager manager, AppTheme current, final AppTheme option) {
        boolean selected = option.id.equals(current.id);
        LinearLayout card = Builders.column(this);
        int pad = Ui.dp(this, 8);
        card.setPadding(pad, pad, pad, pad);
        float radius = Ui.dpf(this, 20);
        card.setBackground(Ui.ripple(Ui.withAlpha(option.primary, 0.3f),
                Ui.rect(current.surface, radius, selected ? current.primary : current.stroke,
                        Math.max(1, Ui.dp(this, selected ? 2 : 1))), radius));
        if (selected) {
            Ui.elevate(card, Ui.dpf(this, 8), current.primary);
        }
        ThemePreviewView preview = new ThemePreviewView(this, option);
        preview.setLayoutParams(Builders.lp(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 112)));
        FrameLayout previewBox = new FrameLayout(this);
        previewBox.addView(preview);
        if (selected) {
            FrameLayout check = Builders.badge(this, current.primary, R.drawable.ic_ui_check,
                    current.onPrimary, 26, 16);
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26));
            params.gravity = Gravity.TOP | Gravity.LEFT;
            params.setMargins(Ui.dp(this, 6), Ui.dp(this, 6), 0, 0);
            previewBox.addView(check, params);
        }
        card.addView(previewBox);
        TextView name = Builders.text(this, option.name, 15, current.text, true);
        name.setLayoutParams(full(8, 0));
        TextView desc = Builders.text(this, option.description, 11, current.muted, false);
        card.addView(name);
        card.addView(desc);
        Motion.pressable(card);
        card.setOnClickListener(v -> {
            Motion.pop(v);
            manager.setTheme(option.id);
        });
        return card;
    }

    private View autoRow(final ThemeManager manager, AppTheme t) {
        LinearLayout texts = Builders.column(this);
        texts.addView(Builders.text(this, "اتباع وضع النظام", 15, t.text, true));
        texts.addView(Builders.text(this, "يبدّل تلقائيًا بين آخر ثيم داكن وآخر ثيم فاتح", 12, t.muted, false));
        texts.setLayoutParams(Builders.weight(1f));
        Switch toggle = new Switch(this);
        toggle.setChecked(manager.autoMode());
        toggle.setThumbTintList(android.content.res.ColorStateList.valueOf(t.primary));
        toggle.setTrackTintList(android.content.res.ColorStateList.valueOf(Ui.withAlpha(t.primary, 0.45f)));
        toggle.setTag(R.id.ui_skip, Boolean.TRUE);
        toggle.setOnCheckedChangeListener((button, checked) -> manager.setAutoMode(checked));
        LinearLayout row = Builders.row(this, texts, toggle);
        int pad = Ui.dp(this, 14);
        row.setPadding(pad, pad, pad, pad);
        row.setBackground(Ui.rect(t.surface, Ui.dpf(this, 20), t.stroke, Math.max(1, Ui.dp(this, 1))));
        row.setLayoutParams(full(8, 0));
        return row;
    }

    private View fontList(final ThemeManager manager, AppTheme t) {
        LinearLayout list = Builders.column(this);
        for (final Fonts.Option option : Fonts.ALL) {
            boolean selected = option.id.equals(manager.font().id);
            LinearLayout card = Builders.column(this);
            int pad = Ui.dp(this, 14);
            card.setPadding(pad, pad, pad, pad);
            float radius = Ui.dpf(this, 20);
            card.setBackground(Ui.ripple(Ui.withAlpha(t.primary, 0.25f),
                    Ui.rect(t.surface, radius, selected ? t.primary : t.stroke,
                            Math.max(1, Ui.dp(this, selected ? 2 : 1))), radius));

            TextView name = Builders.text(this, option.name + "  ·  " + option.description, 14, t.text, true);
            name.setTypeface(Fonts.bold(this, option));
            name.setTag(R.id.ui_skip, Boolean.TRUE);
            name.setLayoutParams(Builders.weight(1f));
            LinearLayout top;
            if (selected) {
                FrameLayout check = Builders.badge(this, t.primary, R.drawable.ic_ui_check, t.onPrimary, 24, 15);
                top = Builders.row(this, name, check);
            } else {
                top = Builders.row(this, name);
            }
            card.addView(top);
            TextView sample = Builders.text(this, "وسائل تواصل المسلم — بسم الله ١٢٣ Abc", 17, t.muted, false);
            sample.setTypeface(Fonts.regular(this, option));
            sample.setTag(R.id.ui_skip, Boolean.TRUE);
            card.addView(sample);
            card.setLayoutParams(full(5, 5));
            Motion.pressable(card);
            card.setOnClickListener(v -> {
                Motion.pop(v);
                manager.setFont(option.id);
            });
            list.addView(card);
        }
        return list;
    }

    private View motionRow(final ThemeManager manager, AppTheme t) {
        String[] titles = {"كاملة", "خفيفة", "بدون"};
        String[] subs = {"كل التأثيرات", "تلاشٍ فقط", "بلا حركة"};
        int[] levels = {Motion.FULL, Motion.LIGHT, Motion.OFF};
        View[] cells = new View[3];
        for (int index = 0; index < 3; index++) {
            final int level = levels[index];
            boolean selected = manager.motion() == level;
            LinearLayout cell = Builders.column(this);
            cell.setGravity(Gravity.CENTER);
            int pad = Ui.dp(this, 12);
            cell.setPadding(pad, pad, pad, pad);
            float radius = Ui.dpf(this, 18);
            cell.setBackground(Ui.ripple(Ui.withAlpha(t.primary, 0.25f),
                    selected ? Ui.gradient(t.primary, Ui.mix(t.primary, t.accent, 0.45f),
                            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, radius)
                            : Ui.rect(t.surface, radius, t.stroke, Math.max(1, Ui.dp(this, 1))), radius));
            TextView title = Builders.text(this, titles[index], 15, selected ? t.onPrimary : t.text, true);
            title.setGravity(Gravity.CENTER);
            TextView sub = Builders.text(this, subs[index], 11, selected ? t.onPrimary : t.muted, false);
            sub.setGravity(Gravity.CENTER);
            cell.addView(title);
            cell.addView(sub);
            cell.setTag(R.id.ui_skip, Boolean.TRUE);
            title.setTag(R.id.ui_skip, Boolean.TRUE);
            sub.setTag(R.id.ui_skip, Boolean.TRUE);
            Motion.pressable(cell);
            cell.setOnClickListener(v -> {
                manager.setMotion(level);
                Motion.pop(v);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            params.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
            cell.setLayoutParams(params);
            cells[index] = cell;
        }
        LinearLayout row = Builders.row(this, cells);
        row.setLayoutParams(full(0, 0));
        return row;
    }

    private View resetButton(final ThemeManager manager, AppTheme t) {
        TextView reset = Builders.text(this, "استعادة الإعدادات الافتراضية", 14, t.text, true);
        reset.setGravity(Gravity.CENTER);
        float radius = Ui.dpf(this, 16);
        reset.setBackground(Ui.ripple(Ui.withAlpha(t.primary, 0.25f),
                Ui.rect(t.surface2, radius, t.stroke, Math.max(1, Ui.dp(this, 1))), radius));
        reset.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 14));
        reset.setTag(R.id.ui_skip, Boolean.TRUE);
        reset.setOnClickListener(v -> {
            manager.setAutoMode(false);
            manager.setMotion(Motion.FULL);
            manager.setFont(Fonts.DEFAULT_ID);
            manager.setTheme(Themes.DEFAULT_DARK);
        });
        Motion.pressable(reset);
        reset.setLayoutParams(full(22, 0));
        return reset;
    }
}
