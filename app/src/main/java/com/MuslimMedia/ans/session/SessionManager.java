package com.MuslimMedia.ans.session;

import android.content.SharedPreferences;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

public final class SessionManager {
	public static final String KEY_SESSION_START_MS = "session_start_ms";
	public static final String KEY_SESSION_LIMIT_MINUTES = "hali";
	public static final String KEY_SESSION_COUNT = "olpo";
	public static final String KEY_SESSION_LIMIT_COUNT = "glsa";
	public static final String KEY_DAILY_RESET_MS = "daily_reset_ms";
	public static final String KEY_DAILY_RESET_DATE = "daily_reset_date";
	public static final String KEY_SESSION_COUNT_MARKER = "session_count_marker_ms";
	public static final String KEY_SESSIONS_ENABLED = "sessions_enabled";
	public static final String KEY_SESSION_VALUES_LOCKED = "session_values_locked";

	private final SharedPreferences preferences;
	private final Object lock = new Object();

	public SessionManager(SharedPreferences preferences) {
		this.preferences = preferences;
	}

	public void ensureInitialized() {
		synchronized (lock) {
			ensureDailyResetLocked();
			if (!preferences.contains(KEY_SESSION_START_MS)
					|| preferences.getLong(KEY_SESSION_START_MS, 0L) <= 0L) {
				preferences.edit()
						.putLong(KEY_SESSION_START_MS, System.currentTimeMillis())
						.apply();
			}
		}
	}

	public void startNewSession() {
		synchronized (lock) {
			ensureDailyResetLocked();
			preferences.edit()
					.putLong(KEY_SESSION_START_MS, System.currentTimeMillis())
					.putLong(KEY_SESSION_COUNT_MARKER, 0L)
					.apply();
		}
	}

	public int sessionLimitMinutes() {
		return parsePositiveInt(preferences.getString(KEY_SESSION_LIMIT_MINUTES, "5"), 5);
	}

	public int sessionCountLimit() {
		return parsePositiveInt(preferences.getString(KEY_SESSION_LIMIT_COUNT, "2"), 2);
	}

	public boolean sessionsEnabled() {
		return preferences.getBoolean(KEY_SESSIONS_ENABLED, true);
	}

	public void setSessionsEnabled(boolean enabled) {
		synchronized (lock) {
			preferences.edit()
					.putBoolean(KEY_SESSIONS_ENABLED, enabled)
					.apply();
			if (enabled) startNewSession();
		}
	}

	public boolean sessionValuesLocked() {
		return preferences.getBoolean(KEY_SESSION_VALUES_LOCKED, false);
	}

	public void setSessionLimitMinutes(int minutes) {
		synchronized (lock) {
			if (sessionValuesLocked()) return;
			int value = Math.max(1, minutes);
			preferences.edit()
					.putString(KEY_SESSION_LIMIT_MINUTES, String.valueOf(value))
					.putBoolean(KEY_SESSION_VALUES_LOCKED, true)
					.putLong(KEY_SESSION_START_MS, System.currentTimeMillis())
					.putLong(KEY_SESSION_COUNT_MARKER, 0L)
					.apply();
		}
	}

	public void setSessionCountLimit(int count) {
		synchronized (lock) {
			if (sessionValuesLocked()) return;
			int value = Math.max(1, count);
			preferences.edit()
					.putString(KEY_SESSION_LIMIT_COUNT, String.valueOf(value))
					.putBoolean(KEY_SESSION_VALUES_LOCKED, true)
					.apply();
		}
	}

	public boolean setSessionLimitMinutesOnce(int minutes) {
		if (sessionValuesLocked()) return false;
		setSessionLimitMinutes(minutes);
		return true;
	}

	public boolean setSessionCountLimitOnce(int count) {
		if (sessionValuesLocked()) return false;
		setSessionCountLimit(count);
		return true;
	}

	public int currentSessionCount() {
		return parsePositiveInt(preferences.getString(KEY_SESSION_COUNT, "1"), 1);
	}

	public long elapsedMinutes() {
		ensureInitialized();
		long start = preferences.getLong(KEY_SESSION_START_MS, System.currentTimeMillis());
		long elapsed = System.currentTimeMillis() - start;
		if (elapsed < 0L) elapsed = 0L;
		return elapsed / 60000L;
	}

	public long remainingMinutes() {
		long remaining = sessionLimitMinutes() - elapsedMinutes();
		return Math.max(0L, remaining);
	}

	public boolean isSessionExpired() {
		if (!sessionsEnabled()) return false;
		return elapsedMinutes() >= sessionLimitMinutes();
	}

	public boolean areDailySessionsExpired() {
		if (!sessionsEnabled()) return false;
		ensureDailyResetLocked();
		return currentSessionCount() > sessionCountLimit();
	}

