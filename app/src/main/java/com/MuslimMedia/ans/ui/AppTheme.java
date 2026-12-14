// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.ui;

/** لوحة ألوان كاملة لثيم واحد. القيم كلها ARGB. */
public final class AppTheme {
    public final String id;
    public final String name;
    public final String description;
    public final boolean dark;

    public final int bg0;
    public final int bg1;
    public final int bg2;
    public final int surface;
    public final int surface2;
    public final int stroke;
    public final int primary;
    public final int onPrimary;
    public final int accent;
    public final int text;
    public final int muted;
    public final int danger;
    public final int codeBg;
    public final int errorSurface;
    public final int key;
    public final int logMuted;
    public final int indicator;

    public AppTheme(String id, String name, String description, boolean dark,
            int bg0, int bg1, int bg2, int surface,
            int surface2, int stroke, int primary, int onPrimary,
            int accent, int text, int muted, int danger,
            int codeBg, int errorSurface, int key, int logMuted,
            int indicator) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.dark = dark;
        this.bg0 = bg0;
        this.bg1 = bg1;
        this.bg2 = bg2;
        this.surface = surface;
        this.surface2 = surface2;
        this.stroke = stroke;
        this.primary = primary;
        this.onPrimary = onPrimary;
        this.accent = accent;
        this.text = text;
        this.muted = muted;
        this.danger = danger;
        this.codeBg = codeBg;
        this.errorSurface = errorSurface;
        this.key = key;
        this.logMuted = logMuted;
        this.indicator = indicator;
    }
}
