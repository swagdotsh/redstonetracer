package com.redstonetracer.block;

import net.minecraft.util.StringRepresentable;

public enum DeviceStatus implements StringRepresentable {
	BOOTING("booting"),
	OFFLINE("offline"),
	ONLINE("online");

	private final String name;

	DeviceStatus(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return name;
	}
}
