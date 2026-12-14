// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.ui;

/**
 * علامة للشاشات التي تتبع الثيم عبر attrs/الألوان المباشرة (وليس عبر Restyler).
 * عند تغيّر الثيم تُعاد إنشاؤها تلقائيًا ما لم تعالج التغيير بنفسها.
 */
public interface Themed {
    /** @return true إذا حدّثت الشاشة نفسها ولا تريد recreate(). */
    default boolean handleThemeChange() {
        return false;
    }
}
