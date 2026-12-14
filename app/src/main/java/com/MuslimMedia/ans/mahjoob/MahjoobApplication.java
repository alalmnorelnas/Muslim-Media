package com.MuslimMedia.ans.mahjoob;

import android.app.Application;

import com.MuslimMedia.ans.crash.CrashReporter;
import com.MuslimMedia.ans.ui.ThemeManager;

public final class MahjoobApplication extends Application {
	@Override
	public void onCreate() {
		super.onCreate();
		// المظهر الموحّد: يُطبَّق تلقائيًا على كل شاشة (في كل العمليات)
		ThemeManager.install(this);
		// نظام تقارير الأخطاء لكل التطبيق
		CrashReporter.install(this);
	}

	@Override
	public void onTerminate() {
		MahjoobManager.closeProcessInstance();
		super.onTerminate();
	}
}
