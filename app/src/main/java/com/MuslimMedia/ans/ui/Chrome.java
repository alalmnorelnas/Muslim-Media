// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.ui;

import android.app.Activity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;

import com.MuslimMedia.ans.R;

/** لمسات خاصة بالشاشة الرئيسية القديمة: زر المظهر في الشريط العلوي وكروت الأيقونات المتحركة. */
public final class Chrome {
    private static final int[] TILES = {
        R.id.imageview1, R.id.imageview2, R.id.imageview3, R.id.imageview4, R.id.imo, R.id.wts
    };

    private Chrome() {
    }

    /** يُستدعى مرة من الشاشة الرئيسية (آمن للتكرار). */
    public static void attach(Activity activity) {
        View decor = activity.getWindow().getDecorView();
        if (decor.getTag(R.id.ui_chrome_done) != null) {
            return;
        }
        decor.setTag(R.id.ui_chrome_done, Boolean.TRUE);
        View toolbar = activity.findViewById(R.id.toolbar);
        if (toolbar instanceof LinearLayout) {
            ImageButton button = new ImageButton(activity);
            int size = Ui.dp(activity, 44);
            button.setLayoutParams(new LinearLayout.LayoutParams(size, size));
            button.setImageResource(R.drawable.ic_ui_palette);
            button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            button.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 10), Ui.dp(activity, 10), Ui.dp(activity, 10));
            button.setContentDescription("تغيير المظهر");
            button.setTag(R.id.ui_skip, Boolean.TRUE);
            button.setOnClickListener(v -> ThemeManager.openPicker(activity));
            Motion.pressable(button);
            ((LinearLayout) toolbar).addView(button, 0);
        }
        refresh(activity);
        for (int index = 0; index < TILES.length; index++) {
            View tile = activity.findViewById(TILES[index]);
            if (tile != null) {
                tile.setTag(R.id.ui_skip, Boolean.TRUE); // الكروت لها تنسيقها الخاص
                Motion.pressable(tile);
                Motion.enter(tile, index + 1);
            }
        }
    }

    /** إعادة تلوين عناصر الشاشة الرئيسية عند تغيّر الثيم. */
    static void refresh(Activity activity) {
        if (activity.getWindow().getDecorView().getTag(R.id.ui_chrome_done) == null) {
            return;
        }
        AppTheme t = ThemeManager.get(activity).theme();
        View toolbar = activity.findViewById(R.id.toolbar);
        if (toolbar instanceof LinearLayout) {
            View button = ((LinearLayout) toolbar).getChildAt(0);
            if (button instanceof ImageButton) {
                button.setBackground(Ui.ripple(Ui.withAlpha(t.primary, 0.25f),
                        Ui.oval(Ui.withAlpha(t.primary, 0.16f)), Ui.dpf(activity, 22)));
                ((ImageButton) button).setColorFilter(t.primary);
            }
        }
        float radius = Ui.dpf(activity, 22);
        for (int id : TILES) {
            View tile = activity.findViewById(id);
            if (!(tile instanceof ImageView)) {
                continue;
            }
            int pad = Ui.dp(activity, 6);
            tile.setPadding(pad, pad, pad, pad);
            tile.setBackground(Ui.ripple(Ui.withAlpha(t.primary, 0.28f),
                    Ui.rect(Ui.mix(t.surface, t.primary, 0.10f), radius, Ui.mix(t.stroke, t.primary, 0.35f),
                            Math.max(1, Ui.dp(activity, 1))), radius));
            tile.setClipToOutline(true);
            tile.setOutlineProvider(Ui.roundOutline(radius));
            Ui.elevate(tile, Ui.dpf(activity, 5), t.primary);
            ((ImageView) tile).setScaleType(ImageView.ScaleType.FIT_CENTER);
        }
    }
}
