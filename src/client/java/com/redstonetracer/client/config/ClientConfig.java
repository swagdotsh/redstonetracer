package com.redstonetracer.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.redstonetracer.RedstoneTracer;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class ClientConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve(RedstoneTracer.MOD_ID + ".json");

	private static final class Values {
		boolean keepTerminalSession = false;
		boolean packetAnimations = true;
		int animationSpeed = 1;
		boolean particleTrails = true;
		boolean failureBursts = true;
		int terminalTheme = 0;
		boolean monospaceFont = true;
		boolean askCablePort = true;
		boolean showWifiRange = true;
	}

	private static Values values = new Values();

	private static boolean simulationMode = false;

	public static boolean simulationMode() {
		return simulationMode;
	}

	public static void setSimulationMode(boolean on) {
		simulationMode = on;
	}

	private ClientConfig() {}

	public static boolean keepTerminalSession() {
		return values.keepTerminalSession;
	}

	public static void setKeepTerminalSession(boolean keep) {
		values.keepTerminalSession = keep;
		save();
	}

	public static boolean packetAnimations() {
		return values.packetAnimations;
	}

	public static void setPacketAnimations(boolean on) {
		values.packetAnimations = on;
		save();
	}

	public static int animationSpeed() {
		return Math.clamp(values.animationSpeed, 0, 2);
	}

	public static void setAnimationSpeed(int speed) {
		values.animationSpeed = Math.clamp(speed, 0, 2);
		save();
	}

	public static double animationSpeedFactor() {
		return switch (animationSpeed()) {
			case 0 -> 0.5;
			case 2 -> 2.0;
			default -> 1.0;
		};
	}

	public static boolean particleTrails() {
		return values.particleTrails;
	}

	public static void setParticleTrails(boolean on) {
		values.particleTrails = on;
		save();
	}

	public static boolean failureBursts() {
		return values.failureBursts;
	}

	public static void setFailureBursts(boolean on) {
		values.failureBursts = on;
		save();
	}

	public static final String[] THEME_NAMES = {"Classic", "Amber", "Green phosphor", "Paper"};

	public static int terminalTheme() {
		return Math.floorMod(values.terminalTheme, THEME_NAMES.length);
	}

	public static void setTerminalTheme(int theme) {
		values.terminalTheme = Math.floorMod(theme, THEME_NAMES.length);
		save();
	}

	public static int[] terminalColors() {
		return switch (terminalTheme()) {
			case 1 -> new int[] {0xFF140D02, 0xFFFFB347, 0xFFFFD27F};
			case 2 -> new int[] {0xFF020A04, 0xFF4CFF6A, 0xFFB0FFB8};
			case 3 -> new int[] {0xFFF2EEE3, 0xFF2A2A2A, 0xFF1F6FB2};
			default -> new int[] {0xFF101418, 0xFFD0D0D0, 0xFF6FCF6F};
		};
	}

	public static boolean monospaceFont() {
		return values.monospaceFont;
	}

	public static void setMonospaceFont(boolean on) {
		values.monospaceFont = on;
		save();
	}

	public static boolean askCablePort() {
		return values.askCablePort;
	}

	public static void setAskCablePort(boolean on) {
		values.askCablePort = on;
		save();
	}

	public static boolean showWifiRange() {
		return values.showWifiRange;
	}

	public static void setShowWifiRange(boolean on) {
		values.showWifiRange = on;
		save();
	}

	public static void load() {
		if (!Files.exists(FILE)) return;
		try (Reader reader = Files.newBufferedReader(FILE)) {
			Values loaded = GSON.fromJson(reader, Values.class);
			if (loaded != null) values = loaded;
		} catch (IOException | RuntimeException e) {
			RedstoneTracer.LOGGER.warn("Couldn't read {}, using defaults", FILE, e);
		}
	}

	public static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer writer = Files.newBufferedWriter(FILE)) {
				GSON.toJson(values, writer);
			}
		} catch (IOException e) {
			RedstoneTracer.LOGGER.warn("Couldn't save {}", FILE, e);
		}
	}
}
