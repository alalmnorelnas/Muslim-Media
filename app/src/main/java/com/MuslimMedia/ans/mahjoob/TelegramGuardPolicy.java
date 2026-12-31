package com.MuslimMedia.ans.mahjoob;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

public final class TelegramGuardPolicy {
	public enum BlankPageRecovery {
		RELOAD,
		SWITCH_VARIANT,
		STOP
	}

	private TelegramGuardPolicy() {
	}

	public static BlankPageRecovery nextBlankPageRecovery(int completedAttempts) {
		if (completedAttempts <= 0) return BlankPageRecovery.RELOAD;
		if (completedAttempts == 1) return BlankPageRecovery.SWITCH_VARIANT;
		return BlankPageRecovery.STOP;
	}

	public static boolean isTelegramUrl(String value) {
		URI url = parse(value);
		return url != null && url.getUserInfo() == null
				&& ("https".equalsIgnoreCase(url.getScheme()) || "http".equalsIgnoreCase(url.getScheme()))
				&& isTelegramHost(url.getHost());
	}

	public static String getTelegramWebUrl(String originalUrl) {
		URI url = parse(originalUrl);
		String host = url == null || url.getHost() == null ? "" : url.getHost().toLowerCase(Locale.US);
		if ("web.telegram.org".equals(host)) {
			String path = url.getRawPath();
			String fragment = url.getRawFragment();
			if (path != null && path.matches("/(a|k)/?")
					&& fragment != null && fragment.matches("@[A-Za-z0-9_]{5,64}|-?[0-9]{5,20}")) {
				String webVariant = path.matches("/k/?") ? "k" : "a";
				return "https://web.telegram.org/" + webVariant + "/#" + fragment;
			}
			return "https://web.telegram.org/a/";
		}
		if (url == null || url.getUserInfo() != null
				|| !(host.equals("t.me") || host.equals("telegram.me")
						|| host.equals("www.t.me") || host.equals("www.telegram.me"))) {
			return "https://web.telegram.org/a/";
		}
		String path = url.getRawPath();
		if (path == null || path.length() < 2) {
			return "https://web.telegram.org/a/";
		}
		String[] segments = path.substring(1).split("/");
		String username = segments[0];
		if ("s".equals(username) && segments.length > 1) {
			username = segments[1];
		}
		if (!username.matches("[A-Za-z0-9_]{5,64}")) {
			return "https://web.telegram.org/a/";
		}
		return "https://web.telegram.org/a/#@" + username;
	}

	public static boolean isPublicTelegramChannelLink(String value) {
		URI url = parse(value);
		if (url != null && "web.telegram.org".equalsIgnoreCase(url.getHost())) {
			String path = url.getRawPath();
			String fragment = url.getRawFragment();
			return path != null && path.matches("/(a|k)/?")
					&& fragment != null && fragment.matches("@[A-Za-z0-9_]{5,64}|-?[0-9]{5,20}");
		}
		String webUrl = getTelegramWebUrl(value);
		return webUrl.contains("#@");
	}

	public static boolean isTelegramHost(String host) {
		if (host == null) {
			return false;
		}
		String normalized = host.toLowerCase(Locale.US);
		return normalized.equals("telegram.org") || normalized.endsWith(".telegram.org")
				|| normalized.equals("t.me") || normalized.endsWith(".t.me")
				|| normalized.equals("telegram.me") || normalized.endsWith(".telegram.me");
	}

	public static boolean isTelegramRelatedHost(String host) {
		if (host == null) {
			return false;
		}
		String normalized = host.toLowerCase(Locale.US);
		return isTelegramHost(normalized)
				|| normalized.equals("telesco.pe") || normalized.endsWith(".telesco.pe")
				|| normalized.equals("telegram-cdn.org") || normalized.endsWith(".telegram-cdn.org")
				|| normalized.equals("cdn-telegram.org") || normalized.endsWith(".cdn-telegram.org");
	}

	public static boolean isTelegramAssetHost(String host) {
		if (host == null) {
			return false;
		}
		String normalized = host.toLowerCase(Locale.US);
		return normalized.equals("telegram.org") || normalized.endsWith(".telegram.org")
				|| normalized.equals("t.me") || normalized.endsWith(".t.me")
				|| normalized.equals("telegram.me") || normalized.endsWith(".telegram.me")
				|| normalized.equals("telegram-cdn.org") || normalized.endsWith(".telegram-cdn.org")
				|| normalized.equals("cdn-telegram.org") || normalized.endsWith(".cdn-telegram.org")
				|| normalized.equals("telesco.pe") || normalized.endsWith(".telesco.pe");
	}

	public static boolean canLoadTelegramSubresource(String host, String scheme, boolean mainFrame) {
		return !mainFrame && "https".equalsIgnoreCase(scheme) && isTelegramAssetHost(host);
	}

	private static URI parse(String value) {
		if (value == null) return null;
		try {
			return new URI(value);
		} catch (URISyntaxException invalidUrl) {
			return null;
		}
	}
}
