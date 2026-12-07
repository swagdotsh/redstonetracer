package com.redstonetracer.shell;

import java.util.List;

public record ShellResult(List<String> lines, boolean clear) {
	public static ShellResult of(List<String> lines) {
		return new ShellResult(lines, false);
	}

	public static ShellResult cleared() {
		return new ShellResult(List.of(), true);
	}
}
