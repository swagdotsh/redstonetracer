package com.redstonetracer.service;

import com.mojang.serialization.Codec;
import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import java.util.List;
import java.util.Set;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

public final class StartupConfig {
	public enum Pending {
		NONE(""),
		COPY_DESTINATION("Destination filename [startup-config]? "),
		SAVE_BEFORE_RELOAD("System configuration has been modified. Save? [yes/no]: "),
		CONFIRM_RELOAD("Proceed with reload? [confirm]"),
		CONFIRM_ERASE("Erasing the nvram filesystem will remove all configuration files! Continue? [confirm]");

		public final String question;

		Pending(String question) {
			this.question = question;
		}
	}

	static final Set<String> KEPT_ON_RELOAD = Set.of("Links", "Mac", "Owner", "OwnerName", "Locked", "PortLayout", "Startup", "StartupText",
		"StartupTracked");
	static final Set<String> NOT_CONFIG = Set.of("DhcpBindings", "StpBlocked");

	private @Nullable CompoundTag saved;
	private List<String> text = List.of();
	private boolean tracked = true;
	public Pending pending = Pending.NONE;

	public static boolean isConfigKey(String key) {
		return !KEPT_ON_RELOAD.contains(key) && !NOT_CONFIG.contains(key);
	}

	static final Set<String> RUNTIME_FLAGS = Set.of("ErrDisabled", "Tripped");

	public static CompoundTag configOnly(CompoundTag full) {
		CompoundTag tag = full.copy();
		for (String key : List.copyOf(tag.keySet())) if (!isConfigKey(key)) tag.remove(key);
		scrub(tag);
		return tag;
	}

	private static void scrub(net.minecraft.nbt.Tag tag) {
		if (tag instanceof CompoundTag c) {
			for (String key : List.copyOf(c.keySet())) {
				if (RUNTIME_FLAGS.contains(key)) c.remove(key);
				else scrub(c.get(key));
			}
		} else if (tag instanceof net.minecraft.nbt.ListTag list) {
			for (net.minecraft.nbt.Tag t : list) scrub(t);
		}
	}

	public static CompoundTag withoutConfig(CompoundTag full) {
		CompoundTag tag = full.copy();
		for (String key : List.copyOf(tag.keySet())) if (!KEPT_ON_RELOAD.contains(key)) tag.remove(key);
		return tag;
	}

	private static HolderLookup.@Nullable Provider registries(NetworkDeviceBlockEntity device) {
		return device.getLevel() == null ? null : device.getLevel().registryAccess();
	}

	private static @Nullable CompoundTag snapshot(NetworkDeviceBlockEntity device) {
		HolderLookup.Provider reg = registries(device);
		return reg == null ? null : configOnly(device.saveCustomOnly(reg));
	}

	public void adoptLegacy(NetworkDeviceBlockEntity device, List<String> runningConfig) {
		if (tracked) return;
		CompoundTag now = snapshot(device);
		if (now == null) return;
		saved = now;
		text = List.copyOf(runningConfig);
		tracked = true;
		device.setChanged();
	}

	public boolean isTracked() { return tracked; }

	public boolean exists() { return saved != null; }

	public List<String> text() { return text; }

	public boolean save(NetworkDeviceBlockEntity device, List<String> runningConfig) {
		CompoundTag now = snapshot(device);
		if (now == null) return false;
		saved = now;
		text = List.copyOf(runningConfig);
		tracked = true;
		device.setChanged();
		return true;
	}

	public void erase(NetworkDeviceBlockEntity device) {
		saved = null;
		text = List.of();
		tracked = true;
		device.setChanged();
	}

	public boolean isModified(NetworkDeviceBlockEntity device) {
		if (saved == null) return true;
		CompoundTag now = snapshot(device);
		return now == null || !now.equals(saved);
	}

	public boolean restore(NetworkDeviceBlockEntity device) {
		HolderLookup.Provider reg = registries(device);
		if (reg == null) return false;
		CompoundTag tag = withoutConfig(device.saveCustomOnly(reg));
		if (saved != null) tag.merge(saved.copy());
		ValueInput input = TagValueInput.create(ProblemReporter.DISCARDING, reg, tag);
		device.loadCustomOnly(input);
		return true;
	}

	public void save(ValueOutput output) {
		output.putBoolean("StartupTracked", tracked);
		if (saved != null) {
			output.store("Startup", CompoundTag.CODEC, saved);
			output.store("StartupText", Codec.STRING.listOf(), text);
		}
	}

	public void load(ValueInput input) {
		tracked = input.getBooleanOr("StartupTracked", false);
		saved = input.read("Startup", CompoundTag.CODEC).orElse(null);
		text = input.read("StartupText", Codec.STRING.listOf()).orElse(List.of());
		pending = Pending.NONE;
	}
}
