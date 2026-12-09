package com.redstonetracer.service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

public final class DeviceLog {
	public static final int MAX = 100;

	private final Deque<String> lines = new ArrayDeque<>();

	public static String timestamp(long seconds) {
		return String.format("*%02d:%02d:%02d", seconds / 3600 % 100, seconds / 60 % 60, seconds % 60);
	}

	public void add(long uptimeSeconds, String message) {
		lines.addLast(timestamp(uptimeSeconds) + ": " + message);
		while (lines.size() > MAX) lines.removeFirst();
	}

	public List<String> lines() { return List.copyOf(lines); }

	public void clear() { lines.clear(); }
}
