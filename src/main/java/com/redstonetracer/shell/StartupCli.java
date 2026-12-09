package com.redstonetracer.shell;

import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import com.redstonetracer.service.StartupConfig;
import com.redstonetracer.service.StartupConfig.Pending;
import com.redstonetracer.shell.IosCli.Mode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

public final class StartupCli {
	private StartupCli() {}

	static <D extends NetworkDeviceBlockEntity & IosCli.Device> void register(IosCli<D> cli) {
		cli.add(Mode.PRIVILEGED, "write memory", "Save the running config as the startup config", (c, out) -> save(c.device(), out));
		cli.add(Mode.PRIVILEGED, "write", "Save the running config as the startup config", (c, out) -> save(c.device(), out));
		cli.add(Mode.PRIVILEGED, "copy running-config startup-config", "Save the running config (it survives a reload)", (c, out) -> {
			StartupConfig s = c.device().startup();
			if (s == null) save(c.device(), out);
			else s.pending = Pending.COPY_DESTINATION;
		});
		cli.add(Mode.PRIVILEGED, "show startup-config", "The config the device loads when it starts", (c, out) -> show(c.device(), out));
		cli.add(Mode.PRIVILEGED, "erase startup-config", "Delete the startup config (reload to start blank)", (c, out) -> askErase(c.device()));
		cli.add(Mode.PRIVILEGED, "write erase", "Delete the startup config (reload to start blank)", (c, out) -> askErase(c.device()));
		cli.add(Mode.PRIVILEGED, "reload", "Restart the device: unsaved changes are lost", (c, out) -> {
			StartupConfig s = c.device().startup();
			if (s == null) {
				out.add("% This device can't reload.");
				return;
			}
			adopt(c.device());
			s.pending = s.isModified(c.device()) ? Pending.SAVE_BEFORE_RELOAD : Pending.CONFIRM_RELOAD;
		});
	}

	private static <D extends NetworkDeviceBlockEntity & IosCli.Device> void adopt(D device) {
		StartupConfig s = device.startup();
		if (s != null && !s.isTracked()) s.adoptLegacy(device, device.runningConfig());
	}

	private static <D extends NetworkDeviceBlockEntity & IosCli.Device> void askErase(D device) {
		StartupConfig s = device.startup();
		if (s != null) s.pending = Pending.CONFIRM_ERASE;
	}

	private static <D extends NetworkDeviceBlockEntity & IosCli.Device> void save(D device, List<String> out) {
		StartupConfig s = device.startup();
		out.add("Building configuration...");
		if (s == null || !s.save(device, device.runningConfig())) {
			out.add("% Couldn't save the configuration");
			return;
		}
		out.add("[OK]");
	}

	private static <D extends NetworkDeviceBlockEntity & IosCli.Device> void show(D device, List<String> out) {
		adopt(device);
		StartupConfig s = device.startup();
		if (s == null || !s.exists()) {
			out.add("startup-config is not present");
			return;
		}
		int bytes = 0;
		for (String line : s.text()) bytes += line.length() + 1;
		out.add("Using " + bytes + " bytes");
		out.addAll(s.text());
	}

	public static List<String> stripHeader(List<String> lines) {
		List<String> out = new ArrayList<>(lines);
		if (!out.isEmpty() && out.getFirst().startsWith("Building configuration")) out.removeFirst();
		if (!out.isEmpty() && out.getFirst().isEmpty()) out.removeFirst();
		return out;
	}

	public static String prompt(IosCli.Device device, String normal) {
		StartupConfig s = device.startup();
		return s == null || s.pending == Pending.NONE ? normal : s.pending.question;
	}

	private static boolean yes(String answer) {
		return answer.equals("y") || answer.equals("yes");
	}

	public static <D extends NetworkDeviceBlockEntity & IosCli.Device> @Nullable ShellResult answer(D device, String line) {
		StartupConfig s = device.startup();
		if (s == null || s.pending == Pending.NONE) return null;
		Pending was = s.pending;
		s.pending = Pending.NONE;
		String answer = line.strip().toLowerCase(Locale.ROOT);
		List<String> out = new ArrayList<>();
		switch (was) {
			case COPY_DESTINATION -> {
				if (answer.isEmpty() || answer.equals("startup-config")) save(device, out);
				else out.add("%Error opening flash:" + line.strip() + " (Permission denied): only startup-config can be saved here");
			}
			case SAVE_BEFORE_RELOAD -> {
				if (yes(answer)) {
					save(device, out);
					s.pending = Pending.CONFIRM_RELOAD;
				} else if (answer.equals("n") || answer.equals("no")) {
					s.pending = Pending.CONFIRM_RELOAD;
				} else {
					out.add("% Please answer 'yes' or 'no'.");
					s.pending = Pending.SAVE_BEFORE_RELOAD;
				}
			}
			case CONFIRM_RELOAD -> {
				if (answer.isEmpty() || yes(answer) || answer.equals("confirm")) return reload(device);
			}
			case CONFIRM_ERASE -> {
				if (answer.isEmpty() || yes(answer) || answer.equals("confirm")) {
					s.erase(device);
					out.add("[OK]");
					out.add("Erase of nvram: complete");
				}
			}
			default -> {}
		}
		return ShellResult.of(out);
	}

	private static <D extends NetworkDeviceBlockEntity & IosCli.Device> ShellResult reload(D device) {
		StartupConfig s = device.startup();
		List<String> out = new ArrayList<>();
		out.add("%SYS-5-RELOAD: Reload requested by console. Reload Reason: Reload Command.");
		if (s == null || !s.restore(device)) {
			out.add("% Reload failed");
			return ShellResult.of(out);
		}
		device.reloaded();
		device.reboot();
		device.onTerminalOpened();
		out.add("");
		out.add("System Bootstrap, Version 1.0");
		out.add("Booting " + device.getHostname() + "...");
		out.add("");
		if (!s.exists()) {
			out.add("No startup-config found: starting with the default configuration.");
			out.add("");
		}
		out.addAll(device.banner());
		return ShellResult.of(out);
	}
}
