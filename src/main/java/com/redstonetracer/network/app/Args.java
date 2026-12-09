package com.redstonetracer.network.app;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.redstonetracer.net.Ipv4;
import java.util.Map;

final class Args {
	private Args() {}

	static final String NAME = "[A-Za-z0-9][A-Za-z0-9._-]{0,31}";
	static final int MAX_FILE = 16000;
	static final int MAX_PAGE = 32000;

	static String str(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() ? "" : e.getAsString().strip();
	}

	static String text(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() ? "" : e.getAsString();
	}

	static int parsePrefix(String mask) {
		String m = mask.startsWith("/") ? mask.substring(1) : mask;
		if (m.matches("\\d{1,2}")) {
			int p = Integer.parseInt(m);
			return p <= 32 ? p : -1;
		}
		return Ipv4.prefixOf(m);
	}

	static String clip(String s, int max) {
		return s.length() > max ? s.substring(0, max) : s;
	}

	static int intArg(JsonObject a, String key, int fallback) {
		try {
			return a.has(key) ? Integer.parseInt(str(a, key)) : fallback;
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	static boolean bool(JsonObject a, String key) {
		JsonElement e = a.get(key);
		return e != null && !e.isJsonNull() && e.getAsBoolean();
	}

	static JsonObject map(Map<String, String> m) {
		JsonObject o = new JsonObject();
		m.forEach(o::addProperty);
		return o;
	}
}
