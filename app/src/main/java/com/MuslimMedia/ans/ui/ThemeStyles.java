// SPDX-License-Identifier: GPL-3.0-or-later
// ملف مولَّد تلقائيًا من palettes.py — لا تعدّله يدويًا.
package com.MuslimMedia.ans.ui;

import com.MuslimMedia.ans.R;

/** يربط معرّف الثيم بملف style وحركات النوافذ. */
final class ThemeStyles {
    private ThemeStyles() {
    }

    static int resFor(String id) {
        switch (id) {
            case "emerald":
                return R.style.Theme_Sawn_Emerald;
            case "gold":
                return R.style.Theme_Sawn_Gold;
            case "ocean":
                return R.style.Theme_Sawn_Ocean;
            case "amethyst":
                return R.style.Theme_Sawn_Amethyst;
            case "sunset":
                return R.style.Theme_Sawn_Sunset;
            case "amoled":
                return R.style.Theme_Sawn_Amoled;
            case "paper":
                return R.style.Theme_Sawn_Paper;
            case "mint":
                return R.style.Theme_Sawn_Mint;
            case "rose":
                return R.style.Theme_Sawn_Rose;
            case "sky":
                return R.style.Theme_Sawn_Sky;
            default:
                return R.style.Theme_Sawn_Emerald;
        }
    }

    /** level: 0 بدون، 1 خفيفة، 2 كاملة. */
    static int windowAnim(int level) {
        if (level >= 2) {
            return R.style.UiWindowAnim_Full;
        }
        return level == 1 ? R.style.UiWindowAnim_Light : R.style.UiWindowAnim_None;
    }
}
