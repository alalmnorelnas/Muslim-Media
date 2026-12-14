package com.MuslimMedia.ans;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.widget.Toast;

import com.MuslimMedia.ans.ui.ThemeManager;

/**
 * اسم قديم محفوظ للتوافق: كل الشاشات كانت تستدعيه لتطبيق خط "أميري".
 * الآن يمرّر الطلب إلى {@link ThemeManager} فيُطبَّق الخط والثيم الذي اختاره المستخدم.
 */
public final class AmiriFont {
	private AmiriFont() {
	}

	public static void applyToActivity(Activity activity) {
		ThemeManager.get(activity).applyFonts(activity.findViewById(android.R.id.content));
	}

	public static void applyToDialog(AlertDialog dialog) {
		ThemeManager.get(dialog.getContext()).styleDialog(dialog);
	}

	public static Toast makeText(Context context, CharSequence message, int duration) {
		Toast toast = Toast.makeText(context, message, duration);
		styleToast(context, toast);
		return toast;
	}

	public static Toast makeText(Context context, int messageResource, int duration) {
		Toast toast = Toast.makeText(context, messageResource, duration);
		styleToast(context, toast);
		return toast;
	}

	private static void styleToast(Context context, Toast toast) {
		View toastView = toast.getView();
		if (toastView != null) {
			ThemeManager.get(context).styleToast(toastView);
		}
	}
}
