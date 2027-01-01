package com.MuslimMedia.ans.media;

import android.content.Context;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import androidx.annotation.NonNull;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

public final class WebMediaBridge {
	public interface Listener {
		void onMediaStateChanged(WebView view, String title, boolean playing,
				double positionSeconds, double durationSeconds);
	}

	private final Context context;
	private final Listener listener;
	private WebView activeView;
	private boolean playing;
	private String title = "تشغيل الوسائط";
	private double positionSeconds;
	private double durationSeconds;

	public WebMediaBridge(Context context, Listener listener) {
		this.context = context.getApplicationContext();
		this.listener = listener;
	}

	public void install(WebView webView) {
		if (webView == null) return;
		webView.removeJavascriptInterface("MuslimMediaMedia");
		webView.addJavascriptInterface(new JsBridge(webView), "MuslimMediaMedia");
		String script = readScript();
		if (script != null) {
			webView.post(() -> webView.evaluateJavascript(script, null));
		}
	}

	public void toggle() {
		if (activeView != null) {
			activeView.evaluateJavascript(
					"window.__muslimMediaMediaToggle&&window.__muslimMediaMediaToggle()", null);
		}
	}

	public void seekForward() {
		seekBy(15);
	}

	public void seekBack() {
		seekBy(-15);
	}

	public void stop() {
		if (activeView != null) {
			activeView.evaluateJavascript(
					"window.__muslimMediaMediaStop&&window.__muslimMediaMediaStop()", null);
		}
		playing = false;
	}

	public boolean isPlaying() {
		return playing;
	}

	public String title() {
		return title;
	}

	private void seekBy(int seconds) {
		if (activeView == null) return;
		activeView.evaluateJavascript(
				"window.__muslimMediaMediaSeek&&window.__muslimMediaMediaSeek(" + seconds + ")", null);
	}

	private final class JsBridge {
		private final WebView view;
		JsBridge(WebView view) { this.view = view; }

		@JavascriptInterface
		public void state(String titleValue, boolean isPlaying,
				double position, double duration) {
			activeView = view;
			title = titleValue == null || titleValue.trim().isEmpty()
					? "تشغيل الوسائط" : titleValue.trim();
			playing = isPlaying;
			positionSeconds = position;
			durationSeconds = duration;
			if (listener != null) {
				view.post(() -> listener.onMediaStateChanged(view, title, playing,
						positionSeconds, durationSeconds));
			}
		}
	}

	private String readScript() {
		try (InputStream input = context.getAssets().open("media/web_media.js");
				ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			byte[] buffer = new byte[4096];
			int read;
			while ((read = input.read(buffer)) != -1) {
				out.write(buffer, 0, read);
			}
			return new String(out.toByteArray(), "UTF-8");
		} catch (IOException | RuntimeException failure) {
			return null;
		}
	}
}
