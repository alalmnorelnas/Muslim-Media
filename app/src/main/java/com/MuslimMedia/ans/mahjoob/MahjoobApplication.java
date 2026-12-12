package com.MuslimMedia.ans.mahjoob;

import android.app.Application;

import com.MuslimMedia.ans.crash.CrashReporter;

public final class MahjoobApplication extends Application {
	@Override
	public void onCreate() {
		super.onCreate();
		// نظام تقارير الأخطاء لكل التطبيق (يلتقط أي انهيار في أي شاشة)
		CrashReporter.install(this);
	}

	@Override
	public void onTerminate() {
		MahjoobManager.closeProcessInstance();
		super.onTerminate();
	}
}
