// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.crash;

import android.annotation.TargetApi;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * نظام تقارير الأخطاء لكل التطبيق.
 *
 * <ul>
 *   <li>يلتقط أي استثناء/خطأ غير ممسوك في أي خيط (بما فيها Error مثل NoSuchMethodError وOutOfMemoryError).</li>
 *   <li>يحفظ تقريرًا مفصّلًا في ملف قبل إغلاق التطبيق، ثم يعرضه في {@link CrashActivity} (عملية مستقلة).</li>
 *   <li>يرصد في التشغيل التالي الانهيارات الأصلية (native) وANR وقتل النظام للعملية (أندرويد 11+).</li>
 *   <li>يتيح تسجيل الأخطاء الممسوكة عبر {@link #reportHandled}.</li>
 * </ul>
 */
public final class CrashReporter {
    public static final String EXTRA_REPORT_PATH = "com.MuslimMedia.ans.crash.REPORT_PATH";
    public static final String EXTRA_AFTER_CRASH = "com.MuslimMedia.ans.crash.AFTER_CRASH";

    private static final String TAG = "CrashReporter";
    private static final String DIR_NAME = "crash_reports";
    private static final String PENDING_FILE = "pending.txt";
    private static final String MARKER_FILE = "last_fatal.txt";
    private static final String PREFS = "crash_reporter";
    private static final String APP_PACKAGE_PREFIX = "com.MuslimMedia.ans";
    private static final int MAX_REPORTS = 30;
    private static final int MAX_BREADCRUMBS = 80;
    private static final int LOGCAT_LINES = 300;
    private static final long CRASH_LOOP_WINDOW_MS = 4000;

    private static final LinkedList<String> BREADCRUMBS = new LinkedList<>();
    private static final AtomicBoolean FATAL_IN_PROGRESS = new AtomicBoolean(false);
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "crash-reporter");
        thread.setDaemon(true);
        return thread;
    });

    private static volatile Application app;
    private static volatile WeakReference<Activity> topActivity = new WeakReference<>(null);
    private static volatile String currentScreen = "(لم تُفتح شاشة بعد)";

    private CrashReporter() {
    }

    /** بيانات ملخّصة للتقرير (تُحفظ بجانب النص كملف json). */
    public static final class Info {
        public String title = "";
        public String kind = "";
        public String location = "";
        public String rootCause = "";
        public String thread = "";
        public String hint = "";
        public String where = "";
        public String screen = "";
        public String time = "";
        public long timeMs;
        public boolean fatal;

        JSONObject toJson() throws JSONException {
            JSONObject json = new JSONObject();
            json.put("title", title);
            json.put("kind", kind);
            json.put("location", location);
            json.put("rootCause", rootCause);
            json.put("thread", thread);
            json.put("hint", hint);
            json.put("where", where);
            json.put("screen", screen);
            json.put("time", time);
            json.put("timeMs", timeMs);
            json.put("fatal", fatal);
            return json;
        }

        static Info fromJson(JSONObject json) {
            Info info = new Info();
            info.title = json.optString("title");
            info.kind = json.optString("kind");
            info.location = json.optString("location");
            info.rootCause = json.optString("rootCause");
            info.thread = json.optString("thread");
            info.hint = json.optString("hint");
            info.where = json.optString("where");
            info.screen = json.optString("screen");
            info.time = json.optString("time");
            info.timeMs = json.optLong("timeMs");
            info.fatal = json.optBoolean("fatal");
            return info;
        }
    }

    // ------------------------------------------------------------------ التركيب
    /** يُستدعى مرة واحدة من Application.onCreate. */
    public static void install(Application application) {
        app = application;
        if (!isMainProcess(application)) {
            return; // عملية شاشة الأخطاء (:crash) لا تحتاج التقاط
        }
        registerLifecycle(application);
        breadcrumb("بدء التطبيق (Application.onCreate)");

        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            if (!FATAL_IN_PROGRESS.compareAndSet(false, true)) {
                return; // خيط آخر يعالج الانهيار الآن
            }
            boolean handled = false;
            try {
                handleFatal(thread, error);
                handled = true;
            } catch (Throwable reporterFailure) {
                Log.e(TAG, "Crash reporter failed", reporterFailure);
            }
            if (!handled && previous != null) {
                previous.uncaughtException(thread, error);
                return;
            }
            Process.killProcess(Process.myPid());
            System.exit(10);
        });

        if (Build.VERSION.SDK_INT >= 30) {
            IO.execute(CrashReporter::scanPreviousExit);
        }
    }

    private static boolean isMainProcess(Context context) {
        try (FileInputStream in = new FileInputStream("/proc/self/cmdline")) {
            byte[] buffer = new byte[256];
            int read = in.read(buffer);
            if (read <= 0) {
                return true;
            }
            int end = 0;
            while (end < read && buffer[end] != 0) {
                end++;
            }
            return context.getPackageName().equals(new String(buffer, 0, end, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException error) {
            return true;
        }
    }

    private static void registerLifecycle(Application application) {
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
                breadcrumb("فتح شاشة: " + activity.getClass().getSimpleName()
                        + (savedInstanceState != null ? " (استعادة حالة)" : ""));
            }

            @Override
            public void onActivityStarted(Activity activity) {
            }

            @Override
            public void onActivityResumed(Activity activity) {
                topActivity = new WeakReference<>(activity);
                currentScreen = activity.getClass().getName();
                maybeShowPending(activity);
            }

            @Override
            public void onActivityPaused(Activity activity) {
            }

            @Override
            public void onActivityStopped(Activity activity) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
                breadcrumb("إغلاق شاشة: " + activity.getClass().getSimpleName());
            }
        });
    }

    /** يسجّل حدثًا يظهر في تقرير أي خطأ لاحق ("ماذا كان المستخدم يفعل؟"). */
    public static void breadcrumb(String message) {
        String line = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(new Date()) + "  " + message;
        synchronized (BREADCRUMBS) {
            BREADCRUMBS.addLast(line);
            while (BREADCRUMBS.size() > MAX_BREADCRUMBS) {
                BREADCRUMBS.removeFirst();
            }
        }
    }

    // ------------------------------------------------------------------ أخطاء قاتلة
    private static void handleFatal(Thread thread, Throwable error) throws IOException {
        Context context = app;
        long now = System.currentTimeMillis();
        File dir = reportsDir(context);
        dir.mkdirs();
        File txt = newReportFile(dir, "crash", now);
        Info info = analyze(error, thread, true, null, now);

        // المرحلة 1: تقرير مصغّر وسريع (يعمل حتى لو كانت الذاكرة منتهية)
        try {
            writeText(txt, minimalReport(info, error));
            writeText(infoFile(txt), info.toJson().toString());
        } catch (Throwable ignored) {
            // نكمل
        }
        // المرحلة 2: التقرير الكامل (جهاز، ذاكرة، أحداث، logcat)
        try {
            writeText(txt, buildReport(context, info, error, thread, captureLogcat()));
        } catch (Throwable ignored) {
            // يبقى المصغّر
        }

        long previousFatal = readLong(new File(dir, MARKER_FILE));
        writeText(new File(dir, MARKER_FILE), String.valueOf(now));
        writeText(new File(dir, PENDING_FILE), txt.getAbsolutePath());
        if (now - previousFatal > CRASH_LOOP_WINDOW_MS) {
            Intent intent = new Intent(context, CrashActivity.class)
                    .putExtra(EXTRA_REPORT_PATH, txt.getAbsolutePath())
                    .putExtra(EXTRA_AFTER_CRASH, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            context.startActivity(intent);
        }
        trim(dir);
    }

    // ------------------------------------------------------------------ أخطاء ممسوكة
    /**
     * يسجّل خطأً تم التقاطه (try/catch) دون إغلاق التطبيق، ويعيد ملف التقرير.
     * استدعِه من أي مكان: {@code CrashReporter.reportHandled(this, "المكان", error)}.
     */
    public static File reportHandled(Context context, String where, Throwable error) {
        final Context appContext = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        long now = System.currentTimeMillis();
        File dir = reportsDir(appContext);
        dir.mkdirs();
        final File txt = newReportFile(dir, "handled", now);
        final Thread thread = Thread.currentThread();
        final Info info = analyze(error, thread, false, where, now);
        breadcrumb("خطأ ممسوك في " + where + ": " + describe(error));
        try {
            writeText(txt, minimalReport(info, error));
            writeText(infoFile(txt), info.toJson().toString());
        } catch (Throwable ignored) {
            // نكمل
        }
        final Throwable captured = error;
        IO.execute(() -> {
            try {
                writeText(txt, buildReport(appContext, info, captured, thread, captureLogcat()));
            } catch (Throwable ignored) {
                // يبقى المصغّر
            }
            trim(dir);
        });
        return txt;
    }

    /**
     * يحفظ تقرير تشخيصي للمستخدم والبرمجة دون اعتباره crash.
     * يستخدم نفس شاشة التقارير المدعومة بالثيم ونسخ/مشاركة/إرسال ملف.
     */
    public static File reportDiagnostic(Context context, String title, String kind,
            String details, String hint) {
        final Context appContext = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        long now = System.currentTimeMillis();
        File dir = reportsDir(appContext);
        dir.mkdirs();
        File txt = newReportFile(dir, "diagnostic", now);
        Info info = new Info();
        info.fatal = false;
        info.where = kind;
        info.timeMs = now;
        info.time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(now));
        info.screen = currentScreen;
        info.thread = describeThread(Thread.currentThread());
        info.title = title;
        info.kind = kind;
        info.location = "تشخيص حالة التطبيق (عدم ظهور واجهة Telegram)";
        info.rootCause = details.length() > 2000 ? details.substring(0, 2000) : details;
        info.hint = hint == null || hint.isEmpty()
                ? "أرسل التقرير كاملًا للمطوّر؛ لا توجد تخمينات مطلوبة." : hint;
        breadcrumb("تشخيص: " + title);
        try {
            StringBuilder sb = new StringBuilder(16 * 1024);
            sb.append("## الملخص\n");
            sb.append("الحالة: تشخيص تشغيلي، التطبيق ما زال يعمل\n");
            sb.append("الحدث: ").append(title).append('\n');
            sb.append("نوع التشخيص: ").append(kind).append('\n');
            sb.append("الشاشة: ").append(info.screen).append('\n');
            sb.append("الوقت: ").append(info.time).append('\n');
            sb.append("التشخيص المقترح: ").append(info.hint).append("\n\n");
            sb.append("## تفاصيل الحالة\n").append(details).append("\n\n");
            appendEnvironment(sb, appContext);
            sb.append("## آخر الأحداث\n");
            synchronized (BREADCRUMBS) {
                if (BREADCRUMBS.isEmpty()) {
                    sb.append("(لا أحداث)\n");
                } else {
                    for (String line : BREADCRUMBS) {
                        sb.append(line).append('\n');
                    }
                }
            }
            sb.append('\n').append("## Logcat\n").append(captureLogcat());
            writeText(txt, sb.toString());
            writeText(infoFile(txt), info.toJson().toString());
        } catch (Throwable ignored) {
            // يبقى الملف إن نجح الكتابة الجزئية.
        }
        trim(dir);
        return txt;
    }

    // ------------------------------------------------------------------ التحليل
    private static Info analyze(Throwable error, Thread thread, boolean fatal, String where, long now) {
        Info info = new Info();
        info.fatal = fatal;
        info.where = where == null ? "" : where;
        info.timeMs = now;
        info.time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(now));
        info.screen = currentScreen;
        info.thread = describeThread(thread);
        Throwable root = rootCause(error);
        info.title = describe(error);
        info.kind = kindOf(error);
        info.location = firstAppFrame(error);
        StackTraceElement[] rootTrace = root.getStackTrace();
        info.rootCause = describe(root)
                + (rootTrace.length > 0 ? "\n   عند: " + rootTrace[0] : "");
        info.hint = hintFor(error);
        return info;
    }

    private static String describeThread(Thread thread) {
        if (thread == null) {
            return "غير معروف";
        }
        boolean main = Looper.getMainLooper() != null && Looper.getMainLooper().getThread() == thread;
        return thread.getName() + " (id=" + thread.getId() + ")" + (main ? " [الخيط الرئيسي]" : " [خيط خلفي]");
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        if (message != null && message.length() > 600) {
            message = message.substring(0, 600) + "…";
        }
        return error.getClass().getName() + (message == null ? "" : ": " + message);
    }

    private static List<Throwable> chain(Throwable error) {
        List<Throwable> list = new ArrayList<>();
        Throwable current = error;
        while (current != null && list.size() < 12 && !list.contains(current)) {
            list.add(current);
            current = current.getCause();
        }
        return list;
    }

    private static Throwable rootCause(Throwable error) {
        List<Throwable> list = chain(error);
        return list.get(list.size() - 1);
    }

    /** أول سطر في stack يخص كود التطبيق نفسه (يبدأ من السبب الجذري ثم للخارج). */
    private static String firstAppFrame(Throwable error) {
        List<Throwable> list = chain(error);
        for (int index = list.size() - 1; index >= 0; index--) {
            for (StackTraceElement element : list.get(index).getStackTrace()) {
                if (element.getClassName().startsWith(APP_PACKAGE_PREFIX)) {
                    return element.toString();
                }
            }
        }
        return "لا يوجد سطر من كود التطبيق في الـ stack: الخطأ داخل مكتبة أو النظام. راجع «أصل الخطأ» والـ stack أدناه.";
    }

    private static boolean hasType(List<Throwable> chain, Class<?> type) {
        for (Throwable item : chain) {
            if (type.isInstance(item)) {
                return true;
            }
        }
        return false;
    }

    private static String kindOf(Throwable error) {
        List<Throwable> chain = chain(error);
        if (hasType(chain, OutOfMemoryError.class)) {
            return "نفاد الذاكرة (OutOfMemoryError)";
        }
        if (hasType(chain, StackOverflowError.class)) {
            return "تكرار لا نهائي (StackOverflowError)";
        }
        if (hasType(chain, LinkageError.class)) {
            return "خطأ ربط/تحميل مكتبات (LinkageError)";
        }
        if (error instanceof Error) {
            return "خطأ فادح (Error)";
        }
        if (error instanceof RuntimeException) {
            return "استثناء وقت التشغيل (RuntimeException)";
        }
        return "استثناء (Exception)";
    }

    private static String hintFor(Throwable error) {
        List<Throwable> chain = chain(error);
        StringBuilder text = new StringBuilder();
        for (Throwable item : chain) {
            text.append(item.getClass().getName()).append(' ').append(item.getMessage()).append(' ');
        }
        String all = text.toString().toLowerCase(Locale.ROOT);

        if (hasType(chain, OutOfMemoryError.class)) {
            return "نفدت ذاكرة التطبيق. أكثر المشتبه بهم: معالجة إزالة الموسيقى (نموذج ONNX) أو تحميل صور/ملفات كبيرة. "
                    + "جرّب إيقاف «بدون موسيقى»؛ إن اختفى الخطأ فالسبب هو استهلاك الذاكرة.";
        }
        if (hasType(chain, StackOverflowError.class)) {
            return "دالة تستدعي نفسها بلا نهاية (recursion). افتح «مكان الخطأ في كودك» وابحث عن الاستدعاء المتكرر.";
        }
        if (hasType(chain, UnsatisfiedLinkError.class)) {
            return "مكتبة native (‎.so) مفقودة أو لا تطابق معمارية الجهاز. معماريات جهازك: "
                    + Arrays.toString(Build.SUPPORTED_ABIS)
                    + ". المضمّنة في التطبيق حسب abiFilters: arm64-v8a, armeabi-v7a.";
        }
        if (hasType(chain, NoSuchMethodError.class) || hasType(chain, NoSuchFieldError.class)
                || hasType(chain, AbstractMethodError.class)
                || hasType(chain, IncompatibleClassChangeError.class)) {
            return "الكود استدعى دالة غير موجودة في هذا الجهاز أو في إصدار المكتبة. أسباب شائعة: "
                    + "(1) ناقص coreLibraryDesugaring لمكتبة تحتاج Java 11+، "
                    + "(2) تعارض إصدارات بين المكتبات (NewPipeExtractor / Media3 / OkHttp / ONNX).";
        }
        if (hasType(chain, ExceptionInInitializerError.class)) {
            return "فشل تهيئة static لكلاس. السبب الحقيقي في أول «Caused by» داخل الـ stack.";
        }
        if (hasType(chain, NoClassDefFoundError.class) || all.contains("classnotfoundexception")) {
            return "كلاس مفقود وقت التشغيل: مكتبة ناقصة في dependencies أو حذفها R8/ProGuard، "
                    + "أو فشل تهيئة سابق لنفس الكلاس. ابحث عن أول «Caused by».";
        }
        if (all.contains("inflateexception") || all.contains("resources$notfoundexception")
                || all.contains("you need to use a theme")) {
            return "مشكلة في ملف الواجهة (layout/style): غالبًا attr أو ثيم غير متوافق "
                    + "(مكوّنات Material3 تحتاج ثيمًا من Theme.Material3/MaterialComponents) أو مورد محذوف. اقرأ أول «Caused by».";
        }
        if (all.contains("networkonmainthreadexception")) {
            return "طلب شبكة نُفّذ على الخيط الرئيسي. انقله إلى خيط خلفي (Executor).";
        }
        if (all.contains("activitynotfoundexception")) {
            return "لا يوجد نشاط يستقبل هذا الـ Intent أو أن الشاشة غير معلنة في AndroidManifest.xml.";
        }
        if (all.contains("ai.onnxruntime") || all.contains("ortexception")) {
            return "خطأ في محرك ONNX (إزالة الموسيقى): النموذج غير مكتمل/تالف أو بيانات الإدخال غير مطابقة. "
                    + "احذف ملفات النموذج المنزّلة ودعه يُنزَّل من جديد.";
        }
        if (all.contains("recaptcha") || all.contains("contentnotavailable")
                || all.contains("org.schabi.newpipe") || all.contains("parsingexception")) {
            return "خطأ استخراج من يوتيوب: يوتيوب رفض الطلب أو غيّر شكل الصفحة. الحل المعتاد ترقية "
                    + "NewPipeExtractor لآخر إصدار.";
        }
        if (all.contains("unknownhostexception") || all.contains("sockettimeoutexception")
                || all.contains("connectexception") || all.contains("sslexception")
                || all.contains("sslhandshakeexception")) {
            return "مشكلة اتصال بالشبكة (لا إنترنت/DNS/مهلة/شهادة). تأكد من الاتصال وجرّب مرة أخرى.";
        }
        if (all.contains("securityexception") || all.contains("permission denied")
                || all.contains("eacces")) {
            return "نقص صلاحية (Permission). تأكد من الصلاحيات في AndroidManifest.xml ومن منحها للتطبيق.";
        }
        if (all.contains("filenotfoundexception") || all.contains("enospc")
                || all.contains("no space left")) {
            return "مشكلة ملفات/تخزين: ملف غير موجود أو مساحة غير كافية.";
        }
        if (all.contains("nullpointerexception")) {
            return "استُخدمت قيمة null دون فحص. السطر في «مكان الخطأ في كودك» هو أول مكان للبحث.";
        }
        if (all.contains("classcastexception")) {
            return "تحويل نوع (cast) غير صحيح، غالبًا findViewById يعيد نوع view مختلف عن المتوقع.";
        }
        if (all.contains("indexoutofboundsexception") || all.contains("concurrentmodificationexception")) {
            return "مشكلة في قائمة: فهرس خارج الحدود أو تعديلها أثناء المرور عليها من خيطين.";
        }
        if (all.contains("illegalstateexception") || all.contains("illegalargumentexception")) {
            return "استدعاء بحالة أو قيمة غير مسموحة. اقرأ نص الرسالة في العنوان، فهي تشرح غالبًا المطلوب.";
        }
        return "لا يوجد تشخيص جاهز لهذا النوع. أرسل التقرير كاملًا (المشاركة أو الملف) ليُحلَّل.";
    }

    // ------------------------------------------------------------------ بناء التقرير
    private static String stackTraceOf(Throwable error) {
        StringWriter writer = new StringWriter();
        PrintWriter printer = new PrintWriter(writer);
        error.printStackTrace(printer);
        printer.flush();
        return writer.toString();
    }

    private static String summarySection(Info info, Throwable error) {
        StringBuilder sb = new StringBuilder();
        sb.append("## الملخص\n");
        sb.append("الحالة: ").append(info.fatal ? "انهيار أغلق التطبيق" : "خطأ ممسوك (التطبيق ما زال يعمل)").append('\n');
        sb.append("نوع الخطأ: ").append(info.kind).append('\n');
        sb.append("الاستثناء: ").append(info.title).append('\n');
        sb.append("مكان الخطأ في كودك: ").append(info.location).append('\n');
        sb.append("أصل الخطأ (Root cause): ").append(info.rootCause).append('\n');
        if (!info.where.isEmpty()) {
            sb.append("مكان الالتقاط: ").append(info.where).append('\n');
        }
        sb.append("الخيط: ").append(info.thread).append('\n');
        sb.append("الشاشة الحالية: ").append(info.screen).append('\n');
        sb.append("الوقت: ").append(info.time).append('\n');
        List<Throwable> chain = chain(error);
        if (chain.size() > 1) {
            sb.append("سلسلة الأسباب: ");
            for (int index = 0; index < chain.size(); index++) {
                sb.append(chain.get(index).getClass().getSimpleName());
                if (index < chain.size() - 1) {
                    sb.append(" ← ");
                }
            }
            sb.append('\n');
        }
        sb.append("التشخيص المقترح: ").append(info.hint).append("\n\n");
        return sb.toString();
    }

    private static String minimalReport(Info info, Throwable error) {
        return summarySection(info, error) + "## Stack trace\n" + stackTraceOf(error);
    }

    private static String buildReport(Context context, Info info, Throwable error, Thread thread,
            String logcat) {
        StringBuilder sb = new StringBuilder(32 * 1024);
        sb.append(summarySection(info, error));
        appendEnvironment(sb, context);
        sb.append("## آخر الأحداث قبل الخطأ\n");
        synchronized (BREADCRUMBS) {
            if (BREADCRUMBS.isEmpty()) {
                sb.append("(لا أحداث)\n");
            }
            for (String line : BREADCRUMBS) {
                sb.append(line).append('\n');
            }
        }
        sb.append('\n');
        sb.append("## Stack trace\n").append(stackTraceOf(error)).append('\n');

        Thread mainThread = Looper.getMainLooper() == null ? null : Looper.getMainLooper().getThread();
        if (mainThread != null && thread != mainThread) {
            StackTraceElement[] mainTrace = mainThread.getStackTrace();
            sb.append("## حالة الخيط الرئيسي وقت الخطأ (للمرجع)\n");
            for (int index = 0; index < Math.min(mainTrace.length, 25); index++) {
                sb.append("\tat ").append(mainTrace[index]).append('\n');
            }
            sb.append('\n');
        }
        sb.append("## Logcat (آخر ").append(LOGCAT_LINES).append(" سطر من سجل التطبيق)\n");
        sb.append(logcat == null || logcat.isEmpty() ? "(تعذّر قراءة logcat)\n" : logcat);
        return sb.toString();
    }

    private static void appendEnvironment(StringBuilder sb, Context context) {
        sb.append("## التطبيق\n");
        try {
            PackageInfo packageInfo = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            @SuppressWarnings("deprecation")
            int versionCode = packageInfo.versionCode;
            sb.append("الحزمة: ").append(context.getPackageName()).append('\n');
            sb.append("الإصدار: ").append(packageInfo.versionName).append(" (").append(versionCode).append(")\n");
            sb.append("targetSdk: ").append(context.getApplicationInfo().targetSdkVersion).append('\n');
        } catch (Throwable ignored) {
            sb.append("الحزمة: ").append(context.getPackageName()).append('\n');
        }
        try {
            long uptime = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime();
            sb.append("مدة تشغيل العملية قبل الخطأ: ").append(uptime / 1000).append(" ثانية\n");
        } catch (Throwable ignored) {
            // غير متاح
        }
        sb.append('\n');

        sb.append("## الجهاز\n");
        sb.append("الجهاز: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" (").append(Build.DEVICE).append(")\n");
        sb.append("أندرويد: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("تحديث الأمان: ").append(Build.VERSION.SECURITY_PATCH).append('\n');
        sb.append("المعماريات (ABIs): ").append(Arrays.toString(Build.SUPPORTED_ABIS)).append('\n');
        try {
            ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
            manager.getMemoryInfo(memory);
            sb.append("ذاكرة النظام المتاحة: ").append(memory.availMem / MB).append(" / ")
                    .append(memory.totalMem / MB).append(" MB")
                    .append(memory.lowMemory ? " (ذاكرة منخفضة!)" : "").append('\n');
            sb.append("حدّ الـ heap للتطبيق: ").append(manager.getMemoryClass()).append(" MB (large: ")
                    .append(manager.getLargeMemoryClass()).append(" MB)\n");
            sb.append("جهاز ذاكرة منخفضة: ").append(manager.isLowRamDevice()).append('\n');
        } catch (Throwable ignored) {
            // غير متاح
        }
        Runtime runtime = Runtime.getRuntime();
        sb.append("Java heap: مستخدم ").append((runtime.totalMemory() - runtime.freeMemory()) / MB)
                .append(" MB من الحد الأقصى ").append(runtime.maxMemory() / MB).append(" MB\n");
        try {
            sb.append("المساحة الحرة للتطبيق: ").append(context.getFilesDir().getUsableSpace() / MB).append(" MB\n");
        } catch (Throwable ignored) {
            // غير متاح
        }
        try {
            DisplayMetrics metrics = context.getResources().getDisplayMetrics();
            sb.append("الشاشة: ").append(metrics.widthPixels).append('x').append(metrics.heightPixels)
                    .append(" @").append(metrics.density).append("x\n");
        } catch (Throwable ignored) {
            // غير متاح
        }
        sb.append("اللغة: ").append(Locale.getDefault()).append('\n');
        try {
            ConnectivityManager connectivity =
                    (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            @SuppressWarnings("deprecation")
            NetworkInfo network = connectivity == null ? null : connectivity.getActiveNetworkInfo();
            sb.append("الشبكة: ").append(network == null ? "لا اتصال"
                    : network.getTypeName() + (network.isConnected() ? " (متصل)" : " (غير متصل)")).append('\n');
        } catch (Throwable ignored) {
            // الصلاحية أو الخدمة غير متاحة
        }
        sb.append('\n');
    }

    private static final long MB = 1024L * 1024L;

    private static String captureLogcat() {
        final StringBuilder output = new StringBuilder();
        final java.lang.Process[] holder = new java.lang.Process[1];
        Thread reader = new Thread(() -> {
            try {
                java.lang.Process process = new ProcessBuilder("logcat", "-d", "-t",
                        String.valueOf(LOGCAT_LINES), "-v", "threadtime").redirectErrorStream(true).start();
                holder[0] = process;
                try (BufferedReader in = new BufferedReader(
                        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = in.readLine()) != null) {
                        synchronized (output) {
                            if (output.length() < 120_000) {
                                output.append(line).append('\n');
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
                // نكتفي بما قُرئ
            }
        }, "crash-logcat");
        reader.setDaemon(true);
        reader.start();
        try {
            reader.join(2000);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        if (holder[0] != null) {
            holder[0].destroy();
        }
        synchronized (output) {
            return output.toString();
        }
    }

    // ------------------------------------------------------------------ رصد الإنهاء في التشغيل السابق
    @TargetApi(30)
    private static void scanPreviousExit() {
        try {
            Context context = app;
            ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            List<ApplicationExitInfo> list =
                    manager.getHistoricalProcessExitReasons(context.getPackageName(), 0, 6);
            if (list == null || list.isEmpty()) {
                return;
            }
            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            long lastSeen = prefs.getLong("last_exit_ts", 0);
            long newest = lastSeen;
            long oldestAllowed = System.currentTimeMillis() - 3L * 24 * 3600 * 1000;
            long marker = readLong(new File(reportsDir(context), MARKER_FILE));
            int created = 0;
            File newestReport = null;
            for (ApplicationExitInfo exit : list) {
                long timestamp = exit.getTimestamp();
                if (timestamp <= lastSeen || timestamp < oldestAllowed) {
                    continue;
                }
                newest = Math.max(newest, timestamp);
                if (!context.getPackageName().equals(exit.getProcessName()) || created >= 2
                        || !isInteresting(exit, marker)) {
                    continue;
                }
                File report = writeExitReport(context, exit);
                if (report != null) {
                    created++;
                    if (newestReport == null) {
                        newestReport = report;
                    }
                }
            }
            prefs.edit().putLong("last_exit_ts", newest).apply();
            if (newestReport != null) {
                writeText(new File(reportsDir(context), PENDING_FILE), newestReport.getAbsolutePath());
                new Handler(Looper.getMainLooper()).post(() -> {
                    Activity top = topActivity.get();
                    if (top != null) {
                        maybeShowPending(top);
                    }
                });
            }
        } catch (Throwable error) {
            Log.w(TAG, "Could not scan previous process exits", error);
        }
    }

    @TargetApi(30)
    private static boolean isInteresting(ApplicationExitInfo exit, long fatalMarker) {
        int reason = exit.getReason();
        if (reason == ApplicationExitInfo.REASON_CRASH_NATIVE
                || reason == ApplicationExitInfo.REASON_ANR
                || reason == ApplicationExitInfo.REASON_INITIALIZATION_FAILURE
                || reason == ApplicationExitInfo.REASON_LOW_MEMORY
                || reason == ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE
                || reason == ApplicationExitInfo.REASON_CRASH) {
            return true;
        }
        if (reason == ApplicationExitInfo.REASON_SIGNALED) {
            // قتلُ عملية كانت ظاهرة للمستخدم، ولم يكن بسبب معالجنا نحن
            boolean foreground = exit.getImportance() <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE;
            boolean ours = Math.abs(exit.getTimestamp() - fatalMarker) < 20_000;
            return foreground && !ours;
        }
        return false;
    }

    @TargetApi(30)
    private static String reasonName(int reason) {
        if (reason == ApplicationExitInfo.REASON_CRASH_NATIVE) {
            return "CRASH_NATIVE (انهيار في كود C/C++)";
        } else if (reason == ApplicationExitInfo.REASON_CRASH) {
            return "CRASH (استثناء Java وصل للنظام)";
        } else if (reason == ApplicationExitInfo.REASON_ANR) {
            return "ANR (التطبيق لا يستجيب)";
        } else if (reason == ApplicationExitInfo.REASON_INITIALIZATION_FAILURE) {
            return "INITIALIZATION_FAILURE (فشل بدء العملية)";
        } else if (reason == ApplicationExitInfo.REASON_LOW_MEMORY) {
            return "LOW_MEMORY (قتل بسبب نقص ذاكرة النظام)";
        } else if (reason == ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE) {
            return "EXCESSIVE_RESOURCE_USAGE (استهلاك مفرط للموارد)";
        } else if (reason == ApplicationExitInfo.REASON_SIGNALED) {
            return "SIGNALED (قُتلت العملية بإشارة من النظام)";
        }
        return "reason=" + reason;
    }

    @TargetApi(30)
    private static File writeExitReport(Context context, ApplicationExitInfo exit) {
        try {
            int reason = exit.getReason();
            long timestamp = exit.getTimestamp();
            File dir = reportsDir(context);
            dir.mkdirs();
            File txt = newReportFile(dir, "exit", timestamp);

            String traceText = readExitTrace(exit);
            String library = reason == ApplicationExitInfo.REASON_CRASH_NATIVE ? guessLibrary(traceText) : "";

            Info info = new Info();
            info.fatal = true;
            info.timeMs = timestamp;
            info.time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(timestamp));
            info.screen = "(غير معروفة: الخطأ حدث في التشغيل السابق)";
            info.thread = "(غير معروف)";
            info.title = "إنهاء غير متوقع للعملية: " + reasonName(reason);
            info.kind = reason == ApplicationExitInfo.REASON_CRASH_NATIVE ? "انهيار أصلي (Native crash)"
                    : reason == ApplicationExitInfo.REASON_ANR ? "عدم استجابة (ANR)"
                    : "إنهاء من النظام";
            info.location = library.isEmpty()
                    ? "لا يوجد stack Java: الإنهاء حدث خارج كود Java. راجع النصوص المستخرجة أدناه."
                    : "المكتبة المرجّحة (تقدير من النص الخام): " + library;
            info.rootCause = "وصف النظام: " + exit.getDescription();
            info.hint = exitHint(reason, library);

            StringBuilder sb = new StringBuilder();
            sb.append("## الملخص\n");
            sb.append("الحالة: العملية انتهت في تشغيل سابق (اكتُشف عند بدء هذا التشغيل)\n");
            sb.append("نوع الخطأ: ").append(info.kind).append('\n');
            sb.append("السبب: ").append(reasonName(reason)).append('\n');
            sb.append("وصف النظام: ").append(exit.getDescription()).append('\n');
            sb.append("المكان: ").append(info.location).append('\n');
            sb.append("الوقت: ").append(info.time).append('\n');
            sb.append("التشخيص المقترح: ").append(info.hint).append("\n\n");
            sb.append("## تفاصيل الإنهاء\n");
            sb.append("status: ").append(exit.getStatus()).append('\n');
            sb.append("importance: ").append(exit.getImportance()).append('\n');
            sb.append("pss: ").append(exit.getPss()).append(" KB\n");
            sb.append("rss: ").append(exit.getRss()).append(" KB\n\n");
            appendEnvironment(sb, context);
            if (!traceText.isEmpty()) {
                sb.append(reason == ApplicationExitInfo.REASON_ANR
                        ? "## Stack dump لحظة عدم الاستجابة\n"
                        : "## نصوص مستخرجة من تقرير الانهيار الأصلي (tombstone)\n");
                sb.append(traceText).append('\n');
            }
            writeText(txt, sb.toString());
            writeText(infoFile(txt), info.toJson().toString());
            return txt;
        } catch (Throwable error) {
            Log.w(TAG, "Could not write exit report", error);
            return null;
        }
    }

    private static String exitHint(int reason, String library) {
        if (reason == 5 /* CRASH_NATIVE */) {
            String lower = library.toLowerCase(Locale.ROOT);
            String extra = lower.contains("onnx")
                    ? " المكتبة المرجّحة هي ONNX Runtime (إزالة الموسيقى): جرّب تعطيل «بدون موسيقى»، وتأكد أن النموذج المنزّل كامل."
                    : "";
            return "انهيار في كود native (C/C++) لا يمكن التقاطه من Java، وغالبًا سببه مكتبة ONNX Runtime أو "
                    + "مكتبة Mahjoob أو الوسائط. الأسباب الشائعة: نموذج تالف، نقص ذاكرة، أو بيانات غير مطابقة." + extra;
        } else if (reason == 6 /* ANR */) {
            return "التطبيق لم يستجب: عمل ثقيل على الخيط الرئيسي (شبكة/ملفات/معالجة صوت). راجع Stack dump أدناه "
                    + "وابحث عن خيط main.";
        } else if (reason == 7 /* INITIALIZATION_FAILURE */) {
            return "فشل بدء العملية: مشكلة في Application.onCreate أو ContentProvider أو تحميل مكتبة native عند البدء.";
        } else if (reason == 3 /* LOW_MEMORY */) {
            return "قتل النظام التطبيق لنقص الذاكرة. قلّل استهلاك الذاكرة (نموذج ONNX، الصور).";
        } else if (reason == 4 /* EXCESSIVE_RESOURCE_USAGE */) {
            return "قتل النظام التطبيق لاستهلاكه موارد مفرطة (معالج/ذاكرة).";
        }
        return "قتل النظام العملية وهي ظاهرة للمستخدم. الأسباب المرجّحة: نفاد الذاكرة أو انهيار native. "
                + "راجع «تفاصيل الإنهاء» وقيم pss/rss.";
    }

    @TargetApi(30)
    private static String readExitTrace(ApplicationExitInfo exit) {
        try (InputStream in = exit.getTraceInputStream()) {
            if (in == null) {
                return "";
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int total = 0;
            int read;
            while ((read = in.read(buffer)) > 0 && total < 400_000) {
                bytes.write(buffer, 0, read);
                total += read;
            }
            byte[] data = bytes.toByteArray();
            if (exit.getReason() == ApplicationExitInfo.REASON_ANR) {
                String text = new String(data, StandardCharsets.UTF_8);
                String[] lines = text.split("\n");
                StringBuilder sb = new StringBuilder();
                for (int index = 0; index < Math.min(lines.length, 400); index++) {
                    sb.append(lines[index]).append('\n');
                }
                return sb.toString();
            }
            return printableStrings(data);
        } catch (Throwable error) {
            return "";
        }
    }

    /** تقرير native بصيغة protobuf: نستخرج منه النصوص المقروءة (أسماء المكتبات والدوال). */
    private static String printableStrings(byte[] data) {
        StringBuilder sb = new StringBuilder();
        StringBuilder run = new StringBuilder();
        int lines = 0;
        String previous = "";
        for (int index = 0; index <= data.length && lines < 250; index++) {
            int value = index < data.length ? data[index] & 0xFF : 0;
            if (value >= 0x20 && value <= 0x7E) {
                run.append((char) value);
            } else {
                if (run.length() >= 6) {
                    String text = run.toString();
                    if (!text.equals(previous)) {
                        sb.append(text).append('\n');
                        lines++;
                        previous = text;
                    }
                }
                run.setLength(0);
            }
        }
        return sb.toString();
    }

    private static String guessLibrary(String strings) {
        Matcher matcher = Pattern.compile("([A-Za-z0-9_.+-]+\\.so)").matcher(strings);
        List<String> ignore = Arrays.asList("libc.so", "libm.so", "libdl.so", "libart.so", "libbase.so",
                "liblog.so", "libc++.so", "libandroid_runtime.so", "libutils.so", "libcutils.so");
        while (matcher.find()) {
            String name = matcher.group(1);
            String simple = name.substring(name.lastIndexOf('/') + 1);
            if (!ignore.contains(simple)) {
                return simple;
            }
        }
        return "";
    }

    // ------------------------------------------------------------------ الإدارة والملفات
    private static void maybeShowPending(Activity activity) {
        try {
            File pending = new File(reportsDir(activity), PENDING_FILE);
            if (!pending.exists()) {
                return;
            }
            String path = readText(pending).trim();
            pending.delete();
            File report = new File(path);
            if (path.isEmpty() || !report.exists()) {
                return;
            }
            activity.startActivity(new Intent(activity, CrashActivity.class)
                    .putExtra(EXTRA_REPORT_PATH, report.getAbsolutePath())
                    .putExtra(EXTRA_AFTER_CRASH, true));
        } catch (Throwable error) {
            Log.w(TAG, "Could not show pending report", error);
        }
    }

    static void clearPending(Context context) {
        try {
            new File(reportsDir(context), PENDING_FILE).delete();
        } catch (Throwable ignored) {
            // لا شيء
        }
    }

    public static File reportsDir(Context context) {
        return new File(context.getFilesDir(), DIR_NAME);
    }

    private static File newReportFile(File dir, String prefix, long timeMs) {
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(new Date(timeMs));
        return new File(dir, prefix + "-" + stamp + ".txt");
    }

    private static File infoFile(File txt) {
        String name = txt.getName();
        return new File(txt.getParentFile(), name.substring(0, name.length() - 4) + ".json");
    }

    /** كل التقارير من الأحدث إلى الأقدم. */
    public static List<File> listReports(Context context) {
        File[] files = reportsDir(context).listFiles((directory, name) -> name.endsWith(".txt")
                && (name.startsWith("crash-") || name.startsWith("handled-")
                    || name.startsWith("exit-") || name.startsWith("diagnostic-")));
        List<File> list = new ArrayList<>();
        if (files != null) {
            Collections.addAll(list, files);
        }
        Collections.sort(list, (first, second) -> stampOf(second).compareTo(stampOf(first)));
        return list;
    }

    private static String stampOf(File file) {
        String name = file.getName();
        return name.substring(name.indexOf('-') + 1);
    }

    public static Info readInfo(File txt) {
        try {
            File json = infoFile(txt);
            if (json.exists()) {
                return Info.fromJson(new JSONObject(readText(json)));
            }
        } catch (Throwable ignored) {
            // نعرض النص فقط
        }
        return null;
    }

    public static String readText(File file) throws IOException {
        try (FileInputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0 && bytes.size() < 2_000_000) {
                bytes.write(buffer, 0, read);
            }
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static long readLong(File file) {
        try {
            return Long.parseLong(readText(file).trim());
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static void writeText(File file, String text) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file, false)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
    }

    public static void delete(File txt) {
        txt.delete();
        infoFile(txt).delete();
    }

    public static void deleteAll(Context context) {
        for (File file : listReports(context)) {
            delete(file);
        }
    }

    private static void trim(File dir) {
        File[] files = dir.listFiles((directory, name) -> name.endsWith(".txt")
                && !name.equals(PENDING_FILE) && !name.equals(MARKER_FILE));
        if (files == null || files.length <= MAX_REPORTS) {
            return;
        }
        List<File> list = new ArrayList<>(Arrays.asList(files));
        Collections.sort(list, (first, second) -> stampOf(second).compareTo(stampOf(first)));
        for (int index = MAX_REPORTS; index < list.size(); index++) {
            delete(list.get(index));
        }
    }
}
