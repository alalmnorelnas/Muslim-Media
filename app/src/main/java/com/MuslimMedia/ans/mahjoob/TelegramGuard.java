package com.MuslimMedia.ans.mahjoob;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.widget.Toast;

import com.MuslimMedia.ans.R;
import com.MuslimMedia.ans.BuildConfig;
import com.MuslimMedia.ans.crash.CrashReporter;
import com.MuslimMedia.ans.crash.CrashActivity;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebMessageCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.GeneralSecurityException;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import okhttp3.FormBody;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public final class TelegramGuard {
	public interface Listener {
		void onGateBlocked(String message);
		void onGateAllowed();
	}

	private static final String PREFS = "telegram_guard";
	private static final String KEY_GENDER = "identity";
	private static final String KEY_CONSENT = "ai_disclosure_accepted";
	private static final String KEYSTORE_ALIAS = "muslim_media_telegram_auth";
	private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
	private static final Gson GSON = new Gson();

	private final Context context;
	private final WebView telegramWebView;
	private final SharedPreferences preferences;
	private final Listener listener;
	private final Handler mainHandler = new Handler(Looper.getMainLooper());
	private final ExecutorService executor = Executors.newSingleThreadExecutor();
	private final OkHttpClient client = new OkHttpClient.Builder()
			.connectTimeout(10, TimeUnit.SECONDS)
			.readTimeout(20, TimeUnit.SECONDS)
			.callTimeout(25, TimeUnit.SECONDS)
			.build();
	private final Object tokenLock = new Object();
	private volatile boolean bridgeAvailable;
	private volatile long lastBlankDiagnosticAt;
	private volatile int blankRecoveryAttempt;
	private volatile long lastRecoveryActionAt;
	private volatile String lastModerationStage = "idle";
	private boolean recoveryProbeScheduled;
	private Runnable recoveryProbeRetry;

	public TelegramGuard(Context context, WebView telegramWebView, Listener listener) {
		this.context = context.getApplicationContext();
		this.telegramWebView = telegramWebView;
		this.listener = listener;
		this.preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
	}

	public boolean installBridge() {
		if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
			return false;
		}
		WebViewCompat.addWebMessageListener(telegramWebView, "MuslimTelegramGateNative",
				Collections.singleton("https://web.telegram.org"),
				(view, message, sourceOrigin, isMainFrame, replyProxy) -> {
					if (!isMainFrame || !isTrustedOrigin(sourceOrigin)) {
						return;
					}
					handleMessage(message, replyProxy);
				});
		bridgeAvailable = true;
		return true;
	}

	private static boolean isTrustedOrigin(Uri origin) {
		return origin != null && "https".equalsIgnoreCase(origin.getScheme())
				&& "web.telegram.org".equalsIgnoreCase(origin.getHost())
				&& (origin.getPort() == -1 || origin.getPort() == 443);
	}

	public boolean isBridgeAvailable() {
		return bridgeAvailable;
	}

	public boolean hasConsent() {
		return preferences.getBoolean(KEY_CONSENT, false);
	}

	public void saveConsent(String identity) {
		if (!"men".equals(identity) && !"women".equals(identity)) {
			throw new IllegalArgumentException("A valid Telegram identity is required");
		}
		preferences.edit().putString(KEY_GENDER, identity).putBoolean(KEY_CONSENT, true).apply();
	}

	public String getIdentity() {
		return preferences.getString(KEY_GENDER, "");
	}

	public void close() {
		executor.shutdownNow();
	}

	public void navigationStarted() {
		CrashReporter.breadcrumb("Telegram: navigation started");
		notifyBlocked(context.getString(R.string.telegram_gate_checking));
	}

	public void resetBlankRecovery() {
		blankRecoveryAttempt = 0;
		lastRecoveryActionAt = 0;
		if (recoveryProbeRetry != null) {
			telegramWebView.removeCallbacks(recoveryProbeRetry);
			recoveryProbeRetry = null;
			recoveryProbeScheduled = false;
		}
		CrashReporter.breadcrumb("Telegram: recovery counter reset by new user navigation");
	}

	public boolean isConfigured() {
		okhttp3.HttpUrl endpoint = okhttp3.HttpUrl.parse(BuildConfig.TELEGRAM_GUARD_ENDPOINT.trim());
		return endpoint != null && endpoint.isHttps()
				&& (endpoint.host().endsWith(".cloudfunctions.net")
						|| endpoint.host().endsWith(".run.app")
						|| endpoint.host().endsWith(".workers.dev"))
				&& !BuildConfig.FIREBASE_WEB_API_KEY.trim().isEmpty();
	}

	public void injectScript() {
		try (InputStream input = context.getAssets().open("telegram_guard.js");
				ByteArrayOutputStream output = new ByteArrayOutputStream()) {
			byte[] buffer = new byte[4096];
			int read;
			while ((read = input.read(buffer)) != -1) {
				output.write(buffer, 0, read);
			}
			telegramWebView.evaluateJavascript(output.toString(StandardCharsets.UTF_8.name()), null);
		} catch (IOException failure) {
			notifyBlocked(context.getString(R.string.telegram_gate_unavailable));
		}
	}

	public void openDiagnosticReport() {
		telegramWebView.evaluateJavascript(
				"(function(){return JSON.stringify({title:document.title||'',"
				+ "readyState:document.readyState||'',"
				+ "bodyLength:document.body?(document.body.innerText||'').length:0,"
				+ "htmlLength:document.documentElement?document.documentElement.innerHTML.length:0,"
				+ "scriptCount:document.scripts?document.scripts.length:0,"
				+ "auth:!!document.querySelector('.auth-pages,.auth-page,.login-form,.phone-input,"
				+ ".qr-container,input[type=\\\"tel\\\"]'),"
				+ "conversation:!!document.querySelector('.messages-container,.messages-list,"
				+ ".bubbles,.bubbles-inner,.MessageList')});})()",
				value -> {
					String snapshot = value == null ? "{}" : value;
					String url = safeTelegramUrl(telegramWebView.getUrl());
					java.io.File report = CrashReporter.reportDiagnostic(context,
							"تقرير تشخيص Telegram طلبه المستخدم",
							"تشخيص Telegram/WebView",
							"URL=" + url + "\nSnapshot=" + snapshot
									+ "\nBridge=" + bridgeAvailable
									+ "\nModerationStage=" + lastModerationStage
									+ "\nRecoveryAttempt=" + blankRecoveryAttempt
									+ "\nLastRecoveryActionElapsedMs=" + lastRecoveryActionAt,
							"انسخ التقرير أو شاركه كاملًا. جرى حذف query وfragment ومعرّفات القنوات.");
					Intent intent = new Intent(context, CrashActivity.class)
							.putExtra(CrashReporter.EXTRA_REPORT_PATH, report.getAbsolutePath())
							.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
					context.startActivity(intent);
				});
	}

	public void probeAuthenticationFallback() {
		String probe = "(function(){"
				+ "var path=(location.pathname||'').toLowerCase();"
				+ "var hash=String(location.hash||'');"
				+ "var peer=false;"
				+ "var activeConversation=!!document.querySelector("
				+ "\".messages-container,.messages-list,.bubbles,.bubbles-inner,.MessageList\");"
				+ "var peerSelectors=['.chat-info .peer-title','.chat-info-container .peer-title',"
				+ "'.profile-content .peer-title','#column-center .chat-info .peer-title',"
				+ "'.topbar .user-title','.ChatInfo .peer-title','[data-testid=\"chat-info\"] .peer-title'];"
				+ "for(var i=0;activeConversation&&i<peerSelectors.length;i++){var node=document.querySelector(peerSelectors[i]);"
				+ "if(node&&(node.innerText||node.textContent||'').trim()){peer=true;break;}}"
				+ "var auth=document.querySelector("
				+ "\".auth-pages,.auth-page,.authPages,.authPage,.page-auth,.auth-form,"
				+ ".auth-container,.auth-phone,.phone-input,.login-form,.login-page,"
				+ ".qr-container,.qr-code,.qr-canvas,.qr-login,[data-testid='auth-page'],"
				+ "[class*='auth' i],[class*='login' i],[class*='qr-login' i],"
				+ ".auth-wrapper,.auth-form-wrapper,.login-wrapper,.phone-wrapper,"
				+ "[data-testid*='login' i],[data-testid*='auth' i],"
				+ "input[type='tel'],input[autocomplete='tel'],input[name='phone_number'],"
				+ "form[action*='auth'],form[action*='login']\");"
				+ "var body=String(document.body&&(document.body.innerText||'')||'').trim();"
				+ "if(/(?:log ?in|sign ?in|phone number|enter (?:your )?(?:phone|mobile)|"
				+ "scan qr|رمز الدخول|رقم الهاتف|ادخل رقم|أدخل رقم|تسجيل الدخول|"
				+ "مسح رمز|البقاء مسجل|continue with phone|log in by qr)/i.test(body)){auth=true;}"
				+ "var isLoginRoute=(path==='/'||path==='\\/a'||path==='\\/a/'"
				+ "||path==='\\/k'||path==='\\/k/');"
				+ "var hashLower=hash.toLowerCase();"
				+ "var loginHash=!hash||hashLower==='#/login'||hashLower==='#/auth'"
				+ "||hashLower==='#/qr'||hashLower==='#/phone'"
				+ "||hashLower.indexOf('#/login/')===0||hashLower.indexOf('#/auth/')===0"
				+ "||hashLower.indexOf('#/qr/')===0||hashLower.indexOf('#/phone/')===0;"
				+ "var allowed=!peer&&auth;"
				+ "var route=path==='/'?'/':/^\\/a\\/?$/.test(path)?'/a':/^\\/k\\/?$/.test(path)?'/k':'/other';"
				+ "if(allowed){"
				+ "if(document.documentElement){document.documentElement.style.setProperty('visibility','visible','important');}"
				+ "return JSON.stringify({state:'auth',route:route,hashPresent:!!hash,bodyLength:body.length,title:document.title||''});}"
				+ "if(peer){return JSON.stringify({state:'peer',route:route,hashPresent:!!hash,bodyLength:body.length,title:document.title||''});}"
				+ "var state=isLoginRoute&&loginHash?'blank-login':'blank-unknown';"
				+ "return JSON.stringify({state:state,route:route,hashPresent:!!hash,bodyLength:body.length,"
				+ "title:document.title||'',readyState:document.readyState||'',"
				+ "htmlLength:document.documentElement?document.documentElement.innerHTML.length:0,"
				+ "scriptCount:document.scripts?document.scripts.length:0});"
				+ "})()";
		telegramWebView.evaluateJavascript(probe, value -> {
			processFallbackProbe(value == null ? "{}" : value);
		});
	}

	private void processFallbackProbe(String value) {
		try {
			String json = value;
			if (json.length() >= 2 && json.startsWith("\"") && json.endsWith("\"")) {
				json = JsonParser.parseString(json).getAsString();
			}
			JsonObject probe = JsonParser.parseString(json).getAsJsonObject();
			String state = probe.has("state") ? probe.get("state").getAsString() : "blank-unparseable";
			String snapshot = probe.toString();
			if ("auth".equals(state)) {
				blankRecoveryAttempt = 0;
				recordDiagnostic("auth", snapshot,
						"ظهرت شاشة مصادقة مؤكدة؛ سجّل DOM وURL للمقارنة.");
				mainHandler.post(listener::onGateAllowed);
				return;
			}
			if ("peer".equals(state)) {
				blankRecoveryAttempt = 0;
				CrashReporter.breadcrumb("Telegram: peer DOM detected");
				mainHandler.post(listener::onGateAllowed);
				return;
			}
			recordBlankDiagnostic(state, snapshot);
			attemptBlankRecovery(state);
		} catch (RuntimeException ignored) {
			recordBlankDiagnostic("blank-unparseable", value);
		}
	}

	private void attemptBlankRecovery(String state) {
		String url = safeTelegramUrl(telegramWebView.getUrl());
		long now = android.os.SystemClock.elapsedRealtime();
		long elapsedSinceRecovery = now - lastRecoveryActionAt;
		if (lastRecoveryActionAt > 0 && elapsedSinceRecovery < 5_000) {
			if (!recoveryProbeScheduled) {
				recoveryProbeScheduled = true;
				long retryDelay = 5_100 - elapsedSinceRecovery;
				recoveryProbeRetry = () -> {
					recoveryProbeScheduled = false;
					recoveryProbeRetry = null;
					probeAuthenticationFallback();
				};
				telegramWebView.postDelayed(recoveryProbeRetry, retryDelay);
			}
			return;
		}
		TelegramGuardPolicy.BlankPageRecovery recovery =
				TelegramGuardPolicy.nextBlankPageRecovery(blankRecoveryAttempt);
		if (recovery == TelegramGuardPolicy.BlankPageRecovery.STOP) {
			recordDiagnostic(state, "URL=" + url + "\nRecovery attempts exhausted.",
					"أُجريتا محاولتا استعادة فقط؛ أرسل تقرير التشخيص ولا تعمم إعادة تحميل إضافية.");
			notifyBlocked("تعذّر عرض Telegram بعد محاولتي استعادة. أرسل تقرير التشخيص.");
			return;
		}
		blankRecoveryAttempt++;
		lastRecoveryActionAt = now;
		mainHandler.post(() -> {
			if (recovery == TelegramGuardPolicy.BlankPageRecovery.RELOAD) {
				CrashReporter.breadcrumb("Telegram: blank recovery reload");
				telegramWebView.reload();
			} else {
				String variant = url.contains("/k/")
						? "https://web.telegram.org/a/"
						: "https://web.telegram.org/k/";
				CrashReporter.breadcrumb("Telegram: blank recovery switch variant=" + variant);
				telegramWebView.loadUrl(variant);
			}
		});
	}

	private String safeTelegramUrl(String url) {
		if (url == null) return "unknown";
		try {
			Uri uri = Uri.parse(url);
			if (!"web.telegram.org".equalsIgnoreCase(uri.getHost())) return "unknown";
			String path = uri.getPath() == null ? "/" : uri.getPath().toLowerCase();
			String route = "/".equals(path) ? "/" : "/a".equals(path) || "/a/".equals(path)
					? "/a" : "/k".equals(path) || "/k/".equals(path) ? "/k" : "/other";
			return "https://web.telegram.org" + route;
		} catch (RuntimeException ignored) {
			return "unknown";
		}
	}

	private void recordBlankDiagnostic(String state, String snapshot) {
		recordDiagnostic(state, snapshot,
				"الشاشة ظهرت فارغة أو كان DOM غير معروف؛ أرسل التقرير للمقارنة.");
	}

	public void recordDiagnostic(String state, String snapshot, String hint) {
		long now = android.os.SystemClock.elapsedRealtime();
		if (now - lastBlankDiagnosticAt < 60_000) return;
		lastBlankDiagnosticAt = now;
		String url = safeTelegramUrl(telegramWebView.getUrl());
		String details = "الحالة=" + state + "\nURL=" + url + "\nSnapshot=" + snapshot
				+ "\nBridge=" + bridgeAvailable
				+ "\nRecoveryAttempt=" + blankRecoveryAttempt;
		CrashReporter.reportDiagnostic(context, "Telegram Web لم يعرض واجهة معروفة",
				"تشخيص Telegram/WebView", details, hint);
	}

	public void recordWebViewError(String kind, String details) {
		CrashReporter.breadcrumb("Telegram WebView " + kind + ": " + details);
		recordDiagnostic(kind, details,
				"خطأ WebView؛ أرسل التفاصيل كاملة لتحديد السبب.");
	}

	public void recordResourceFailure(String kind, WebResourceRequest request, int code,
			String description, String mimeType) {
		if (request == null || request.getUrl() == null) return;
		Uri resource = request.getUrl();
		String host = resource.getHost() == null ? "unknown" : resource.getHost();
		String path = resource.getPath() == null ? "" : resource.getPath();
		String extension = "";
		int dot = path.lastIndexOf('.');
		if (dot >= 0 && path.length() - dot <= 8) extension = path.substring(dot).toLowerCase();
		String safeDescription = description == null ? "" : description.replaceAll("https?://\\S+", "[url]");
		String details = "Host=" + host + "\nResourceType=" + (extension.isEmpty() ? "unknown" : extension)
				+ "\nMainFrame=" + request.isForMainFrame()
				+ "\nMimeType=" + (mimeType == null ? "unknown" : mimeType)
				+ "\nCode=" + code + "\nDescription=" + safeDescription;
		CrashReporter.breadcrumb("Telegram resource failure " + kind + " host=" + host
				+ " type=" + (extension.isEmpty() ? "unknown" : extension)
				+ " mainFrame=" + request.isForMainFrame()
				+ " mime=" + (mimeType == null ? "unknown" : mimeType)
				+ " code=" + code + " reason=" + safeDescription);
		recordDiagnostic(kind, details, "تعذّر تحميل مورد Telegram. أرسل التقرير لمعرفة المضيف ونوع المورد.");
	}

	public void recordConsoleMessage(String level, String message, String source, int line) {
		String safeSource = "unknown";
		try {
			Uri uri = Uri.parse(source);
			if (uri.getHost() != null) safeSource = uri.getHost();
		} catch (RuntimeException ignored) {
			// Keep the source redacted.
		}
		String safeMessage = message == null ? "" : message.replaceAll("https?://\\S+", "[url]")
				.replaceAll("(?i)(token|authorization|password|phone)=\\S+", "$1=[redacted]");
		if (safeMessage.length() > 240) safeMessage = safeMessage.substring(0, 240);
		String details = "Level=" + level + "\nSourceHost=" + safeSource
				+ "\nLine=" + line + "\nMessage=" + safeMessage;
		CrashReporter.breadcrumb("Telegram console " + level + " source=" + safeSource
				+ " line=" + line + ": " + safeMessage);
		recordDiagnostic("console-" + level.toLowerCase(), details,
				"خطأ JavaScript داخل Telegram WebView؛ راجع رسالة Console ومصدرها.");
	}

	public WebResourceResponse interceptNavigation(WebView view, WebResourceRequest request) {
		if (request == null || request.getUrl() == null) {
			return null;
		}
		Uri uri = request.getUrl();
		if (!TelegramGuardPolicy.isTelegramRelatedHost(uri.getHost())) {
			return null;
		}
		if (view == telegramWebView && "web.telegram.org".equalsIgnoreCase(uri.getHost())
				&& "https".equalsIgnoreCase(uri.getScheme())) {
			return null;
		}
		if (view == telegramWebView && TelegramGuardPolicy.canLoadTelegramSubresource(
				uri.getHost(), uri.getScheme(), request.isForMainFrame())) {
			return null;
		}
		String text = "<!doctype html><meta charset=utf-8><title>Telegram blocked</title>"
				+ "<body style='background:#111;color:#fff;font:18px sans-serif;padding:24px'>"
				+ context.getString(R.string.telegram_external_blocked) + "</body>";
		Map<String, String> headers = Collections.singletonMap("Cache-Control", "no-store");
		return new WebResourceResponse("text/html", "UTF-8", 403, "Blocked", headers,
				new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
	}

	public static boolean isTelegramUrl(String value) {
		return TelegramGuardPolicy.isTelegramUrl(value);
	}

	public static String getTelegramWebUrl(String originalUrl) {
		return TelegramGuardPolicy.getTelegramWebUrl(originalUrl);
	}

	private void handleMessage(WebMessageCompat message, JavaScriptReplyProxy replyProxy) {
		try {
			JsonObject input = JsonParser.parseString(message.getData()).getAsJsonObject();
			String type = input.has("type") ? input.get("type").getAsString() : "";
			if ("visibility".equals(type)) {
				boolean visible = !input.has("visible") || input.get("visible").getAsBoolean();
				if (visible) {
					String text = input.has("message") ? input.get("message").getAsString() : "";
					notifyBlocked(text.isEmpty() ? context.getString(R.string.telegram_gate_checking) : text);
				} else {
					notifyAllowed();
				}
				return;
			}
			if ("openLink".equals(type)) {
				openTelegramLink(input.has("url") ? input.get("url").getAsString() : "");
				return;
			}
			if ("notice".equals(type)) {
				String text = input.has("message")
						? input.get("message").getAsString() : context.getString(R.string.telegram_gate_unavailable);
				final String noticeText = text.length() > 180 ? text.substring(0, 180) : text;
				mainHandler.post(() -> Toast.makeText(context, noticeText, Toast.LENGTH_LONG).show());
				return;
			}
			if ("diagnostic".equals(type)) {
				String state = input.has("state") ? input.get("state").getAsString() : "unknown";
				String snapshot = input.toString();
				CrashReporter.breadcrumb("Telegram diagnostic: " + state);
				if (state.startsWith("channel-")) {
					lastModerationStage = state;
				} else {
					recordDiagnostic(state, snapshot,
							"لقطة WebView من الصفحة التي ظهرت حالتها غير معروفة.");
				}
				return;
			}
			String operation = "search".equals(type) ? "search"
					: "channel".equals(type) ? "channel" : "";
			String requestId = input.has("id") ? input.get("id").getAsString() : "";
			if (operation.isEmpty() || !requestId.matches("[A-Za-z0-9_-]{1,64}")) {
				return;
			}
			JsonObject payload = new JsonObject();
			payload.addProperty("operation", operation);
			if ("search".equals(operation)) {
				payload.addProperty("query", input.has("query") ? input.get("query").getAsString() : "");
			} else {
				lastModerationStage = "channel-request-received";
				payload.addProperty("channelId", input.has("channelId") ? input.get("channelId").getAsString() : "");
				payload.addProperty("name", input.has("name") ? input.get("name").getAsString() : "");
				payload.addProperty("avatarUrl", input.has("avatarUrl") ? input.get("avatarUrl").getAsString() : "");
				payload.addProperty("identity", getIdentity());
			}
			request(operation, payload, requestId, replyProxy);
		} catch (RuntimeException invalidMessage) {
			postReply(replyProxy, blockedReply("", context.getString(R.string.telegram_gate_unavailable)));
		}
	}

	private void openTelegramLink(String url) {
		if (!TelegramGuardPolicy.isPublicTelegramChannelLink(url)) {
			notifyBlocked(context.getString(R.string.telegram_external_blocked));
			return;
		}
		resetBlankRecovery();
		String destination = TelegramGuardPolicy.getTelegramWebUrl(url);
		lastModerationStage = "channel-navigation-loaded";
		CrashReporter.breadcrumb("Telegram: channel navigation destination loaded");
		telegramWebView.post(() -> {
			notifyBlocked(context.getString(R.string.telegram_gate_checking));
			String current = telegramWebView.getUrl();
			if (current == null || !destination.equals(current)) {
				Uri destinationUri = Uri.parse(destination);
				Uri currentUri = Uri.parse(current == null ? "" : current);
				String fragment = destinationUri.getFragment();
				boolean sameTelegramVariant = currentUri.getHost() != null
						&& "web.telegram.org".equalsIgnoreCase(currentUri.getHost())
						&& ((destinationUri.getPath() == null)
								|| destinationUri.getPath().equals(currentUri.getPath()));
				if (sameTelegramVariant && fragment != null) {
					telegramWebView.evaluateJavascript(
							"location.hash=" + GSON.toJson("#" + fragment), null);
					mainHandler.postDelayed(this::probeAuthenticationFallback, 500);
				} else {
					telegramWebView.loadUrl(destination);
				}
			} else {
				probeAuthenticationFallback();
			}
		});
	}

	private void request(String operation, JsonObject payload, String callbackId, JavaScriptReplyProxy replyProxy) {
		try {
			executor.execute(() -> {
				JsonObject result;
				try {
					if (!isConfigured() || getIdentity().isEmpty()) {
						lastModerationStage = "moderation-not-configured";
						throw new IOException("Telegram moderation service is not configured");
					}
					lastModerationStage = "firebase-auth-started";
					String token;
					try {
						token = getFirebaseIdToken();
					} catch (IOException failure) {
						lastModerationStage = "firebase-auth-failed";
						throw failure;
					}
					lastModerationStage = "firebase-auth-succeeded";
					String endpoint = BuildConfig.TELEGRAM_GUARD_ENDPOINT.trim();
					if (endpoint.endsWith("/")) {
						endpoint = endpoint.substring(0, endpoint.length() - 1);
					}
					Request httpRequest = new Request.Builder()
							.url(endpoint)
							.header("Authorization", "Bearer " + token)
							.post(RequestBody.create(GSON.toJson(payload), JSON))
							.build();
					lastModerationStage = "worker-request-sent";
					try (Response response = client.newCall(httpRequest).execute()) {
						if (!response.isSuccessful() || response.body() == null) {
							lastModerationStage = "worker-http-" + response.code();
							throw new IOException("Telegram moderation request failed");
						}
						try {
							result = JsonParser.parseString(response.body().string()).getAsJsonObject();
						} catch (RuntimeException invalidResponse) {
							lastModerationStage = "worker-invalid-response";
							throw invalidResponse;
						}
						String status = result.has("status") && result.get("status").isJsonPrimitive()
								? result.get("status").getAsString() : "unknown";
						lastModerationStage = "worker-result-" + status;
					}
				} catch (Exception failure) {
					result = new JsonObject();
					result.addProperty("allowed", false);
					result.addProperty("status", "blocked");
					result.addProperty("reason", lastModerationStage.startsWith("firebase")
							? "تعذر التحقق من جلسة الحماية؛ افحص إعدادات Firebase."
							: lastModerationStage.startsWith("worker")
									? "تعذر الاتصال بخدمة فحص القنوات؛ افحص Cloudflare وGemini."
									: context.getString(R.string.telegram_gate_unavailable));
				}
				JsonObject envelope = new JsonObject();
				envelope.addProperty("id", callbackId);
				envelope.add("result", result);
				postReply(replyProxy, envelope);
			});
		} catch (RuntimeException rejected) {
			postReply(replyProxy, blockedReply(callbackId, context.getString(R.string.telegram_gate_unavailable)));
		}
	}

	private String getFirebaseIdToken() throws IOException {
		synchronized (tokenLock) {
			long now = System.currentTimeMillis();
			String idToken = readEncryptedToken("id_token");
			if (!idToken.isEmpty() && preferences.getLong("expires_at", 0) > now + 60_000) {
				return idToken;
			}
			String apiKey = BuildConfig.FIREBASE_WEB_API_KEY.trim();
			String refreshToken = readEncryptedToken("refresh_token");
			Request request;
			if (!refreshToken.isEmpty()) {
				RequestBody body = new FormBody.Builder()
						.add("grant_type", "refresh_token")
						.add("refresh_token", refreshToken)
						.build();
				request = new Request.Builder()
						.url("https://securetoken.googleapis.com/v1/token?key=" + encode(apiKey))
						.post(body)
						.build();
			} else {
				JsonObject body = new JsonObject();
				body.addProperty("returnSecureToken", true);
				request = new Request.Builder()
						.url("https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=" + encode(apiKey))
						.post(RequestBody.create(GSON.toJson(body), JSON))
						.build();
			}
			try (Response response = client.newCall(request).execute()) {
				if (!response.isSuccessful() || response.body() == null) {
					throw new IOException("Firebase anonymous authentication failed");
				}
				JsonObject json = JsonParser.parseString(response.body().string()).getAsJsonObject();
				String updatedIdToken = json.has("id_token")
						? json.get("id_token").getAsString()
						: json.get("idToken").getAsString();
				String updatedRefreshToken = json.has("refresh_token")
						? json.get("refresh_token").getAsString()
						: json.get("refreshToken").getAsString();
				long expiresIn = Long.parseLong(json.has("expires_in")
						? json.get("expires_in").getAsString()
						: json.get("expiresIn").getAsString());
				writeEncryptedToken("id_token", updatedIdToken);
				writeEncryptedToken("refresh_token", updatedRefreshToken);
				preferences.edit()
						.putLong("expires_at", now + TimeUnit.SECONDS.toMillis(expiresIn))
						.apply();
				return updatedIdToken;
			} catch (RuntimeException failure) {
				throw new IOException("Invalid Firebase anonymous authentication response", failure);
			}
		}
	}

	private String readEncryptedToken(String name) throws IOException {
		String encoded = preferences.getString(name + "_encrypted", "");
		if (encoded.isEmpty()) return "";
		try {
			byte[] encrypted = Base64.decode(encoded, Base64.NO_WRAP);
			ByteBuffer buffer = ByteBuffer.wrap(encrypted);
			byte[] iv = new byte[12];
			buffer.get(iv);
			byte[] ciphertext = new byte[buffer.remaining()];
			buffer.get(ciphertext);
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.DECRYPT_MODE, getOrCreateEncryptionKey(), new GCMParameterSpec(128, iv));
			return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
		} catch (GeneralSecurityException | RuntimeException failure) {
			throw new IOException("Could not decrypt Firebase session token", failure);
		}
	}

	private void writeEncryptedToken(String name, String value) throws IOException {
		try {
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, getOrCreateEncryptionKey());
			byte[] iv = cipher.getIV();
			byte[] ciphertext = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
			ByteBuffer output = ByteBuffer.allocate(iv.length + ciphertext.length);
			output.put(iv);
			output.put(ciphertext);
			preferences.edit().putString(name + "_encrypted",
					Base64.encodeToString(output.array(), Base64.NO_WRAP)).apply();
		} catch (GeneralSecurityException | RuntimeException failure) {
			throw new IOException("Could not encrypt Firebase session token", failure);
		}
	}

	private static SecretKey getOrCreateEncryptionKey() throws GeneralSecurityException, IOException {
		try {
			KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
			keyStore.load(null);
			java.security.Key existing = keyStore.getKey(KEYSTORE_ALIAS, null);
			if (existing instanceof SecretKey) return (SecretKey) existing;
			KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
			generator.init(new KeyGenParameterSpec.Builder(KEYSTORE_ALIAS,
					KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
					.setBlockModes(KeyProperties.BLOCK_MODE_GCM)
					.setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
					.setRandomizedEncryptionRequired(true)
					.build());
			return generator.generateKey();
		} catch (java.security.KeyStoreException | java.security.NoSuchAlgorithmException
				| java.security.cert.CertificateException | java.security.UnrecoverableKeyException failure) {
			throw new GeneralSecurityException("Android Keystore is unavailable", failure);
		}
	}

	private static String encode(String value) throws IOException {
		try {
			return URLEncoder.encode(value, "UTF-8");
		} catch (java.io.UnsupportedEncodingException impossible) {
			throw new IOException(impossible);
		}
	}

	private void postReply(JavaScriptReplyProxy replyProxy, JsonObject result) {
		telegramWebView.post(() -> replyProxy.postMessage(GSON.toJson(result)));
	}

	private static JsonObject blockedReply(String callbackId, String message) {
		JsonObject result = new JsonObject();
		result.addProperty("id", callbackId);
		JsonObject decision = new JsonObject();
		decision.addProperty("allowed", false);
		decision.addProperty("status", "blocked");
		decision.addProperty("reason", message);
		result.add("result", decision);
		return result;
	}

	private void notifyBlocked(String message) {
		mainHandler.post(() -> listener.onGateBlocked(message));
	}

	private void notifyAllowed() {
		mainHandler.post(listener::onGateAllowed);
	}

}
