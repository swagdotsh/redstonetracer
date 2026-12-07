package com.redstonetracer.net;

import java.util.concurrent.ThreadLocalRandom;

public final class Mac {
	private Mac() {}

	public static String random() {
		long bits = ThreadLocalRandom.current().nextLong() & 0xFFFFFFFFFFL;
		return String.format("02%010x", bits);
	}

	public static String linux(String mac) {
		if (mac == null || mac.length() < 12) return "";
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < 12; i += 2) {
			if (i > 0) sb.append(':');
			sb.append(mac, i, i + 2);
		}
		return sb.toString();
	}

	public static @org.jspecify.annotations.Nullable String parse(String text) {
		String hex = text.toLowerCase(java.util.Locale.ROOT).replaceAll("[.:-]", "");
		return hex.matches("[0-9a-f]{12}") ? hex : null;
	}

	public static String dotted(String mac) {
		if (mac == null || mac.length() < 12) return "";
		return mac.substring(0, 4) + "." + mac.substring(4, 8) + "." + mac.substring(8, 12);
	}
}
