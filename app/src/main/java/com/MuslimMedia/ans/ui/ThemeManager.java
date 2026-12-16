// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.ui;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.MuslimMedia.ans.R;
import com.MuslimMedia.ans.crash.CrashReporter;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * المدير المركزي لمظهر التطبيق: الثيم، الخط، مستوى الحركة، والتبديل التلقائي ليلي/نهاري.
 * يُركَّب مرة واحدة من Application، ثم يطبّق نفسه تلقائيًا على كل شاشة (قديمة أو جديدة).
 */
public final class ThemeManager {
    public interface Listener {
        void onThemeChanged();
    }

    private static final String PREFS = "ui_theme";
    private static ThemeManager instance;

    private final Context app;
    private final SharedPreferences prefs;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Map<Activity, Integer> seenVersion = new WeakHashMap<>();
    private final Map<Activity, ViewTreeObserver.OnPreDrawListener> watchers = new WeakHashMap<>();
    private AppTheme theme;
    private Fonts.Option font;
    private int motion;
    private boolean autoMode;
    private String lastDark;
    private String lastLight;
    private int version = 1;

    private ThemeManager(Context context) {
        app = context.getApplicationContext();
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        theme = Themes.byId(prefs.getString("theme", Themes.DEFAULT_DARK));
        font = Fonts.byId(prefs.getString("font", Fonts.DEFAULT_ID));
        motion = Math.max(Motion.OFF, Math.min(Motion.FULL, prefs.getInt("motion", Motion.FULL)));
        autoMode = prefs.getBoolean("auto", false);
        lastDark = prefs.getString("last_dark", Themes.DEFAULT_DARK);
        lastLight = prefs.getString("last_light", Themes.DEFAULT_LIGHT);
    }

    public static synchronized ThemeManager get(Context context) {
        if (instance == null) {
            instance = new ThemeManager(context);
        }
        return instance;
    }

    /** يُستدعى من Application.onCreate في كل العمليات. */
    public static void install(Application application) {
        ThemeManager manager = get(application);
        application.registerActivityLifecycleCallbacks(manager.new Lifecycle());
    }

    // ------------------------------------------------------------------ الحالة
    public AppTheme theme() {
        return theme;
    }

    public Fonts.Option font() {
        return font;
    }

    public int motion() {
        return motion;
    }

    public boolean autoMode() {
        return autoMode;
    }

    public int version() {
        return version;
    }

    public int styleRes() {
        return ThemeStyles.resFor(theme.id);
    }

    /** استدعِه قبل super.onCreate في الشاشات التي تتبع الثيم عبر attrs. */
    public static void applyTheme(Activity activity) {
        activity.setTheme(get(activity).styleRes());
    }

    public void addListener(Listener listener) {
        listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public void setTheme(String id) {
        AppTheme next = Themes.byId(id);
        if (next == theme) {
            return;
        }
        theme = next;
        if (next.dark) {
            lastDark = next.id;
        } else {
            lastLight = next.id;
        }
        prefs.edit().putString("theme", next.id).putString("last_dark", lastDark)
                .putString("last_light", lastLight).apply();
        changed();
    }

    public void setFont(String id) {
        Fonts.Option next = Fonts.byId(id);
        if (next == font) {
            return;
        }
        font = next;
        prefs.edit().putString("font", next.id).apply();
        changed();
    }

    public void setMotion(int level) {
        int next = Math.max(Motion.OFF, Math.min(Motion.FULL, level));
        if (next == motion) {
            return;
        }
        motion = next;
        prefs.edit().putInt("motion", next).apply();
        changed();
    }

    public void setAutoMode(boolean enabled) {
        if (enabled == autoMode) {
            return;
        }
        autoMode = enabled;
        prefs.edit().putBoolean("auto", enabled).apply();
        changed();
    }

    /** يبدّل بين آخر ثيم داكن وآخر ثيم فاتح. */
    public void toggleDayNight() {
        setTheme(theme.dark ? lastLight : lastDark);
    }

    private void changed() {
        version++;
        for (Listener listener : listeners) {
            listener.onThemeChanged();
        }
    }

    // ------------------------------------------------------------------ التطبيق على الشاشات
    private void syncAuto(Activity activity) {
        if (!autoMode) {
            return;
        }
        boolean night = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        String desired = night ? lastDark : lastLight;
        if (!theme.id.equals(desired)) {
            theme = Themes.byId(desired);
            prefs.edit().putString("theme", theme.id).apply();
            version++;
        }
    }

    /** ألوان الشريطين العلوي والسفلي وخلفية النافذة. */
    public void applyWindow(Activity activity) {
        Window window = activity.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(theme.bg0));
        window.setStatusBarColor(theme.bg0);
        window.setNavigationBarColor(theme.bg1);
        View decor = window.getDecorView();
        int flags = decor.getSystemUiVisibility();
        if (theme.dark) {
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        } else {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        }
        decor.setSystemUiVisibility(flags);
    }

    /** إعادة تنسيق شاشة بعد أي تغيير (آمنة: لا تُسقط الشاشة أبدًا). */
    public void restyle(Activity activity) {
        try {
            applyWindow(activity);
            boolean themed = activity instanceof Themed;
            Restyler.apply(activity, themed);
            if (!themed) {
                Chrome.refresh(activity);
            }
        } catch (Throwable error) {
            CrashReporter.reportHandled(activity, "ui.restyle", error);
        }
    }

    /** يؤجّل إعادة التنسيق للإطار التالي (بعد أن ينهي الكود القديم تلوينه). */
    public static void restyleSoon(final Activity activity) {
        final View decor = activity.getWindow().getDecorView();
        if (decor.getTag(R.id.ui_restyle_pending) != null) {
            return;
        }
        decor.setTag(R.id.ui_restyle_pending, Boolean.TRUE);
        decor.post(() -> {
            decor.setTag(R.id.ui_restyle_pending, null);
            if (!activity.isFinishing() && !activity.isDestroyed()) {
                get(activity).restyle(activity);
            }
        });
    }

