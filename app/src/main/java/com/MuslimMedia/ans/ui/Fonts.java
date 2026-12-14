// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.ui;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Typeface;
import android.os.Build;

import java.util.HashMap;
import java.util.Map;

/** خطوط التطبيق (كلها مجّانية بترخيص OFL ومضمّنة، فتعمل دون إنترنت). */
public final class Fonts {
    public static final class Option {
        public final String id;
        public final String name;
        public final String description;
        private final String regularAsset;
        private final String boldAsset;
        /** خط متغيّر (Variable): ملف واحد لكل الأوزان (الوزن يعمل على أندرويد 8+). */
        private final boolean variable;

        Option(String id, String name, String description, String regularAsset, String boldAsset,
                boolean variable) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.regularAsset = regularAsset;
            this.boldAsset = boldAsset;
            this.variable = variable;
        }
    }

    public static final String DEFAULT_ID = "tajawal";

    public static final Option[] ALL = {
        new Option("tajawal", "تجوّل", "عصري هندسي (الافتراضي)",
                "fonts/ui_tajawal_regular.ttf", "fonts/ui_tajawal_bold.ttf", false),
        new Option("cairo", "القاهرة", "عصري واضح ومتوازن",
                "fonts/ui_cairo_var.ttf", "fonts/ui_cairo_var.ttf", true),
        new Option("almarai", "المراعي", "نظيف ومريح للقراءة الطويلة",
                "fonts/ui_almarai_regular.ttf", "fonts/ui_almarai_bold.ttf", false),
        new Option("plex", "آي بي إم بلكس", "تقني حاد ورصين",
                "fonts/ui_plex_regular.ttf", "fonts/ui_plex_bold.ttf", false),
        new Option("elmessiri", "المسيري", "أنيق بطابع فني",
                "fonts/ui_elmessiri_var.ttf", "fonts/ui_elmessiri_var.ttf", true),
        new Option("amiri", "أميري", "نسخ تقليدي كلاسيكي",
                "fonts/amiri.ttf", "fonts/ui_amiri_bold.ttf", false),
        new Option("system", "خط النظام", "خط جهازك الافتراضي", null, null, false),
    };

    private static final Map<String, Typeface> CACHE = new HashMap<>();

    private Fonts() {
    }

    /** هل هذا الخط من خطوطنا (أو خط النظام)؟ يُستخدم لتمييز ما غيّره الكود القديم. */
    static synchronized boolean isManaged(Typeface typeface) {
        return typeface == null || typeface == Typeface.DEFAULT || typeface == Typeface.DEFAULT_BOLD
                || CACHE.containsValue(typeface);
    }

    public static Option byId(String id) {
        for (Option option : ALL) {
            if (option.id.equals(id)) {
                return option;
            }
        }
        return ALL[0];
    }

    public static Typeface regular(Context context, Option option) {
        return load(context, option, false);
    }

    public static Typeface bold(Context context, Option option) {
        return load(context, option, true);
    }

    private static synchronized Typeface load(Context context, Option option, boolean bold) {
        if (option.regularAsset == null) {
            return bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
        }
        String asset = bold ? option.boldAsset : option.regularAsset;
        String key = option.id + (bold ? ":b" : ":r");
        Typeface cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        Typeface typeface;
        try {
            AssetManager assets = context.getApplicationContext().getAssets();
            if (option.variable && Build.VERSION.SDK_INT >= 26) {
                typeface = new Typeface.Builder(assets, asset)
                        .setFontVariationSettings(bold ? "'wght' 700" : "'wght' 400")
                        .build();
                if (typeface == null) {
                    typeface = Typeface.createFromAsset(assets, asset);
                }
            } else {
                typeface = Typeface.createFromAsset(assets, asset);
            }
        } catch (RuntimeException missing) {
            typeface = bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
        }
        CACHE.put(key, typeface);
        return typeface;
    }
}
