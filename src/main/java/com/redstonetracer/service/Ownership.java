package com.redstonetracer.service;

import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

public final class Ownership {
	private @Nullable UUID owner;
	private String ownerName = "";
	private boolean locked;

	public @Nullable UUID owner() { return owner; }

	public String ownerName() { return ownerName; }

	public boolean isLocked() { return locked; }

	public boolean hasOwner() { return owner != null; }

	public void claim(Player player) {
		owner = player.getUUID();
		ownerName = player.getName().getString();
	}

	public void setLocked(boolean locked) {
		this.locked = locked;
	}

	public boolean isOwner(Player player) {
		return owner != null && owner.equals(player.getUUID());
	}

	public static boolean isAdmin(Player player) {
		return player instanceof ServerPlayer sp && sp.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	public boolean canUse(Player player) {
		return !locked || owner == null || isOwner(player) || isAdmin(player);
	}

	public boolean canManage(Player player) {
		return owner == null || isOwner(player) || isAdmin(player);
	}

	public Component lockedMessage(String deviceName) {
		return Component.literal(deviceName + " is locked by " + (ownerName.isEmpty() ? "its owner" : ownerName) + ".")
			.withStyle(ChatFormatting.RED);
	}

	public void save(ValueOutput output) {
		if (owner != null) {
			output.putString("Owner", owner.toString());
			output.putString("OwnerName", ownerName);
		}
		if (locked) output.putBoolean("Locked", true);
	}

	public void load(ValueInput input) {
		owner = input.getString("Owner").map(Ownership::parse).orElse(null);
		ownerName = input.getStringOr("OwnerName", "");
		locked = input.getBooleanOr("Locked", false);
	}

	private static @Nullable UUID parse(String s) {
		try {
			return UUID.fromString(s);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}
}