    /** ينفّذ تغييرًا بصريًا مع تلاشٍ ناعم من لقطة الشاشة القديمة إلى الجديدة. */
    public static void crossfade(final Activity activity, Runnable change) {
        final View decor = activity.getWindow().getDecorView();
        if (Motion.level(activity) == Motion.OFF || !(decor instanceof ViewGroup)
                || decor.getWidth() == 0 || decor.getHeight() == 0) {
            change.run();
            return;
        }
        Bitmap snapshot;
        try {
            snapshot = Bitmap.createBitmap(decor.getWidth(), decor.getHeight(), Bitmap.Config.ARGB_8888);
            decor.draw(new Canvas(snapshot));
        } catch (RuntimeException | OutOfMemoryError failure) {
            change.run();
            return;
        }
        final ViewGroup host = (ViewGroup) decor;
        final ImageView overlay = new ImageView(activity);
        overlay.setImageBitmap(snapshot);
        overlay.setClickable(true);
        host.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        change.run();
        overlay.animate().alpha(0f).setDuration(420L).withEndAction(() -> host.removeView(overlay)).start();
    }

    private void restyleAnimated(final Activity activity) {
        crossfade(activity, () -> restyle(activity));
    }

    private void onThemeChangedFor(Activity activity) {
        if (activity instanceof Themed) {
            if (!((Themed) activity).handleThemeChange()) {
                activity.recreate();
            }
        } else {
            restyleAnimated(activity);
        }
    }

    // ------------------------------------------------------------------ الحوارات والتوست
    public void styleDialog(Dialog dialog) {
        try {
            Restyler.applyToDialog(dialog);
        } catch (RuntimeException ignored) {
            // تجميلي
        }
    }

    public void styleToast(View toastView) {
        try {
            toastView.setBackground(Ui.rect(Ui.mix(theme.surface2, theme.bg0, 0.1f), Ui.dpf(app, 24),
                    theme.stroke, Math.max(1, Ui.dp(app, 1))));
            applyToolTexts(toastView);
        } catch (RuntimeException ignored) {
            // تجميلي
        }
    }

    private void applyToolTexts(View view) {
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            text.setTextColor(theme.text);
            text.setTypeface(Fonts.regular(app, font));
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                applyToolTexts(group.getChildAt(index));
            }
        }
    }

    /** يطبّق الخط الحالي فقط على أي شجرة Views. */
    public void applyFonts(View root) {
        if (root != null) {
            Restyler.applyFonts(root, app);
        }
    }

    /** يلوّن شجرة Views فورًا بالثيم الحالي (للعناصر التي يبنيها الكود القديم متأخرًا). */
    public static void styleView(View view) {
        Restyler.styleSubtree(view);
    }

    public static void openPicker(Context context) {
        Intent intent = new Intent(context, ThemePickerActivity.class);
        if (!(context instanceof Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        context.startActivity(intent);
    }

    /**
     * مراقب رسم خفيف للشاشات القديمة: قبل كل إطار (بحدّ أدنى 70ms بين مرّتين) يتأكد أن ما غيّره
     * الكود القديم من ألوان ما زال متوافقًا مع الثيم، فيُصحَّح قبل أن يراه المستخدم.
     */
    private void installWatcher(final Activity activity) {
        if (watchers.containsKey(activity)) {
            return;
        }
        ViewTreeObserver.OnPreDrawListener listener = new ViewTreeObserver.OnPreDrawListener() {
            private long last;

            @Override
            public boolean onPreDraw() {
                long now = SystemClock.uptimeMillis();
                if (now - last >= 70L) {
                    last = now;
                    try {
                        Restyler.apply(activity, false);
                    } catch (RuntimeException ignored) {
                        // تجميلي
                    }
                }
                return true;
            }
        };
        activity.getWindow().getDecorView().getViewTreeObserver().addOnPreDrawListener(listener);
        watchers.put(activity, listener);
    }

    private void removeWatcher(Activity activity) {
        ViewTreeObserver.OnPreDrawListener listener = watchers.remove(activity);
        if (listener != null) {
            ViewTreeObserver observer = activity.getWindow().getDecorView().getViewTreeObserver();
            if (observer.isAlive()) {
                observer.removeOnPreDrawListener(listener);
            }
        }
    }

    // ------------------------------------------------------------------ دورة حياة الشاشات
    private final class Lifecycle implements Application.ActivityLifecycleCallbacks {
        @Override
        public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
            try {
                activity.getWindow().setWindowAnimations(ThemeStyles.windowAnim(Motion.level(activity)));
            } catch (RuntimeException ignored) {
                // تجميلي
            }
        }

        @Override
        public void onActivityStarted(Activity activity) {
            syncAuto(activity);
            seenVersion.put(activity, version);
            restyle(activity);
            if (!(activity instanceof Themed)) {
                installWatcher(activity);
            }
        }

        @Override
        public void onActivityResumed(Activity activity) {
            syncAuto(activity);
            Integer seen = seenVersion.get(activity);
            if (seen != null && seen != version) {
                seenVersion.put(activity, version);
                onThemeChangedFor(activity);
            }
        }

        @Override
        public void onActivityPaused(Activity activity) {
        }

        @Override
        public void onActivityStopped(Activity activity) {
            removeWatcher(activity);
        }

        @Override
        public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
        }

        @Override
        public void onActivityDestroyed(Activity activity) {
            removeWatcher(activity);
            seenVersion.remove(activity);
        }
    }
}
