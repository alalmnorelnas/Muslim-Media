package com.MuslimMedia.ans.ui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.MuslimMedia.ans.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class UserGuideActivity extends Activity implements Themed, ThemeManager.Listener {
    private AuroraDrawable aurora;
    private int builtVersion = -1;
    private boolean started;
    private LinearLayout sectionsHost;
    private EditText search;
    private final List<GuideSection> sections = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.get(this).addListener(this);
        buildGuideSections();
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
    public boolean handleThemeChange() {
        if (builtVersion != ThemeManager.get(this).version()) build();
        return true;
    }

    @Override
    public void onThemeChanged() {
        if (!isFinishing() && !isDestroyed()) ThemeManager.crossfade(this, this::build);
    }

    private void buildGuideSections() {
        sections.clear();
        sections.add(new GuideSection("بدء سريع",
                "الشاشة الرئيسية",
                "اختر أحد مواقع التواصل من الأيقونات، أو افتح المتصفح للبحث وكتابة الرابط. "
                        + "زر التحكم العائم في أسفل الشاشة يعطيك التسبيح والتحديث والمشاركة "
                        + "والرجوع والوضع الليلي والنهاري وأدوات الحماية.\n\n"
                        + "في المرة الأولى، راجع الإعدادات وحدد مدة الجلسة وعدد الجلسات وطريقة "
                        + "التصفية المناسبة لك. لا يلزم تفعيل كل الخيارات مرة واحدة.",
                "التنقل المتجانس", "ابدأ من الإعدادات"));
        sections.add(new GuideSection("التصفح والبحث",
                "المتصفح المفلتر",
                "اكتب كلمة أو رابطًا في شريط البحث واضغط زر البحث أو Enter. الكلمات والروابط "
                        + "تمرّ أولًا عبر الفلتر، ثم تُفتح النتائج داخل المتصفح.\n\n"
                        + "عند اختيار نتيجة من جوجل، يتم تفكيك روابط الانتقال قدر الإمكان قبل فتح "
                        + "الموقع، حتى لا تحتاج إلى نسخ الرابط وإعادة إدخاله.\n\n"
                        + "إذا كان الرابط لمنصة مدعومة، يفتح في تبويبها المناسب وليس في المتصفح العام.",
                "شريط البحث", "سجل البحث"));
        sections.add(new GuideSection("سجل البحث",
                "إعادة الفتح والنسخ والحذف",
                "اضغط أيقونة السجل لتظهر نتائجك السابقة مع اسم الموقع وأيقونته. اضغط العنصر "
                        + "للإعادة، زر النسخ لحفظ الرابط، أو زر الحذف لإزالة عنصر واحد.\n\n"
                        + "للاستخدام السريع، يمكنك مسح السجل كاملًا من زر الحذف المطول على الأيقونة "
                        + "أو من الإعدادات.\n\n"
                        + "لا تُحفظ كلمات البحث غير المفلترة؛ الحذف نهائي على هذا الجهاز.",
                "سجل المنظم", "مسح الكل"));
        sections.add(new GuideSection("مواقع التواصل",
                "التبويبات والمنصات",
                "YouTube، Facebook، Instagram، X، WhatsApp وTelegram تتوفر كواجهات داخل التطبيق. "
                        + "روابط المنصة المدعومة تُوجه إلى تبويبها مباشرة حتى لو وصلت عبر مشاركة خارجية.\n\n"
                        + "يمكنك إظهار أو إخفاء الأيقونات من الإعدادات، مع وضع قفل يمنع تغيير الاختيارات "
                        + "حتى تعمد لإلغاء القفل.",
                "إظهار وإخفاء", "قفل الاختيارات"));
        sections.add(new GuideSection("التحميلات",
                "مركز التحميلات",
                "افتح أي رابط ملف أو ملف فيديو أو Blob من المتصفح، وسيتولى مدير التنزيل حفظه "
                        + "وعرض تقدمه. يتيح مركز التحميلات متابعة النشطة والمكتملة والفاشلة.\n\n"
                        + "من المركز يمكنك إعادة المحاولة، فتح الملف، حذف العنصر، ومسح المكتمل. "
                        + "قد يتطلب Android 12 وما قبله إذن الحفظ عند تنزيل الملفات العامة.",
                "تقدم ملون", "إعادة ومحاولة"));
        sections.add(new GuideSection("التصفية الذكية",
                "حجب الصور والفيديو حسب الجنس",
                "من الإعدادات اختر حجب النساء أو الرجال أو الجميع. يُطبق ذلك على الصور المصغّرة "
                        + "والمحتوى المرئي قدر الإمكان.\n\n"
                        + "تحليل YouTube يبدأ قبل ظهور الصورة ويستخدم فحصًا استباقيًا لعدة إطارات "
                        + "متتالية. عند تعذر الثقة يبقى الإطار محجوبًا، وعند اكتمال فحص آمن يظهر الفيديو.\n\n"
                        + "التصفية تقديرية وليست ضمانًا 100٪؛ استخدم الوضع الصارم للإفتراض بالتحفظ عند "
                        + "عدم اكتمال الفحص.",
                "وضع آمن", "تنبيه دقة"));
        sections.add(new GuideSection("تشويش الوسائط",
                "تشويش مؤقت قابل للإدارة",
                "فعّل تشويش الصور والفيديو واختر الدرجة المناسبة. يظهر المحتوى مع ضبابية أو طبقة "
                        + "حماية حسب إعداداتك. اضغط العنصر أو استخدم زر الفاب الخاص بالعرض للتبديل عند الحاجة.\n\n"
                        + "التشويش مكمّل للتصفية وليس بديلًا عنها؛ راجع التحديدات الحساسة قبل المشاركة.",
                "درجة التشويش", "تشويش الفيديو"));
        sections.add(new GuideSection("صورة داخل صورة",
                "تشغيل فوق التطبيقات",
                "شغّل فيديوًا في YouTube أو متصفح، ثم اخرج من التطبيق بضغط زر الصفحة الرئيسية "
                        + "أو الانتقال لتطبيق آخر. سيظهر نافذة صغيرة فوق الشاشة إذا كان جهازك يدعم PIP.\n\n"
                        + "تفعيل PIP يتم من الإعدادات. لا تعمل هذه النافذة مع التطبيقات التي تمنعها "
                        + "أو الأجهزة التي عطلتها عبر إعدادات نظام Android.",
                "تشغيل فوق التطبيقات", "ضبط Android"));
        sections.add(new GuideSection("البودكاست",
                "متابعة الصوت من شريط الإشعارات",
                "فعّل وضع البودكاست من الإعدادات، ثم شغّل فيديو أو صوتًا داخل التطبيق واخْرج منه. "
                        + "ستظهر بطاقة إشعار بها تأخير 15 ثانية، تقديم 15 ثانية، تشغيل/إيقاف مؤقت وإيقاف نهائي.\n\n"
                        + "عند تشغيل PIP، يتم تعطيل بطاقة البودكاست مؤقتًا لتجنب تكرار التحكم، ويعود البودكاست "
                        + "عند الخروج من نافذة PIP.",
                "تقدم وتراجع", "إيقاف نهائي"));
        sections.add(new GuideSection("وضع المظهر",
                "الثيم والخط والحركة",
                "افتح معرض المظهر لتغيير الألوان والثيم والخط ومستوى الحركة. الوضع التلقائي يطابق "
                        + "ليلي/نهاري مع إعدادات الهاتف.\n\n"
                        + "يفضل الحفاظ على الحركة الخفيفة للأجهزة المتوسطة أو لتوفير البطارية.",
                "معاينة فورية", "ملاءمة العين"));
        sections.add(new GuideSection("الجلسات والوقت",
                "تنظيم الاستخدام",
                "اضبط مدة الجلسة وعدد الجلسات اليومية من الإعدادات. عند انتهاء الوقت تُقفل جلسات "
                        + "مؤقتًا ويصبح الرجوع غير متاح حتى انتهاء المدة المحددة.\n\n"
                        + "إعادة تعيين عداد الجلسات لا تمحو سجل البحث أو إعدادات التصفية.",
                "مدة الجلسة", "العدد اليومي"));
        sections.add(new GuideSection("زر التحكم العائم",
                "تخصيص الأزرار",
                "زر الفاب الرئيسي يمكن إظهاره أو إخفاؤه بالكامل، ويمكن إخفاء كل زر داخلي منفردًا: "
                        + "التسبيح، التحديث، المشاركة، الكتم، النهار/الليل، الحظر، المتصفح والرجوع "
                        + "والصفحة الرئيسية والصور والتشويش.\n\n"
                        + "إخفاء الخيارات لا يحذف إعداداتك؛ هي فقط تختفي من القائمة العائمة.",
                "قائمة مختصرة", "عرض حسب الحاجة"));
        sections.add(new GuideSection("الخصوصية والأمان",
                "بياناتك على الجهاز",
                "السجل والتفضيلات تُحفظ على الجهاز. لا يحتاج تنزيل سجل البحث إلى حساب عالمي في التطبيق. "
                        + "الخدمات الاختيارية مثل Telegram قد تستخدم مصادقة مجهولة أو مزودًا خارجيًا لفحص المحتوى.\n\n"
                        + "قبل إرسال بيانات إلى Telegram، يوضح التطبيق الغرض من الفحص وهوية الجمهور المختارة.",
                "حذف السجل", "الخدمات الاختيارية"));
        sections.add(new GuideSection("استكشاف الأخطاء",
                "حلول سريعة",
                "إذا لم يفتح الفيديو: تحقق من الاتصال وAndroid System WebView ثم أعد فتح التبويب.\n\n"
                        + "إذا بقيت النافذة محجوبة: تحقق من إعدادات التصفية وجرّب الوضع الصارم.\n\n"
                        + "إذا لم يظهر PIP: تحقق أن ميزة PIP مفعلة في الإعدادات وإعدادات Android "
                        + "وجهازك يدعم النوافذ الصغيرة.\n\n"
                        + "إذا لم يعمل البودكاست: فعّل الإذن والإعداد ثم تأكد أن فيديو أو صوتًا ما زال قيد التشغيل.",
                "تحديث WebView", "المراقبة والتشخيص"));
        sections.add(new GuideSection("قواعد الاستخدام",
                "نصائح ذكية",
                "التصفية مفيدة للحفاظ على وقتك ووعيها، وليست رقابة مطلقة. راجع إعداداتك بانتظام، "
                        + "واستخدم الحجب الصارم عند الحاجة، ولا تُشارك معلومات حساسة في البحث أو القنوات.\n\n"
                        + "لتحقيق أفضل تجربة، حدّث التطبيق وWebView واتبع تحديثات الجهاز ونظام الأمان.",
                "بالمشاركة تذكر", "تحديثات مستمرة"));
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
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout page = Builders.column(this);
        int pad = Ui.dp(this, 16);
        page.setPadding(pad, Ui.dp(this, 10), pad, Ui.dp(this, 28));
        scroll.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        page.addView(header(t));
        page.addView(searchCard(t));
        page.addView(tocCard(t));
        sectionsHost = Builders.column(this);
        page.addView(sectionsHost);
        page.addView(footerCard(t));

        setContentView(root);
        manager.applyFonts(root);
        filterSections("");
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
        back.setOnClickListener(view -> finish());
        Motion.pressable(back);
        LinearLayout title = Builders.column(this);
        title.addView(Builders.text(this, "دليل المستخدم", 24, t.text, true));
        title.addView(Builders.text(this, "كل ما تحتاجه للاستفادة من التطبيق بأمان وسهولة",
                13, t.accent, false));
        title.setLayoutParams(Builders.weight(1f));
        LinearLayout row = Builders.row(this, back, title);
        row.setLayoutParams(full(4, 10));
        return row;
    }

    private View searchCard(AppTheme t) {
        LinearLayout card = Builders.column(this);
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 10),
                Ui.dp(this, 12), Ui.dp(this, 10));
        card.setBackground(Ui.rect(t.surface, Ui.dpf(this, 22), t.stroke,
                Math.max(1, Ui.dp(this, 1))));
        search = new EditText(this);
        search.setHint("ابحث في الدليل");
        search.setTextDirection(View.TEXT_DIRECTION_RTL);
        search.setTextColor(t.text);
        search.setHintTextColor(t.muted);
        search.setTextSize(15);
        search.setBackground(Ui.rect(t.surface2, Ui.dpf(this, 16), t.stroke,
                Math.max(1, Ui.dp(this, 1))));
        search.setPadding(Ui.dp(this, 14), Ui.dp(this, 11),
                Ui.dp(this, 14), Ui.dp(this, 11));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterSections(s == null ? "" : s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        card.addView(search);
        card.setLayoutParams(full(0, 8));
        return card;
    }

    private View tocCard(AppTheme t) {
        LinearLayout card = Builders.column(this);
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 12),
                Ui.dp(this, 12), Ui.dp(this, 12));
        card.setBackground(Ui.rect(t.surface, Ui.dpf(this, 22), t.stroke,
                Math.max(1, Ui.dp(this, 1))));
        card.addView(Builders.text(this, "المحتويات السريعة", 16, t.text, true));
        LinearLayout chips = Builders.column(this);
        String[] labels = {"بدء سريع", "البحث والسجل", "التبويبات", "التنزيلات",
                "التصفية", "PIP والبودكاست", "الإعدادات", "الخصوصية"};
        for (String label : labels) {
            TextView chip = Builders.text(this, label, 13, t.text, true);
            chip.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            chip.setPadding(Ui.dp(this, 12), Ui.dp(this, 9),
                    Ui.dp(this, 12), Ui.dp(this, 9));
            chip.setBackground(Ui.ripple(Ui.withAlpha(t.primary, 0.22f),
                    Ui.rect(t.surface2, Ui.dpf(this, 16), t.stroke,
                            Math.max(1, Ui.dp(this, 1))), Ui.dpf(this, 16)));
            chip.setLayoutParams(full(4, 4));
            chip.setClickable(true);
            Motion.pressable(chip);
            chip.setOnClickListener(view -> {
                search.setText(label);
                search.requestFocus();
            });
            chips.addView(chip);
        }
        card.addView(chips);
        card.setLayoutParams(full(0, 10));
        return card;
    }

    private void filterSections(String query) {
        if (sectionsHost == null) return;
        sectionsHost.removeAllViews();
        String normalized = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        for (GuideSection section : sections) {
            String haystack = (section.title + " " + section.subtitle + " "
                    + section.body + " " + section.keywordA + " "
                    + section.keywordB).toLowerCase(Locale.ROOT);
            if (!normalized.isEmpty() && !haystack.contains(normalized)) continue;
            sectionsHost.addView(sectionCard(section));
        }
        if (sectionsHost.getChildCount() == 0) {
            AppTheme t = ThemeManager.get(this).theme();
            TextView empty = Builders.text(this,
                    "لا توجد نتيجة مطابقة. جرّب كلمة أخرى مثل: تحميل، تنبيه، PIP، بحث أو خصوصية.",
                    14, t.muted, false);
            empty.setPadding(Ui.dp(this, 16), Ui.dp(this, 24),
                    Ui.dp(this, 16), Ui.dp(this, 24));
            sectionsHost.addView(empty);
        }
    }

    private View sectionCard(final GuideSection section) {
        AppTheme t = ThemeManager.get(this).theme();
        LinearLayout card = Builders.column(this);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12),
                Ui.dp(this, 14), Ui.dp(this, 12));
        card.setBackground(Ui.rect(t.surface, Ui.dpf(this, 22), t.stroke,
                Math.max(1, Ui.dp(this, 1))));
        card.setLayoutParams(full(0, 8));

        TextView eyebrow = Builders.text(this, section.title, 12, t.accent, true);
        TextView title = Builders.text(this, section.subtitle, 17, t.text, true);
        TextView body = Builders.text(this, section.body, 14, t.muted, false);
        body.setVisibility(View.GONE);

        FrameLayout chevron = Builders.badge(this, Ui.withAlpha(t.primary, 0.16f),
                R.drawable.ic_sawn_back, t.primary, 38, 18);
        title.setLayoutParams(Builders.weight(1f));
        LinearLayout header = Builders.row(this, chevron, title);
        header.setClickable(true);
        header.setFocusable(true);
        header.setLayoutParams(full(0, 4));
        header.setOnClickListener(view -> {
            boolean open = body.getVisibility() == View.VISIBLE;
            body.setVisibility(open ? View.GONE : View.VISIBLE);
            chevron.animate().rotation(open ? 0f : 90f).setDuration(180).start();
        });
        Motion.pressable(header);

        card.addView(eyebrow);
        card.addView(header);
        card.addView(body);

        LinearLayout keywords = Builders.row(this);
        keywords.setLayoutParams(full(8, 0));
        keywords.addView(keyword(t, section.keywordA));
        keywords.addView(keyword(t, section.keywordB));
        card.addView(keywords);
        return card;
    }

    private View keyword(AppTheme t, String text) {
        TextView chip = Builders.text(this, text, 11, t.primary, true);
        chip.setPadding(Ui.dp(this, 9), Ui.dp(this, 6),
                Ui.dp(this, 9), Ui.dp(this, 6));
        chip.setBackground(Ui.rect(Ui.withAlpha(t.primary, 0.12f),
                Ui.dpf(this, 14), Ui.withAlpha(t.primary, 0.18f),
                Math.max(1, Ui.dp(this, 1))));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        chip.setLayoutParams(params);
        return chip;
    }

    private View footerCard(AppTheme t) {
        LinearLayout card = Builders.column(this);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 14),
                Ui.dp(this, 14), Ui.dp(this, 14));
        card.setBackground(Ui.rect(t.surface2, Ui.dpf(this, 22), t.stroke,
                Math.max(1, Ui.dp(this, 1))));
        card.addView(Builders.text(this, "مراجع سريعة", 16, t.text, true));
        card.addView(Builders.text(this,
                "الإعدادات: شاشة المظهر والواجهة والخصوصية والجلسات والوسائط.\n"
                        + "السجل: حفظات البحث وإدارة الرابط.\n"
                        + "مركز التنزيلات: حالة التنزيلات والفتح والإعادة والحذف.",
                13, t.muted, false));
        card.addView(Builders.text(this,
                "هذا الدليل يشرح الميزات المتاحة؛ احتفظ دائمًا بنسخة حديثة من التطبيق وAndroid System WebView.",
                12, t.accent, false));
        card.setLayoutParams(full(12, 4));
        return card;
    }

    private static final class GuideSection {
        final String title;
        final String subtitle;
        final String body;
        final String keywordA;
        final String keywordB;

        GuideSection(String title, String subtitle, String body,
                String keywordA, String keywordB) {
            this.title = title;
            this.subtitle = subtitle;
            this.body = body;
            this.keywordA = keywordA;
            this.keywordB = keywordB;
        }
    }
}
