// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.crash;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.graphics.Typeface;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import com.MuslimMedia.ans.R;
import com.MuslimMedia.ans.ui.AppTheme;
import com.MuslimMedia.ans.ui.ThemeManager;
import com.MuslimMedia.ans.ui.Themed;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * شاشة تقرير الخطأ (تعمل في عملية مستقلة :crash حتى لو انهارت العملية الرئيسية).
 * تعرض: ملخصًا ملونًا، مكان الخطأ، تشخيصًا مقترحًا، والتقرير الكامل بألوان،
 * مع نسخ/مشاركة كنص/إرسال كملف/تقارير سابقة/إعادة تشغيل.
 */
public final class CrashActivity extends AppCompatActivity implements Themed {
    private static final int SHARE_TEXT_LIMIT = 150_000;
    private static final Pattern LOG_LINE =
            Pattern.compile("^\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d\\.\\d+\\s+\\d+\\s+\\d+\\s+([VDIWEF])\\s.*");
    private static final Pattern EXCEPTION_LINE =
            Pattern.compile("^[\\w.$]+(Exception|Error|Throwable)\\b.*");

    private boolean afterCrash;
    private File current;
    private String currentText = "";

    private View contentGroup;
    private View reportCard;
    private TextView headerTitle;
    private TextView headerSub;
    private TextView tvEmpty;
    private TextView tvErrTitle;
    private TextView tvKind;
    private TextView tvLocation;
    private TextView tvRoot;
    private TextView tvMeta;
    private TextView tvHint;
    private TextView tvReport;
    private MaterialButton btnCopy;
    private MaterialButton btnShare;
    private MaterialButton btnFile;
    private MaterialButton btnRestart;
    private MaterialButton btnClose;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ThemeManager.applyTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_crash);
        afterCrash = getIntent().getBooleanExtra(CrashReporter.EXTRA_AFTER_CRASH, false);
        CrashReporter.clearPending(this);
        bindViews();

        File report = null;
        String path = getIntent().getStringExtra(CrashReporter.EXTRA_REPORT_PATH);
        if (path != null && new File(path).exists()) {
            report = new File(path);
        } else {
            List<File> all = CrashReporter.listReports(this);
            if (!all.isEmpty()) {
                report = all.get(0);
            }
        }
        show(report);
        animateEntrance();
    }

    private void bindViews() {
        contentGroup = findViewById(R.id.contentGroup);
        reportCard = findViewById(R.id.reportCard);
        headerTitle = findViewById(R.id.headerTitle);
        headerSub = findViewById(R.id.headerSub);
        tvEmpty = findViewById(R.id.tvEmpty);
        tvErrTitle = findViewById(R.id.tvErrTitle);
        tvKind = findViewById(R.id.tvKind);
        tvLocation = findViewById(R.id.tvLocation);
        tvRoot = findViewById(R.id.tvRoot);
        tvMeta = findViewById(R.id.tvMeta);
        tvHint = findViewById(R.id.tvHint);
        tvReport = findViewById(R.id.tvReport);
        btnCopy = findViewById(R.id.btnCopy);
        btnShare = findViewById(R.id.btnShare);
        btnFile = findViewById(R.id.btnFile);
        btnRestart = findViewById(R.id.btnRestart);
        btnClose = findViewById(R.id.btnClose);

        btnCopy.setOnClickListener(view -> copyReport());
        btnShare.setOnClickListener(view -> shareText());
        btnFile.setOnClickListener(view -> shareFile());
        findViewById(R.id.btnHistory).setOnClickListener(view -> showHistory());
        btnRestart.setOnClickListener(view -> restartApp());
        btnClose.setOnClickListener(view -> closeScreen());

        if (!afterCrash) {
            btnRestart.setVisibility(View.GONE);
            btnClose.setText("رجوع");
        }
    }

    private void animateEntrance() {
        View[] views = {findViewById(R.id.headerRow), contentGroup};
        for (int index = 0; index < views.length; index++) {
            View view = views[index];
            view.setAlpha(0f);
            view.setTranslationY(40f);
            view.animate().alpha(1f).translationY(0f).setStartDelay(90L * index).setDuration(420L).start();
        }
    }

    // ------------------------------------------------------------------ العرض
    private void show(@Nullable File report) {
        current = report;
        if (report == null) {
            headerTitle.setText("لا توجد تقارير أخطاء");
            headerSub.setText("لم يسجَّل أي خطأ حتى الآن، وهذا جيد.");
            contentGroup.setVisibility(View.GONE);
            reportCard.setVisibility(View.GONE);
            tvEmpty.setVisibility(View.VISIBLE);
            btnCopy.setEnabled(false);
            btnShare.setEnabled(false);
            btnFile.setEnabled(false);
            return;
        }
        tvEmpty.setVisibility(View.GONE);
        contentGroup.setVisibility(View.VISIBLE);
        reportCard.setVisibility(View.VISIBLE);
        btnCopy.setEnabled(true);
        btnShare.setEnabled(true);
        btnFile.setEnabled(true);

        try {
            currentText = CrashReporter.readText(report);
        } catch (IOException error) {
            currentText = "تعذّرت قراءة ملف التقرير: " + error;
        }
        CrashReporter.Info info = CrashReporter.readInfo(report);
        if (info != null) {
            boolean diagnostic = info.kind != null && info.kind.startsWith("تشخيص");
            headerTitle.setText(info.fatal ? "حدث خطأ وأُغلق التطبيق"
                    : diagnostic ? "تقرير تشخيص ذكي" : "خطأ تم التقاطه");
            headerSub.setText(info.fatal
                    ? "حفظنا تقريرًا مفصّلًا. انسخه أو شاركه وأرسله للمطوّر."
                    : diagnostic ? "تم تسجيل الحالة الحالية وبيانات التجربة للمساعدة في تحديد السبب."
                    : "التطبيق ما زال يعمل، لكن هذا الخطأ سُجّل للمراجعة.");
            tvErrTitle.setText(info.title);
            tvKind.setText(info.kind);
            tvLocation.setText(info.location);
            tvRoot.setText(info.rootCause);
            tvHint.setText(info.hint);
            StringBuilder meta = new StringBuilder();
            meta.append("الوقت: ").append(info.time).append('\n');
            meta.append("الخيط: ").append(info.thread).append('\n');
            meta.append("الشاشة: ").append(info.screen);
            if (!info.where.isEmpty()) {
                meta.append('\n').append("مكان الالتقاط: ").append(info.where);
            }
            tvMeta.setText(meta.toString());
        } else {
            headerTitle.setText("تقرير خطأ");
            headerSub.setText(report.getName());
            tvErrTitle.setText(firstLine(currentText));
            tvKind.setText("");
            tvLocation.setText("");
            tvRoot.setText("");
            tvHint.setText("");
            tvMeta.setText("");
        }
        tvReport.setText(colorize(previewOf(currentText)));
    }

    /**
     * العرض على الشاشة مقتطع (الملخص والـ stack يأتيان أولًا)، لأن TextView ضخمًا جدًا
     * يتجاوز حدّ الرسم في الـ GPU فيظهر فارغًا. النسخ والمشاركة والملف تتضمن التقرير كاملًا.
     */
    private static String previewOf(String text) {
        final int maxLines = 260;
        int index = 0;
        for (int line = 0; line < maxLines; line++) {
            index = text.indexOf('\n', index);
            if (index < 0) {
                return text;
            }
            index++;
        }
        return text.substring(0, index)
                + "\n## … اقتُطع العرض هنا\nالتقرير الكامل (مع logcat) في «نسخ التقرير» و«إرسال كملف».\n";
    }

    private static String firstLine(String text) {
        int end = text.indexOf('\n');
        return end < 0 ? text : text.substring(0, end);
    }

    /** تلوين التقرير: عناوين ذهبية، كودك أخضر، الاستثناءات حمراء، logcat حسب المستوى. */
    private CharSequence colorize(String text) {
        final AppTheme theme = ThemeManager.get(this).theme();
        final int gold = theme.accent;
        final int emerald = theme.primary;
        final int red = theme.danger;
        final int muted = theme.logMuted;
        final int key = theme.key;
        final int normal = theme.text;

        SpannableStringBuilder out = new SpannableStringBuilder();
        String section = "";
        for (String rawLine : text.split("\n", -1)) {
            String line = rawLine;
            int start = out.length();
            int color = normal;
            boolean bold = false;
            boolean header = false;
            int keyEnd = -1;

            if (line.startsWith("## ")) {
                section = line;
                line = "▌ " + line.substring(3);
                color = gold;
                bold = true;
                header = true;
            } else if (section.contains("Logcat")) {
                Matcher matcher = LOG_LINE.matcher(line);
                if (matcher.matches()) {
                    String level = matcher.group(1);
                    color = "E".equals(level) || "F".equals(level) ? red
                            : "W".equals(level) ? gold
                            : "I".equals(level) ? emerald : muted;
                } else {
                    color = muted;
                }
            } else if (line.contains("at com.MuslimMedia.ans")) {
                color = emerald;
                bold = true;
            } else if (line.startsWith("\tat ") || line.startsWith("\t...")) {
                color = muted;
            } else if (line.startsWith("Caused by:") || line.startsWith("Suppressed:")
                    || EXCEPTION_LINE.matcher(line).matches()) {
                color = red;
                bold = true;
            } else if (section.contains("الملخص") || section.contains("الجهاز")
                    || section.contains("التطبيق") || section.contains("تفاصيل")) {
                int colon = line.indexOf(": ");
                if (colon > 0 && colon < 40 && !line.startsWith(" ")) {
                    keyEnd = colon + 1;
                }
            }

            out.append(line).append('\n');
            int end = out.length() - 1;
            if (keyEnd > 0) {
                out.setSpan(new ForegroundColorSpan(key), start, start + keyEnd,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new StyleSpan(Typeface.BOLD), start, start + keyEnd,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(normal), start + keyEnd, end,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (end > start) {
                out.setSpan(new ForegroundColorSpan(color), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (bold) {
                    out.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (header) {
                    out.setSpan(new RelativeSizeSpan(1.15f), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ الإجراءات
    private void copyReport() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            toast("تعذّر الوصول للحافظة.");
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("تقرير خطأ Muslim Media", currentText));
        toast("تم نسخ التقرير كاملًا (" + currentText.length() + " حرف). الصقه في أي محادثة.");
    }

    private void shareText() {
        String text = currentText.length() > SHARE_TEXT_LIMIT
                ? currentText.substring(0, SHARE_TEXT_LIMIT) + "\n…(اقتُطع، استخدم «إرسال كملف» للتقرير كاملًا)"
                : currentText;
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "تقرير خطأ - Muslim Media")
                .putExtra(Intent.EXTRA_TEXT, text);
        startChooser(send, "مشاركة التقرير");
    }

    private void shareFile() {
        if (current == null) {
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".crashfiles", current);
            Intent send = new Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "تقرير خطأ - Muslim Media")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri("تقرير الخطأ", uri));
            startChooser(send, "إرسال التقرير كملف");
        } catch (IllegalArgumentException error) {
            toast("تعذّر تجهيز الملف: " + error.getMessage());
        }
    }

    private void startChooser(Intent send, String title) {
        try {
            startActivity(Intent.createChooser(send, title));
        } catch (android.content.ActivityNotFoundException error) {
            toast("لا يوجد تطبيق للمشاركة. استخدم «نسخ التقرير».");
        }
    }

    private void showHistory() {
        final List<File> files = CrashReporter.listReports(this);
        if (files.isEmpty()) {
            toast("لا توجد تقارير محفوظة.");
            return;
        }
        String[] labels = new String[files.size()];
        for (int index = 0; index < files.size(); index++) {
            CrashReporter.Info info = CrashReporter.readInfo(files.get(index));
            if (info == null) {
                labels[index] = files.get(index).getName();
            } else {
                String title = info.title.length() > 70 ? info.title.substring(0, 70) + "…" : info.title;
                labels[index] = (info.fatal ? "🔴 " : "🟡 ") + info.time + "\n" + title;
            }
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("التقارير السابقة (" + files.size() + ")")
                .setItems(labels, (dialog, which) -> show(files.get(which)))
                .setNeutralButton("حذف الكل", (dialog, which) -> {
                    CrashReporter.deleteAll(this);
                    show(null);
                })
                .setNegativeButton("إغلاق", null)
                .show();
    }

    private void restartApp() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(launch);
        }
        finishAndRemoveTask();
    }

    private void closeScreen() {
        if (afterCrash) {
            finishAndRemoveTask();
            Process.killProcess(Process.myPid());
        } else {
            finish();
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
