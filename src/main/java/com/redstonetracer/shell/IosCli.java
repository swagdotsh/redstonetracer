package com.redstonetracer.shell;

import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;

public final class IosCli<D extends NetworkDeviceBlockEntity & IosCli.Device> {
	public enum Mode { USER, PRIVILEGED, CONFIG, CONFIG_IF, CONFIG_IF_RANGE, CONFIG_SUBIF, CONFIG_VLAN, CONFIG_TELEPHONY, CONFIG_EPHONE_DN }

	public interface Device {
		Mode getMode();
		void setMode(Mode mode);
	}

	public static final String ARG = "<arg>";

	public static final Set<Mode> EXEC = EnumSet.of(Mode.USER, Mode.PRIVILEGED);
	public static final Set<Mode> CONFIGURE = EnumSet.of(Mode.CONFIG, Mode.CONFIG_IF, Mode.CONFIG_IF_RANGE, Mode.CONFIG_SUBIF, Mode.CONFIG_VLAN,
		Mode.CONFIG_TELEPHONY, Mode.CONFIG_EPHONE_DN);
	public static final Set<Mode> INTERFACE = EnumSet.of(Mode.CONFIG_IF, Mode.CONFIG_IF_RANGE, Mode.CONFIG_SUBIF);

	public record Call<D>(D device, String[] args) {}

	private record Cmd<D>(Set<Mode> modes, String[] words, String help, BiConsumer<Call<D>, List<String>> action) {}

	private final List<Cmd<D>> commands = new ArrayList<>();

	public IosCli<D> add(Set<Mode> modes, String pattern, String help, BiConsumer<Call<D>, List<String>> action) {
		commands.add(new Cmd<>(modes, pattern.split(" "), help, action));
		return this;
	}

	public IosCli<D> add(Mode mode, String pattern, String help, BiConsumer<Call<D>, List<String>> action) {
		return add(EnumSet.of(mode), pattern, help, action);
	}

	public static String prompt(String hostname, Mode mode) {
		return hostname + switch (mode) {
			case USER -> ">";
			case PRIVILEGED -> "#";
			case CONFIG -> "(config)#";
			case CONFIG_IF -> "(config-if)#";
			case CONFIG_IF_RANGE -> "(config-if-range)#";
			case CONFIG_SUBIF -> "(config-subif)#";
			case CONFIG_VLAN -> "(config-vlan)#";
			case CONFIG_TELEPHONY -> "(config-telephony)#";
			case CONFIG_EPHONE_DN -> "(config-ephone-dn)#";
		};
	}

	public IosCli<D> addStandardCommands() {
		add(Mode.USER, "enable", "Turn on privileged commands", (c, out) -> c.device().setMode(Mode.PRIVILEGED));
		add(Mode.PRIVILEGED, "disable", "Turn off privileged commands", (c, out) -> c.device().setMode(Mode.USER));
		add(Mode.PRIVILEGED, "configure terminal", "Enter configuration mode", (c, out) -> {
			out.add("Enter configuration commands, one per line.  End with CNTL/Z.");
			c.device().setMode(Mode.CONFIG);
		});
		add(Mode.PRIVILEGED, "write memory", "Save the configuration", (c, out) -> {
			out.add("Building configuration...");
			out.add("[OK]  (Redstone Tracer saves every change automatically.)");
		});
		add(Mode.USER, "exit", "Exit the session", (c, out) -> out.add("(Close the window with Esc.)"));
		add(Mode.PRIVILEGED, "exit", "Exit to user mode", (c, out) -> c.device().setMode(Mode.USER));
		add(Mode.CONFIG, "exit", "Exit configuration mode", (c, out) -> c.device().setMode(Mode.PRIVILEGED));
		add(EnumSet.of(Mode.CONFIG_IF, Mode.CONFIG_IF_RANGE, Mode.CONFIG_SUBIF, Mode.CONFIG_VLAN, Mode.CONFIG_TELEPHONY, Mode.CONFIG_EPHONE_DN), "exit", "Exit to global configuration",
			(c, out) -> c.device().setMode(Mode.CONFIG));
		add(CONFIGURE, "end", "Exit to privileged mode", (c, out) -> c.device().setMode(Mode.PRIVILEGED));
		add(CONFIGURE, "hostname " + ARG, "Set the system's name", (c, out) -> {
			String name = c.args()[1];
			if (name.length() > 32 || !name.matches("[A-Za-z0-9][A-Za-z0-9-_]*")) {
				out.add("% Hostname must be letters, digits, '-' or '_', up to 32 characters");
			} else {
				c.device().setHostname(name);
			}
		});
		return this;
	}

	public ShellResult execute(D device, String rawLine) {
		String line = rawLine.strip();
		List<String> out = new ArrayList<>();
		if (line.isEmpty()) return ShellResult.of(out);

		Mode mode = device.getMode();
		if (line.endsWith("?")) {
			help(mode, out);
			return ShellResult.of(out);
		}

		String[] input = line.split("\\s+");
		int caretBase = device.prompt().length();
		if (CONFIGURE.contains(mode) && input[0].equalsIgnoreCase("do") && input.length > 1) {
			caretBase += input[0].length() + 1;
			String[] rest = new String[input.length - 1];
			System.arraycopy(input, 1, rest, 0, rest.length);
			input = rest;
			mode = Mode.PRIVILEGED;
		}

		List<Cmd<D>> exact = new ArrayList<>();
		boolean incomplete = false;
		int furthest = 0;
		for (Cmd<D> cmd : commands) {
			if (!cmd.modes().contains(mode)) continue;
			int matched = matchedWords(cmd.words(), input);
			furthest = Math.max(furthest, matched);
			if (matched == input.length) {
				if (input.length == cmd.words().length) exact.add(cmd);
				else incomplete = true;
			}
		}

		if (exact.size() == 1) {
			exact.getFirst().action().accept(new Call<>(device, input), out);
		} else if (exact.size() > 1) {
			out.add("% Ambiguous command:  \"" + line + "\"");
		} else if (incomplete) {
			out.add("% Incomplete command.");
		} else {
			int caret = caretBase;
			for (int i = 0; i < furthest; i++) caret += input[i].length() + 1;
			out.add(" ".repeat(caret) + "^");
			out.add("% Invalid input detected at '^' marker.");
		}
		return ShellResult.of(out);
	}

	private static int matchedWords(String[] words, String[] input) {
		int n = 0;
		while (n < input.length && n < words.length) {
			String word = words[n];
			if (!word.equals(ARG) && !word.startsWith(input[n].toLowerCase(Locale.ROOT))) break;
			n++;
		}
		return n;
	}

	private void help(Mode mode, List<String> out) {
		out.add(CONFIGURE.contains(mode) ? "Configure commands:" : "Exec commands:");
		for (Cmd<D> cmd : commands) {
			if (cmd.modes().contains(mode)) {
				out.add(String.format("  %-38s %s", String.join(" ", cmd.words()), cmd.help()));
			}
		}
		if (CONFIGURE.contains(mode)) out.add(String.format("  %-38s %s", "do <command>", "Run an exec command, e.g. do show ip route"));
	}
}
