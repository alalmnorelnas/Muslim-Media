package com.MuslimMedia.ans;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import com.MuslimMedia.ans.ui.Themed;
import com.MuslimMedia.ans.ui.ThemeManager;
import com.MuslimMedia.ans.ui.WelcomeFlow;

/**
 * نقطة الدخول: شاشة بداية متحركة بهوية التطبيق، وعند أول تشغيل صفحات ترحيب تنتهي باختيار المظهر.
 * (الواجهة كلها مبنية في {@link WelcomeFlow} لتتبع الثيم المختار.)
 */
@androidx.media3.common.util.UnstableApi
public class MainActivity extends AppCompatActivity implements Themed, ThemeManager.Listener {
	private SharedPreferences preferences;
	private WelcomeFlow flow;
	private boolean firstRun;
	private int builtVersion = -1;

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		preferences = getSharedPreferences("svamode", MODE_PRIVATE);
		if (!preferences.contains("mode")) {
			preferences.edit().putString("mode", "night").apply();
		}
		firstRun = !preferences.getBoolean("welcome_complete", false);
		ThemeManager.get(this).addListener(this);

		int startPage = savedInstanceState == null ? 0 : savedInstanceState.getInt("page", 0);
		buildFlow(startPage, savedInstanceState != null);

		getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
			@Override
			public void handleOnBackPressed() {
				if (flow == null || !flow.onBack()) {
					finish();
				}
			}
		});
	}

	private void buildFlow(int page, boolean skipSplash) {
		if (flow != null) {
			flow.release();
		}
		flow = new WelcomeFlow(this, firstRun, page, skipSplash, this::openBrowser);
		setContentView(flow.root());
		builtVersion = ThemeManager.get(this).version();
		flow.onStart();
	}

	private void openBrowser() {
		if (firstRun) {
			preferences.edit().putBoolean("welcome_complete", true).apply();
		}
		startActivity(new Intent(this, SocialMediaActivity.class));
		finish();
	}

	@Override
	protected void onStart() {
		super.onStart();
		if (flow != null) {
			flow.onStart();
		}
	}

	@Override
	protected void onStop() {
		if (flow != null) {
			flow.onStop();
		}
		super.onStop();
	}

	@Override
	protected void onSaveInstanceState(Bundle outState) {
		super.onSaveInstanceState(outState);
		if (flow != null) {
			outState.putInt("page", flow.page());
		}
	}

	@Override
	protected void onDestroy() {
		ThemeManager.get(this).removeListener(this);
		if (flow != null) {
			flow.release();
		}
		super.onDestroy();
	}

	@Override
	public boolean handleThemeChange() {
		if (builtVersion != ThemeManager.get(this).version()) {
			buildFlow(flow == null ? 0 : flow.page(), true);
		}
		return true;
	}

	@Override
	public void onThemeChanged() {
		if (isFinishing() || isDestroyed() || flow == null) {
			return;
		}
		final int page = flow.page();
		ThemeManager.crossfade(this, () -> buildFlow(page, true));
	}
}
