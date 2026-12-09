package com.redstonetracer.net;

import java.util.BitSet;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

public final class VlanList {
	private VlanList() {}

	public static final int MAX = 4094;

	public static @Nullable BitSet parse(String text) {
		String t = text.strip().toLowerCase(Locale.ROOT);
		BitSet out = new BitSet(MAX + 1);
		if (t.equals("none")) return out;
		if (t.equals("all")) {
			out.set(1, MAX + 1);
			return out;
		}
		for (String part : t.split(",")) {
			String p = part.strip();
			if (p.isEmpty()) return null;
			int dash = p.indexOf('-');
			int from = number(dash < 0 ? p : p.substring(0, dash));
			int to = dash < 0 ? from : number(p.substring(dash + 1));
			if (from < 1 || to > MAX || to < from) return null;
			out.set(from, to + 1);
		}
		return out.isEmpty() ? null : out;
	}

	private static int number(String s) {
		try {
			return Integer.parseInt(s.strip());
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	public static boolean isAll(BitSet set) {
		return set.cardinality() == MAX && set.nextSetBit(0) == 1;
	}

	public static String format(BitSet set) {
		if (set.isEmpty()) return "none";
		StringBuilder sb = new StringBuilder();
		int start = set.nextSetBit(0);
		while (start >= 0) {
			int end = set.nextClearBit(start) - 1;
			if (!sb.isEmpty()) sb.append(',');
			sb.append(start);
			if (end > start) sb.append('-').append(end);
			start = set.nextSetBit(end + 1);
		}
		return sb.toString();
	}
}
