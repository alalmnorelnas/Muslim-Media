// SPDX-License-Identifier: GPL-3.0-or-later
// ملف مولَّد تلقائيًا من palettes.py — لا تعدّله يدويًا.
package com.MuslimMedia.ans.ui;

/** كل ثيمات التطبيق. */
public final class Themes {
    public static final String DEFAULT_DARK = "emerald";
    public static final String DEFAULT_LIGHT = "paper";

    public static final AppTheme[] ALL = {
        new AppTheme("emerald", "زمرد الليل", "هدوء أخضر عميق مع لمسة ذهب", true,
                0xFF06100D, 0xFF0B1F1A, 0xFF123A31, 0xFF112823,
                0xFF1A3A32, 0xFF2C5247, 0xFF1FD18B, 0xFF04130D,
                0xFFF5C451, 0xFFF2F8F5, 0xFF9DB9AE, 0xFFFF7B7B,
                0xFF040A08, 0xFF373531, 0xFF74E2B7, 0xFF7E968D,
                0x331FD18B),
        new AppTheme("gold", "ذهب ملكي", "فخامة داكنة بلمعة ذهبية", true,
                0xFF0B0A07, 0xFF17140C, 0xFF2A2412, 0xFF1D1A10,
                0xFF2B2616, 0xFF4F4322, 0xFFF5C451, 0xFF1A1405,
                0xFFFF8A3D, 0xFFFBF6E8, 0xFFBFB38F, 0xFFFF7B7B,
                0xFF070605, 0xFF412A21, 0xFFF9DA93, 0xFF9A9073,
                0x33F5C451),
        new AppTheme("ocean", "بحر عميق", "أزرق ليلي منعش مع فيروزي", true,
                0xFF050B18, 0xFF0A1630, 0xFF12295A, 0xFF0E1C3A,
                0xFF17294F, 0xFF2B467F, 0xFF4DB6FF, 0xFF04101F,
                0xFF5EF0D3, 0xFFEAF3FF, 0xFF96ADCF, 0xFFFF8A98,
                0xFF030710, 0xFF352E49, 0xFF91D2FF, 0xFF798CA9,
                0x334DB6FF),
        new AppTheme("amethyst", "بنفسج الفجر", "بنفسجي حالم مع وردي", true,
                0xFF0D0716, 0xFF1A0F2E, 0xFF321B5C, 0xFF21143A,
                0xFF302052, 0xFF51378C, 0xFFB388FF, 0xFF12082A,
                0xFFFF7AC6, 0xFFF5EEFF, 0xFFB8A7DA, 0xFFFF7B96,
                0xFF08050E, 0xFF452449, 0xFFD0B5FF, 0xFF9587B1,
                0x33B388FF),
        new AppTheme("sunset", "غروب دافئ", "برتقالي وأحمر دافئ للعين", true,
                0xFF140806, 0xFF2A120C, 0xFF4D1F12, 0xFF34170F,
                0xFF482315, 0xFF733826, 0xFFFF8A4C, 0xFF1E0C05,
                0xFFFFC857, 0xFFFFF1E8, 0xFFD8A994, 0xFFFF7070,
                0xFF0D0504, 0xFF54251F, 0xFFFFB690, 0xFFAF8877,
                0x33FF8A4C),
        new AppTheme("amoled", "أسود فاحم", "أسود خالص يوفّر البطارية", true,
                0xFF000000, 0xFF050505, 0xFF0E0E0E, 0xFF0F0F0F,
                0xFF1A1A1A, 0xFF303030, 0xFF00E676, 0xFF00170A,
                0xFF18FFFF, 0xFFFFFFFF, 0xFF9A9A9A, 0xFFFF6B6B,
                0xFF000000, 0xFF351E1E, 0xFF61F0AA, 0xFF7B7B7B,
                0x3300E676),
        new AppTheme("paper", "ورقة النهار", "دفء الورق مع أخضر هادئ", false,
                0xFFFBF7EF, 0xFFF4EEE0, 0xFFEADFC8, 0xFFFFFFFF,
                0xFFF1E9D6, 0xFFD5C7A8, 0xFF0B7A5A, 0xFFFFFFFF,
                0xFFB07400, 0xFF1C2B26, 0xFF5C6E66, 0xFFC62828,
                0xFFE5DDCB, 0xFFF6DDDD, 0xFF0A6B4F, 0xFF495A53,
                0x330B7A5A),
        new AppTheme("mint", "نعناع منعش", "فاتح نظيف بلمسة برتقالية", false,
                0xFFF2FBF8, 0xFFE3F6F0, 0xFFCDEFE5, 0xFFFFFFFF,
                0xFFE6F5F0, 0xFFB5DCD0, 0xFF007F68, 0xFFFFFFFF,
                0xFFD9480F, 0xFF0F2A25, 0xFF4D6F67, 0xFFC62828,
                0xFFDAE9E4, 0xFFF6DDDD, 0xFF00705C, 0xFF3A5A53,
                0x33007F68),
        new AppTheme("rose", "وردي حالم", "وردي ناعم مع بنفسجي", false,
                0xFFFFF5F8, 0xFFFFE8F0, 0xFFFAD2E2, 0xFFFFFFFF,
                0xFFFDE7EF, 0xFFEDB5CC, 0xFFC2185B, 0xFFFFFFFF,
                0xFF6A3FD6, 0xFF2B1220, 0xFF765065, 0xFFC62828,
                0xFFF0DBE3, 0xFFF6DDDD, 0xFFAB1550, 0xFF603D50,
                0x33C2185B),
        new AppTheme("sky", "سماء صافية", "أزرق نهاري مشرق", false,
                0xFFF3F8FF, 0xFFE4EFFF, 0xFFCFE2FF, 0xFFFFFFFF,
                0xFFE8F1FF, 0xFFB5CDF0, 0xFF1259B8, 0xFFFFFFFF,
                0xFF00796B, 0xFF0E1E3A, 0xFF4D6490, 0xFFC62828,
                0xFFDCE5F2, 0xFFF6DDDD, 0xFF104EA2, 0xFF3A4F76,
                0x331259B8)
    };

    private Themes() {
    }

    public static AppTheme byId(String id) {
        for (AppTheme theme : ALL) {
            if (theme.id.equals(id)) {
                return theme;
            }
        }
        return ALL[0];
    }
}
