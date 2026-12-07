package com.redstonetracer.lab;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;

public record LabGoal(Type type, String device, String target, String expect, String label) {
	public enum Type {
		PING("can ping", "Device", "IP or name"),
		NO_PING("can't ping", "Device", "IP or name"),
		WEB("opens web page", "PC", "URL"),
		DNS("looks up name", "PC", "Name"),
		DHCP("gets DHCP address", "PC", ""),
		OUTPUT("command shows", "Router/switch", "show command");

		public final String title;
		public final String deviceHint;
		public final String targetHint;

		Type(String title, String deviceHint, String targetHint) {
			this.title = title;
			this.deviceHint = deviceHint;
			this.targetHint = targetHint;
		}

		public static Type parse(String s) {
			try {
				return valueOf(s.toUpperCase(Locale.ROOT));
			} catch (IllegalArgumentException e) {
				return PING;
			}
		}
	}

	public static final Codec<LabGoal> CODEC = RecordCodecBuilder.create(i -> i.group(
		Codec.STRING.xmap(Type::parse, Type::name).fieldOf("Type").forGetter(LabGoal::type),
		Codec.STRING.optionalFieldOf("Device", "").forGetter(LabGoal::device),
		Codec.STRING.optionalFieldOf("Target", "").forGetter(LabGoal::target),
		Codec.STRING.optionalFieldOf("Expect", "").forGetter(LabGoal::expect),
		Codec.STRING.optionalFieldOf("Label", "").forGetter(LabGoal::label)
	).apply(i, LabGoal::new));

	public String describe() {
		if (!label.isEmpty()) return label;
		return switch (type) {
			case PING -> device + " can ping " + target;
			case NO_PING -> device + " can't ping " + target;
			case WEB -> device + " can open " + target;
			case DNS -> device + " can look up " + target;
			case DHCP -> device + " gets its address from DHCP";
			case OUTPUT -> "'" + target + "' on " + device + " shows \"" + expect + "\"";
		};
	}

	public String validate() {
		if (device.isBlank()) return "Enter the device's hostname.";
		if (type != Type.DHCP && target.isBlank()) return "Enter " + type.targetHint.toLowerCase(Locale.ROOT) + ".";
		if (type == Type.OUTPUT && !target.toLowerCase(Locale.ROOT).startsWith("sh")) return "The command must be a show command.";
		if (type == Type.OUTPUT && expect.isBlank()) return "Enter the text the output should contain.";
		return null;
	}
}
