package com.redstonetracer.shell;

import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;
import com.redstonetracer.service.DeviceSecurity;

public final class IosCli<D extends NetworkDeviceBlockEntity & IosCli.Device> {
	public enum Mode { USER, PRIVILEGED, CONFIG, CONFIG_IF, CONFIG_IF_RANGE, CONFIG_SUBIF, CONFIG_VLAN, CONFIG_TELEPHONY, CONFIG_EPHONE_DN,
		CONFIG_LINE, CONFIG_DHCP, CONFIG_ROUTER }

	public interface Device {
		Mode getMode();
		void setMode(Mode mode);
		default @org.jspecify.annotations.Nullable DeviceSecurity security() { return null; }
		default com.redstonetracer.service.@org.jspecify.annotations.Nullable StartupConfig startup() { return null; }
		default List<String> runningConfig() { return List.of(); }
		default void reloaded() {}
		default com.redstonetracer.service.@org.jspecify.annotations.Nullable Cdp cdp() { return null; }
		default int[] editingPhysicalPorts() { return new int[0]; }
	}

	public static final String ARG = "<arg>";
	public static final String REST = "<words>";
	public static final ThreadLocal<Boolean> REMOTE = ThreadLocal.withInitial(() -> false);

	public static final Set<Mode> EXEC = EnumSet.of(Mode.USER, Mode.PRIVILEGED);
	public static final Set<Mode> CONFIGURE = EnumSet.of(Mode.CONFIG, Mode.CONFIG_IF, Mode.CONFIG_IF_RANGE, Mode.CONFIG_SUBIF, Mode.CONFIG_VLAN,
		Mode.CONFIG_TELEPHONY, Mode.CONFIG_EPHONE_DN, Mode.CONFIG_LINE, Mode.CONFIG_DHCP, Mode.CONFIG_ROUTER);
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
			case CONFIG_LINE -> "(config-line)#";
			case CONFIG_DHCP -> "(dhcp-config)#";
			case CONFIG_ROUTER -> "(config-router)#";
		};
	}

	public IosCli<D> addStandardCommands() {
		add(Mode.USER, "enable", "Turn on privileged commands", (c, out) -> {
			DeviceSecurity sec = c.device().security();
			if (sec != null && sec.hasEnablePassword()) {
				sec.enableTries = 1;
			} else if (sec != null && REMOTE.get()) {
				out.add("% No password set");
			} else {
				c.device().setMode(Mode.PRIVILEGED);
			}
		});
		add(Mode.PRIVILEGED, "disable", "Turn off privileged commands", (c, out) -> c.device().setMode(Mode.USER));
		add(Mode.PRIVILEGED, "configure terminal", "Enter configuration mode", (c, out) -> {
			out.add("Enter configuration commands, one per line.  End with CNTL/Z.");
			c.device().setMode(Mode.CONFIG);
		});
		StartupCli.register(this);
		CdpCli.register(this);
		add(EXEC, "show logging", "Recent log messages (err-disabled ports, CDP warnings)", (c, out) -> {
			List<String> lines = c.device().log().lines();
			out.add("Syslog logging: enabled");
			out.add("    Console logging: level debugging, " + lines.size() + " messages logged");
			out.add("    Buffer logging: level debugging, " + lines.size() + " messages logged");
			out.add("");
			out.add("Log Buffer (4096 bytes):");
			out.add("");
			out.addAll(lines);
		});
		add(Mode.PRIVILEGED, "clear logging", "Empty the log buffer", (c, out) -> c.device().log().clear());
		add(Mode.USER, "exit", "Exit the session", (c, out) -> out.add("(Close the window with Esc.)"));
		add(Mode.PRIVILEGED, "exit", "Exit to user mode", (c, out) -> c.device().setMode(Mode.USER));
		add(Mode.CONFIG, "exit", "Exit configuration mode", (c, out) -> c.device().setMode(Mode.PRIVILEGED));
		add(EnumSet.of(Mode.CONFIG_IF, Mode.CONFIG_IF_RANGE, Mode.CONFIG_SUBIF, Mode.CONFIG_VLAN, Mode.CONFIG_TELEPHONY, Mode.CONFIG_EPHONE_DN,
			Mode.CONFIG_LINE, Mode.CONFIG_DHCP, Mode.CONFIG_ROUTER), "exit", "Exit to global configuration",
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
			boolean rest = cmd.words()[cmd.words().length - 1].equals(REST);
			if (rest && matched == cmd.words().length - 1 && input.length >= cmd.words().length) {
				exact.add(cmd);
			} else if (matched == input.length) {
				if (input.length == cmd.words().length) exact.add(cmd);
				else incomplete = true;
			}
		}

		if (exact.size() > 1) {
			int fewest = exact.stream().mapToInt(IosCli::slots).min().orElse(0);
			exact.removeIf(cmd -> slots(cmd) > fewest);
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

	private static int slots(Cmd<?> cmd) {
		int n = 0;
		for (String w : cmd.words()) if (w.equals(ARG) || w.equals(REST)) n++;
		return n;
	}

	private static int matchedWords(String[] words, String[] input) {
		int n = 0;
		while (n < input.length && n < words.length) {
			String word = words[n];
			if (word.equals(REST)) break;
			if (!word.equals(ARG) && !word.toLowerCase(Locale.ROOT).startsWith(input[n].toLowerCase(Locale.ROOT))) break;
			n++;
		}
		return n;
	}

	public static <D extends NetworkDeviceBlockEntity & Device> @org.jspecify.annotations.Nullable ShellResult gate(D device, String line) {
		DeviceSecurity sec = device.security();
		if (sec == null) return null;
		List<String> out = new ArrayList<>();
		if (sec.enableTries > 0) {
			if (sec.checkEnable(line)) {
				sec.enableTries = 0;
				device.setMode(Mode.PRIVILEGED);
			} else if (++sec.enableTries > 3) {
				sec.enableTries = 0;
				out.add("% Bad secrets");
				out.add("");
			}
			return ShellResult.of(out);
		}
		if (REMOTE.get() || sec.consoleStage == DeviceSecurity.Stage.NONE) return null;
		if (sec.consoleStage == DeviceSecurity.Stage.USERNAME) {
			sec.consoleUser = line.strip();
			sec.consoleStage = DeviceSecurity.Stage.PASSWORD;
			return ShellResult.of(out);
		}
		boolean ok = sec.consoleLogin == DeviceSecurity.Login.LOCAL ? sec.checkUser(sec.consoleUser, line) : sec.consolePassword.equals(line);
		if (ok) {
			sec.consoleStage = DeviceSecurity.Stage.NONE;
			device.setMode(Mode.USER);
			out.add("");
			return ShellResult.of(out);
		}
		if (++sec.consoleTries >= 3) {
			out.add("% Bad passwords");
			sec.lockConsole();
		} else {
			out.add(sec.consoleLogin == DeviceSecurity.Login.LOCAL ? "% Login invalid" : "% Bad password");
			if (sec.consoleLogin == DeviceSecurity.Login.LOCAL) sec.consoleStage = DeviceSecurity.Stage.USERNAME;
		}
		out.add("");
		return ShellResult.of(out);
	}

	public static String gatedPrompt(Device device, String normal) {
		DeviceSecurity sec = device.security();
		if (sec == null) return normal;
		if (sec.enableTries > 0) return "Password: ";
		if (REMOTE.get()) return normal;
		if (sec.consoleStage == DeviceSecurity.Stage.USERNAME) return "Username: ";
		if (sec.consoleStage == DeviceSecurity.Stage.PASSWORD) return "Password: ";
		return normal;
	}

	public static List<String> loginBanner(Device device, List<String> normal) {
		DeviceSecurity sec = device.security();
		if (sec == null) return normal;
		List<String> out = new ArrayList<>(normal);
		if (!sec.motd.isEmpty()) {
			out.addAll(List.of(sec.motd.split("\\n")));
			out.add("");
		}
		if (sec.consoleStage != DeviceSecurity.Stage.NONE) {
			out.add("User Access Verification");
			out.add("");
		}
		return out;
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