	public void incrementSessionCountIfNeeded() {
		synchronized (lock) {
			ensureDailyResetLocked();
			long sessionStart = preferences.getLong(KEY_SESSION_START_MS, 0L);
			long marker = preferences.getLong(KEY_SESSION_COUNT_MARKER, 0L);
			if (sessionStart <= 0L || marker == sessionStart) return;
			String raw = preferences.getString("timtom", "0");
			int count = parsePositiveInt(raw, 0);
			count++;
			preferences.edit()
					.putString("timtom", String.valueOf(count))
					.putString(KEY_SESSION_COUNT, String.valueOf(count))
					.putLong(KEY_SESSION_COUNT_MARKER, sessionStart)
					.apply();
		}
	}

	public void resetSessionAndDailyCounts() {
		synchronized (lock) {
			String date = todayKey();
			long now = System.currentTimeMillis();
			preferences.edit()
					.putString("timtom", "0")
					.putString(KEY_SESSION_COUNT, "1")
					.putString(KEY_DAILY_RESET_DATE, date)
					.putLong(KEY_DAILY_RESET_MS, now)
					.putLong(KEY_SESSION_START_MS, now)
					.putLong(KEY_SESSION_COUNT_MARKER, 0L)
					.apply();
		}
	}

	public void resetDailyCounterAfter24Hours() {
		synchronized (lock) {
			String date = todayKey();
			String savedDate = preferences.getString(KEY_DAILY_RESET_DATE, "");
			if (!date.equals(savedDate)) {
				preferences.edit()
						.putString(KEY_DAILY_RESET_DATE, date)
						.putString("timtom", "0")
						.putString(KEY_SESSION_COUNT, "1")
						.putLong(KEY_DAILY_RESET_MS, System.currentTimeMillis())
						.putLong(KEY_SESSION_START_MS, System.currentTimeMillis())
						.putLong(KEY_SESSION_COUNT_MARKER, 0L)
						.apply();
			}
		}
	}

	public boolean canResetFor24HourWindow() {
		long resetMs = preferences.getLong(KEY_DAILY_RESET_MS, 0L);
		if (resetMs <= 0L) return true;
		return System.currentTimeMillis() - resetMs >= 24L * 60L * 60L * 1000L;
	}

	public void reset24HourWindowNow() {
		synchronized (lock) {
			long now = System.currentTimeMillis();
			preferences.edit()
					.putString("timtom", "0")
					.putString(KEY_SESSION_COUNT, "1")
					.putString(KEY_DAILY_RESET_DATE, todayKey())
					.putLong(KEY_DAILY_RESET_MS, now)
					.putLong(KEY_SESSION_START_MS, now)
					.putLong(KEY_SESSION_COUNT_MARKER, 0L)
					.putBoolean(KEY_SESSION_VALUES_LOCKED, false)
					.apply();
		}
	}

	public long totalUsedMinutes() {
		long saved = parsePositiveLong(preferences.getString("totaltimeofglsat",
				preferences.getString("totaltimeofglsa", "0")), 0L);
		return saved;
	}

	public void recordElapsedMinutes(long minutes) {
		if (minutes <= 0L) return;
		long saved = totalUsedMinutes();
		preferences.edit()
				.putString("totaltimeofglsat", String.valueOf(saved + minutes))
				.putString("totaltimeofglsa", String.valueOf(saved + minutes))
				.apply();
	}

	private void ensureDailyResetLocked() {
		String date = todayKey();
		String savedDate = preferences.getString(KEY_DAILY_RESET_DATE, "");
		if (savedDate.isEmpty()) {
			preferences.edit()
					.putString(KEY_DAILY_RESET_DATE, date)
					.putLong(KEY_DAILY_RESET_MS, System.currentTimeMillis())
					.apply();
			return;
		}
		if (!date.equals(savedDate)) {
			preferences.edit()
					.putString(KEY_DAILY_RESET_DATE, date)
					.putString("timtom", "0")
					.putString(KEY_SESSION_COUNT, "1")
					.putLong(KEY_DAILY_RESET_MS, System.currentTimeMillis())
					.putLong(KEY_SESSION_START_MS, System.currentTimeMillis())
					.putLong(KEY_SESSION_COUNT_MARKER, 0L)
					.apply();
		}
	}

	private static String todayKey() {
		return new SimpleDateFormat("yyyyMMdd", Locale.US).format(Calendar.getInstance().getTime());
	}

	private static int parsePositiveInt(String value, int fallback) {
		try {
			int number = Integer.parseInt(normalize(value));
			return number >= 0 ? number : fallback;
		} catch (RuntimeException ignored) {
			return fallback;
		}
	}

	private static long parsePositiveLong(String value, long fallback) {
		try {
			long number = Long.parseLong(normalize(value));
			return number >= 0L ? number : fallback;
		} catch (RuntimeException ignored) {
			return fallback;
		}
	}

	private static String normalize(String value) {
		if (value == null) return "";
		return value.trim()
				.replace("٠", "0").replace("١", "1").replace("٢", "2")
				.replace("٣", "3").replace("٤", "4").replace("٥", "5")
				.replace("٦", "6").replace("٧", "7").replace("٨", "8")
				.replace("٩", "9");
	}
}
