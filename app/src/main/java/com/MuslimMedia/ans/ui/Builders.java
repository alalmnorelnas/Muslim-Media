// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * أدوات بناء واجهات برمجيًا. التطبيق لا يفعّل supportsRtl، لذا الاتجاه من اليمين لليسار
 * يُبنى يدويًا: في {@link #row} العنصر الأول يظهر في أقصى اليمين.
 */
final class Builders {
    private Builders() {
    }

    static TextView text(Context context, CharSequence value, float sp, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        view.setTextDirection(View.TEXT_DIRECTION_RTL);
        view.setLineSpacing(Ui.dpf(context, 3), 1f);
        if (bold) {
            view.setTypeface(null, Typeface.BOLD);
        }
        return view;
    }

    static LinearLayout column(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    /** صف أفقي بالترتيب العربي: أول عنصر في أقصى اليمين. */
    static LinearLayout row(Context context, View... visualOrderFromRight) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        for (int index = visualOrderFromRight.length - 1; index >= 0; index--) {
            layout.addView(visualOrderFromRight[index]);
        }
        return layout;
    }

    static LinearLayout.LayoutParams lp(int width, int height) {
        return new LinearLayout.LayoutParams(width, height);
    }

    static LinearLayout.LayoutParams weight(float weight) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight);
    }

    static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams params, Context context,
            int left, int top, int right, int bottom) {
        params.setMargins(Ui.dp(context, left), Ui.dp(context, top), Ui.dp(context, right),
                Ui.dp(context, bottom));
        return params;
    }

    static ImageView icon(Context context, int drawableRes, int tint, int sizeDp) {
        ImageView view = new ImageView(context);
        view.setImageResource(drawableRes);
        view.setColorFilter(tint);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int size = Ui.dp(context, sizeDp);
        view.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        view.setTag(com.MuslimMedia.ans.R.id.ui_skip, Boolean.TRUE);
        return view;
    }

    /** دائرة بخلفية ملوّنة وأيقونة في المنتصف. */
    static FrameLayout badge(Context context, int fill, int drawableRes, int tint, int sizeDp, int iconDp) {
        FrameLayout frame = new FrameLayout(context);
        frame.setBackground(Ui.oval(fill));
        int size = Ui.dp(context, sizeDp);
        frame.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        ImageView icon = icon(context, drawableRes, tint, iconDp);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(Ui.dp(context, iconDp),
                Ui.dp(context, iconDp));
        params.gravity = Gravity.CENTER;
        frame.addView(icon, params);
        return frame;
    }
}
