package com.MuslimMedia.ans.ui;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.MuslimMedia.ans.R;
import com.MuslimMedia.ans.session.SessionManager;
import com.MuslimMedia.ans.mahjoob.MahjoobSettings;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import java.util.Locale;

public final class ModernSettingsActivity extends Activity implements Themed, ThemeManager.Listener {
    private SharedPreferences prefs;
    private AuroraDrawable aurora;
    private int builtVersion = -1;
    private boolean started;
    private boolean sessionAdjustmentMade;
    private boolean sessionBackConfirmationAsked;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("sv", MODE_PRIVATE);
        ThemeManager.get(this).addListener(this);
        build();
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        if (aurora != null) aurora.start();
    }

    @Override
    protected void onStop() {
        started = false;
        if (aurora != null) aurora.stop();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        ThemeManager.get(this).removeListener(this);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        String reason = getIntent().getStringExtra("session_expired");
        if (reason != null && !reason.trim().isEmpty()
                && !sessionAdjustmentMade) {
            if (!sessionBackConfirmationAsked) {
                sessionBackConfirmationAsked = true;
                com.MuslimMedia.ans.AmiriFont.makeText(this,
                        "اضغط رجوع مرة أخرى للعودة، أو أضف وقتًا أو جلسات لتمكين الخروج بعد تعديل الإعداد.",
                        Toast.LENGTH_LONG).show();
                return;
            }
        }
        super.onBackPressed();
    }

    @Override
    public boolean handleThemeChange() {
        if (builtVersion != ThemeManager.get(this).version()) build();
        return true;
    }

    @Override
    public void onThemeChanged() {
        if (!isFinishing() && !isDestroyed()) ThemeManager.crossfade(this, this::build);
    }

    private void build() {
        ThemeManager manager = ThemeManager.get(this);
        AppTheme t = manager.theme();
        builtVersion = manager.version();
        if (aurora != null) aurora.stop();
        aurora = new AuroraDrawable(t, Motion.level(this) == Motion.FULL);
        FrameLayout root = new FrameLayout(this);
        root.setBackground(aurora);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        LinearLayout page = Builders.column(this);
        int pad = Ui.dp(this, 16);
        page.setPadding(pad, Ui.dp(this, 10), pad, Ui.dp(this, 28));
        scroll.addView(page, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        page.addView(header(t));
        String sessionExpired = getIntent().getStringExtra("session_expired");
        if (sessionExpired != null && !sessionExpired.trim().isEmpty()) {
            page.addView(sessionEndCard(t, sessionExpired));
        }
        page.addView(guideCard(t));
        page.addView(section(t, "المظهر", "الثيم والخط والوضع الليلي والنهاري"));
        page.addView(appearanceCard(t));

        page.addView(section(t, "الواجهة", "تحكم مختصر في زر الوصول السريع"));
        page.addView(fabCard(t));

        page.addView(section(t, "مواقع التواصل", "اختر ما يظهر في الشاشة الرئيسية"));
        page.addView(socialCard(t));

        page.addView(section(t, "الخصوصية والعرض", "إدارة الصور والتشويش"));
        page.addView(privacyCard(t));

        page.addView(section(t, "تشغيل الوسائط",
                "الصورة فوق التطبيقات والتشغيل بالخلفية"));
        page.addView(playbackCard(t));

        page.addView(section(t, "الجلسات والوقت", "إعدادات الاستخدام اليومي"));
        page.addView(sessionCard(t));

        page.addView(section(t, "التصفح والبيانات", "تنظيف السجل وبدء الصفحة الرئيسية"));
        page.addView(dataCard(t));

        setContentView(root);
        manager.applyFonts(root);
        if (started) aurora.start();
        for (int i = 0; i < page.getChildCount(); i++) Motion.enter(page.getChildAt(i), i);
    }

    private LinearLayout.LayoutParams full(int top, int bottom) {
        return Builders.margins(Builders.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), this, 0, top, 0, bottom);
    }

    private View header(AppTheme t) {
        FrameLayout back = Builders.badge(this, t.surface2, R.drawable.ic_sawn_back,
                t.text, 44, 22);
        back.setOnClickListener(v -> finish());
        Motion.pressable(back);

        LinearLayout titles = Builders.column(this);
        titles.addView(Builders.text(this, "الإعدادات", 24, t.text, true));
        titles.addView(Builders.text(this, "خصص التطبيق بسهولة وبدون تشويش", 13, t.accent, false));
        titles.setLayoutParams(Builders.weight(1f));

        LinearLayout row = Builders.row(this, back, titles);
        row.setLayoutParams(full(4, 12));
        return row;
    }

    private View section(AppTheme t, String title, String subtitle) {
        LinearLayout box = Builders.column(this);
        box.addView(Builders.text(this, title, 17, t.text, true));
        box.addView(Builders.text(this, subtitle, 12, t.muted, false));
        box.setLayoutParams(full(12, 8));
        return box;
    }

    private View sessionEndCard(AppTheme t, String title) {
        LinearLayout card = card(t);
        card.setBackground(Ui.rect(Ui.mix(t.surface, t.primary, 0.08f),
                Ui.dpf(this, 22), t.primary, Math.max(2, Ui.dp(this, 1))));
        TextView heading = Builders.text(this, title, 18, t.text, true);
        heading.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        card.addView(heading);
        TextView body = Builders.text(this,
                "يمكنك مراجعة وقت الجلسة وعدد الجلسات وإعادة تعيينها من هذا القسم، "
                        + "أو العودة بعد اكتمال الوقت المتاح.",
                13, t.muted, false);
        card.addView(body);
        return card;
    }

    private View guideCard(AppTheme t) {
        LinearLayout card = card(t);
        card.addView(actionRow(t, R.drawable.ic_sawn_settings,
                "دليل المستخدم الكامل",
                "تعرف على التطبيق وخصائصه وخطوات الاستفادة الآمنة",
                () -> startActivity(new Intent(this, UserGuideActivity.class))));
        return card;
    }

    private LinearLayout card(AppTheme t) {
        LinearLayout card = Builders.column(this);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12),
                Ui.dp(this, 14), Ui.dp(this, 12));
        card.setBackground(Ui.rect(t.surface, Ui.dpf(this, 22), t.stroke,
                Math.max(1, Ui.dp(this, 1))));
        Ui.elevate(card, Ui.dpf(this, 4), t.primary);
        card.setLayoutParams(full(0, 4));
        return card;
    }

    private View appearanceCard(AppTheme t) {
        LinearLayout card = card(t);
        card.addView(actionRow(t, R.drawable.ic_sawn_settings,
                "المظهر والثيم والخط والحركة",
                "افتح معرض الألوان والخطوط", () ->
                        startActivity(new Intent(this, ThemePickerActivity.class))));

        Switch auto = addSwitch(t, card, "تطابق الوضع مع نظام الهاتف",
                ThemeManager.get(this).autoMode());
        auto.setOnCheckedChangeListener((button, checked) ->
                ThemeManager.get(this).setAutoMode(checked));

        TextView mode = Builders.text(this,
                ThemeManager.get(this).theme().dark ? "الوضع الحالي: ليلي" : "الوضع الحالي: نهاري",
                13, t.muted, false);
        mode.setLayoutParams(full(8, 0));
        card.addView(mode);
        return card;
    }

    private View fabCard(AppTheme t) {
        LinearLayout card = card(t);
        Switch master = addSwitch(t, card, "عرض زر التحكم العائم",
                prefs.getBoolean("fab_master_enabled", true));
        master.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean("fab_master_enabled", checked).apply());

        String[] labels = {"التسبيح", "التحديث", "المشاركة", "كتم الصوت",
                "الوضع الليلي والنهاري", "حظر الروابط", "المتصفح",
                "رجوع", "الصفحة الرئيسية", "الصور", "التشويش"};
        String[] keys = {"fab_tasbeeh", "fab_refresh", "fab_share", "fab_mute",
                "fab_daynight", "fab_filter", "fab_browser", "fab_back",
                "fab_home", "fab_images", "fab_blur"};
        for (int i = 0; i < keys.length; i++) {
            final int index = i;
            Switch toggle = addSwitch(t, card, labels[i], prefs.getBoolean(keys[i], true));
            toggle.setEnabled(master.isChecked());
            toggle.setOnCheckedChangeListener((button, checked) ->
                    prefs.edit().putBoolean(keys[index], checked).apply());
        }
        master.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean("fab_master_enabled", checked).apply();
            for (int i = 1; i < card.getChildCount(); i++) {
                View child = card.getChildAt(i);
                if (child instanceof Switch) child.setEnabled(checked);
            }
        });
        return card;
    }

    private View socialCard(AppTheme t) {
        LinearLayout card = card(t);
        Switch lock = addSwitch(t, card, "قفل إظهار وإخفاء المواقع",
                prefs.getBoolean("social_visibility_locked", false));
        String[] labels = {"YouTube", "Facebook", "Instagram", "X", "WhatsApp", "Telegram"};
        String[] keys = {"social_youtube", "social_facebook", "social_instagram",
                "social_x", "social_whatsapp", "social_telegram"};
        Switch[] toggles = new Switch[keys.length];
        for (int i = 0; i < keys.length; i++) {
            final int index = i;
            toggles[i] = addSwitch(t, card, labels[i],
                    prefs.getBoolean(keys[i], true));
            toggles[i].setEnabled(!lock.isChecked());
            toggles[i].setOnCheckedChangeListener((button, checked) ->
                    prefs.edit().putBoolean(keys[index], checked).apply());
        }
        lock.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean("social_visibility_locked", checked).apply();
            for (Switch toggle : toggles) toggle.setEnabled(!checked);
        });
        return card;
    }

    private View privacyCard(AppTheme t) {
        LinearLayout card = card(t);
        String imageValue = prefs.getString("switch", "true");
        Switch images = addSwitch(t, card, "السماح بعرض الصور",
                "true".equalsIgnoreCase(imageValue));
        images.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putString("switch", checked ? "true" : "false").apply());

        Switch blur = addSwitch(t, card, "تشويش الصور والفيديوهات",
                prefs.getBoolean("blur_enabled", true));
        blur.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean("blur_enabled", checked).apply());
        Switch videoBlur = addSwitch(t, card, "تشويش الفيديوهات أيضًا",
                prefs.getBoolean("blur_video_enabled", true));
        videoBlur.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean("blur_video_enabled", checked).apply());

        TextView label = Builders.text(this, "درجة التشويش", 13, t.text, true);
        label.setLayoutParams(full(10, 4));
        card.addView(label);
        SeekBar amount = new SeekBar(this);
        amount.setMax(40);
        amount.setProgress(prefs.getInt("blur_amount", 10));
        amount.setThumbTintList(android.content.res.ColorStateList.valueOf(t.primary));
        amount.setProgressTintList(android.content.res.ColorStateList.valueOf(t.primary));
        amount.setLayoutParams(full(0, 4));
        amount.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) prefs.edit().putInt("blur_amount", Math.max(2, progress)).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        card.addView(amount);
        card.addView(smartFilterCard(t));
        return card;
    }

    private View smartFilterCard(AppTheme t) {
        LinearLayout card = Builders.column(this);
        card.setPadding(Ui.dp(this, 10), Ui.dp(this, 10),
                Ui.dp(this, 10), Ui.dp(this, 10));
        card.setBackground(Ui.rect(t.surface2, Ui.dpf(this, 18), t.stroke,
                Math.max(1, Ui.dp(this, 1))));
        card.setLayoutParams(full(10, 4));

        card.addView(Builders.text(this, "التصفية الذكية للصور والفيديو",
                15, t.text, true));
        card.addView(Builders.text(this,
                "اختر الفئة المراد حجبها داخل YouTube والمتصفح.",
                12, t.muted, false));

        RadioGroup group = new RadioGroup(this);
        group.setOrientation(RadioGroup.VERTICAL);
        MahjoobSettings.Mode current = MahjoobSettings.readMode(prefs);
        String[] labels = {"إيقاف التصفية", "حجب النساء", "حجب الرجال", "حجب الجميع"};
        MahjoobSettings.Mode[] modes = {
                MahjoobSettings.Mode.OFF,
                MahjoobSettings.Mode.WOMEN,
                MahjoobSettings.Mode.MEN,
                MahjoobSettings.Mode.EVERYONE
        };
        for (int i = 0; i < modes.length; i++) {
            RadioButton radio = new RadioButton(this);
            radio.setId(View.generateViewId());
            radio.setText(labels[i]);
            radio.setTextColor(t.text);
            radio.setButtonTintList(android.content.res.ColorStateList.valueOf(t.primary));
            radio.setTextDirection(View.TEXT_DIRECTION_RTL);
            radio.setPadding(Ui.dp(this, 4), Ui.dp(this, 8),
                    Ui.dp(this, 4), Ui.dp(this, 8));
            radio.setChecked(modes[i] == current);
            radio.setTag(modes[i]);
            group.addView(radio);
        }
        group.setOnCheckedChangeListener((radioGroup, checkedId) -> {
            RadioButton selected = radioGroup.findViewById(checkedId);
            if (selected != null && selected.getTag() instanceof MahjoobSettings.Mode) {
                MahjoobSettings.Mode mode = (MahjoobSettings.Mode) selected.getTag();
                MahjoobSettings.writeMode(prefs, mode);
            }
        });
        card.addView(group);

        Switch strict = addSwitch(t, card, "الوضع الصارم عند تعذر التحقق",
                MahjoobSettings.readStrict(prefs));
        strict.setOnCheckedChangeListener((button, checked) ->
                MahjoobSettings.writeStrict(prefs, checked));
        TextView notice = Builders.text(this,
                "التصفية تقديرية وليست ضمانًا 100٪. عند تعذر التحقق يبقى المحتوى محجوبًا.",
                12, t.muted, false);
        notice.setLayoutParams(full(8, 0));
        card.addView(notice);
        return card;
    }

    private View playbackCard(AppTheme t) {
        LinearLayout card = card(t);
        Switch pip = addSwitch(t, card, "صورة داخل صورة",
                prefs.getBoolean("pip_enabled", true));
        pip.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean("pip_enabled", checked).apply());

        Switch podcast = addSwitch(t, card, "تشغيل بودكاست في شريط الإشعارات",
                prefs.getBoolean("podcast_enabled", false));
        podcast.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean("podcast_enabled", checked).apply());

        TextView note = Builders.text(this,
                "عند تفعيل الصورتين معًا، تُعطّل حزمة الإشعار مؤقتًا عند استخدام الصورة فوق التطبيق لتجنب تكرار التحكم.",
                12, t.muted, false);
        note.setLayoutParams(full(8, 2));
        card.addView(note);
        return card;
    }

    private View sessionCard(AppTheme t) {
        LinearLayout card = card(t);
        SessionManager session = new SessionManager(prefs);
        TextView status = Builders.text(this,
                session.sessionsEnabled()
                        ? "الإعدادات المطلوبة تطبق فورًا." : "قيد الجلسات متوقف حاليًا.",
                12, t.muted, false);
        Switch enabled = addSwitch(t, card, "تفعيل قيد الجلسات والوقت",
                session.sessionsEnabled());
        enabled.setOnCheckedChangeListener((button, checked) -> {
            session.setSessionsEnabled(checked);
            sessionAdjustmentMade = true;
            status.setText(checked
                    ? "الإعدادات المطلوبة تطبق فورًا."
                    : "قيد الجلسات متوقف حاليًا.");
        });
        status.setLayoutParams(full(8, 4));
        card.addView(status);

        boolean locked = session.sessionValuesLocked();
        EditText[] durationHolder = new EditText[1];
        EditText[] countHolder = new EditText[1];
        durationHolder[0] = sessionField(t, "مدة الجلسة بالدقائق",
                prefs.getString("hali", "5"), "5", card);
        countHolder[0] = sessionField(t, "عدد الجلسات المتاحة يوميًا",
                prefs.getString("glsa", "2"), "2", card);
        durationHolder[0].setEnabled(!locked);
        countHolder[0].setEnabled(!locked);

        card.addView(actionRow(t, R.drawable.ic_autorenew_white,
                "إعادة تعيين عداد الجلسات",
                "يتم البدء مرة أخرى من جلسة واحدة",
                () -> {
                    SessionManager session = new SessionManager(prefs);
                    session.reset24HourWindowNow();
                    session.startNewSession();
                    sessionAdjustmentMade = true;
                    build();
                }));
        return card;
    }

    private View dataCard(AppTheme t) {
        LinearLayout card = card(t);
        card.addView(actionRow(t, R.drawable.ic_sawn_delete,
                "مسح سجل البحث",
                "حذف جميع الروابط والعبارات المحفوظة",
                () -> getSharedPreferences("his", MODE_PRIVATE).edit()
                        .putString("dato", "").commit()));
        card.addView(actionRow(t, R.drawable.ic_sawn_restart,
                "استعادة إعدادات الواجهة",
                "إبقاء الجلسات والبيانات الحالية",
                this::resetInterfacePreferences));
        card.addView(actionRow(t, R.drawable.ic_sawn_settings,
                "إعادة تشغيل ضوابط العرض",
                "إرجاع الإعدادات المقترحة للتطبيق",
                this::applyRecommendedPreferences));
        return card;
    }

    private View field(AppTheme t, String label, String value, String fallback) {
        LinearLayout row = Builders.column(this);
        row.setLayoutParams(full(8, 4));
        TextView title = Builders.text(this, label, 13, t.text, true);
        row.addView(title);
        EditText input = new EditText(this);
        input.setText(value == null || value.trim().isEmpty() ? fallback : value);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setTextColor(t.text);
        input.setHintTextColor(t.muted);
        input.setBackground(Ui.rect(t.surface2, Ui.dpf(this, 14), t.stroke,
                Math.max(1, Ui.dp(this, 1))));
        input.setPadding(Ui.dp(this, 12), Ui.dp(this, 10),
                Ui.dp(this, 12), Ui.dp(this, 10));
        input.setOnFocusChangeListener((view, focused) -> {
            if (!focused) {
                try {
                    int number = Integer.parseInt(input.getText().toString().trim());
                    if (number >= 1) {
                        prefs.edit().putString(label.startsWith("مدة")
                                ? "hali" : "glsa", String.valueOf(number)).apply();
                        new SessionManager(prefs).startNewSession();
                    }
                } catch (RuntimeException ignored) {}
            }
        });
        row.addView(input);
        return row;
    }

    private EditText sessionField(AppTheme t, String label, String value, String fallback,
                                  LinearLayout card) {
        LinearLayout row = Builders.column(this);
        row.setLayoutParams(full(8, 4));
        row.addView(Builders.text(this, label, 13, t.text, true));
        EditText input = new EditText(this);
        input.setText(value == null || value.trim().isEmpty() ? fallback : value);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setTextColor(t.text);
        input.setHintTextColor(t.muted);
        input.setBackground(Ui.rect(t.surface2, Ui.dpf(this, 14), t.stroke,
                Math.max(1, Ui.dp(this, 1))));
        input.setPadding(Ui.dp(this, 12), Ui.dp(this, 10),
                Ui.dp(this, 12), Ui.dp(this, 10));
        input.setOnFocusChangeListener((view, focused) -> {
            if (focused) return;
            try {
                int number = Integer.parseInt(input.getText().toString().trim());
                SessionManager session = new SessionManager(prefs);
                if (number >= 1) {
                    if (label.startsWith("مدة")) {
                        session.setSessionLimitMinutesOnce(number);
                    } else {
                        session.setSessionCountLimitOnce(number);
                    }
                    sessionAdjustmentMade = true;
                    input.setEnabled(!session.sessionValuesLocked());
                }
            } catch (RuntimeException ignored) {}
        });
        row.addView(input);
        card.addView(row);
        return input;
    }

    private Switch addSwitch(AppTheme t, LinearLayout card, String label, boolean checked) {
        Switch toggle = new Switch(this);
        toggle.setText(label);
        toggle.setChecked(checked);
        toggle.setTextColor(t.text);
        toggle.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        toggle.setTextDirection(View.TEXT_DIRECTION_RTL);
        toggle.setThumbTintList(android.content.res.ColorStateList.valueOf(t.primary));
        toggle.setTrackTintList(android.content.res.ColorStateList.valueOf(Ui.withAlpha(t.primary, 0.42f)));
        toggle.setLayoutParams(full(8, 4));
        toggle.setTag(R.id.ui_skip, Boolean.TRUE);
        card.addView(toggle);
        return toggle;
    }

    private View actionRow(AppTheme t, int iconRes, String titleText,
                           String subtitleText, Runnable action) {
        FrameLayout icon = Builders.badge(this, Ui.withAlpha(t.primary, 0.16f),
                iconRes, t.primary, 44, 22);
        TextView title = Builders.text(this, titleText, 14, t.text, true);
        TextView subtitle = Builders.text(this, subtitleText, 12, t.muted, false);
        LinearLayout texts = Builders.column(this);
        texts.addView(title);
        texts.addView(subtitle);
        texts.setLayoutParams(Builders.weight(1f));
        LinearLayout row = Builders.row(this, icon, texts);
        row.setBackground(Ui.ripple(Ui.withAlpha(t.primary, 0.22f),
                Ui.rect(t.surface2, Ui.dpf(this, 16), t.stroke,
                        Math.max(1, Ui.dp(this, 1))), Ui.dpf(this, 16)));
        row.setPadding(Ui.dp(this, 10), Ui.dp(this, 10),
                Ui.dp(this, 10), Ui.dp(this, 10));
        row.setLayoutParams(full(6, 4));
        row.setClickable(true);
        row.setFocusable(true);
        Motion.pressable(row);
        row.setOnClickListener(view -> action.run());
        return row;
    }

    private void resetInterfacePreferences() {
        prefs.edit()
                .putBoolean("fab_master_enabled", true)
                .putBoolean("social_visibility_locked", false)
                .putBoolean("social_youtube", true)
                .putBoolean("social_facebook", true)
                .putBoolean("social_instagram", true)
                .putBoolean("social_x", true)
                .putBoolean("social_whatsapp", true)
                .putBoolean("social_telegram", true)
                .putBoolean("pip_enabled", true)
                .putBoolean("podcast_enabled", false)
                .apply();
        new SessionManager(prefs).reset24HourWindowNow();
        build();
    }

    private void applyRecommendedPreferences() {
        SharedPreferences.Editor editor = prefs.edit();
        editor.putBoolean("blur_enabled", true)
                .putBoolean("blur_video_enabled", true)
                .putInt("blur_amount", 10)
                .putBoolean("fab_master_enabled", true)
                .putBoolean("pip_enabled", true)
                .putBoolean("podcast_enabled", false);
        String[] keys = {"fab_tasbeeh", "fab_refresh", "fab_share", "fab_mute",
                "fab_daynight", "fab_filter", "fab_browser", "fab_back",
                "fab_home", "fab_images", "fab_blur"};
        for (String key : keys) editor.putBoolean(key, true);
        editor.apply();
        build();
    }
}
