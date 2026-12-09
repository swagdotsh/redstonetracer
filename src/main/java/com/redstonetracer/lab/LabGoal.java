package com.redstonetracer.lab;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;

public record LabGoal(Type type, String device, String target, String expect, String label, int points) {
	public static final int MAX_POINTS = 100;

	public LabGoal(Type type, String device, String target, String expect, String label) {
		this(type, device, target, expect, label, 1);
	}

	public LabGoal {
		points = Math.max(1, Math.min(MAX_POINTS, points));
	}

	public enum Type {
		PING("can ping", "Device", "IP or name"),
		NO_PING("can't ping", "Device", "IP or name"),
		WEB("opens web page", "PC", "URL"),
		DNS("looks up name", "PC", "Name"),
		DHCP("gets DHCP address", "PC", ""),
		OUTPUT("command shows", "Router/switch", "show command"),
		ROUTE("has route to", "Router/PC", "IP address"),
		INTERFACE_UP("interface is up", "Router/switch", "Interface, e.g. gi0/1"),
		VLAN("has VLAN", "Switch", "VLAN id"),
		CONFIG("config has line", "Router/switch", "Config line"),
		STP_ROOT("is root bridge", "Switch", "VLAN (blank: 1)");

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
		Codec.STRING.optionalFieldOf("Label", "").forGetter(LabGoal::label),
		Codec.INT.optionalFieldOf("Points", 1).forGetter(LabGoal::points)
	).apply(i, LabGoal::new));

	public boolean hasTarget() {
		return type != Type.DHCP;
	}

	public boolean targetOptional() {
		return type == Type.DHCP || type == Type.STP_ROOT;
	}

	public boolean hasExpect() {
		return type == Type.OUTPUT || type == Type.VLAN;
	}

	public int stpVlan() {
		if (target.isBlank()) return 1;
		try {
			return Integer.parseInt(target.strip());
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	public String describe() {
		if (!label.isEmpty()) return label;
		return switch (type) {
			case PING -> device + " can ping " + target;
			case NO_PING -> device + " can't ping " + target;
			case WEB -> device + " can open " + target;
			case DNS -> device + " can look up " + target;
			case DHCP -> device + " gets its address from DHCP";
			case OUTPUT -> "'" + target + "' on " + device + " shows \"" + expect + "\"";
			case ROUTE -> device + " has a route to " + target;
			case INTERFACE_UP -> device + " " + target + " is up";
			case VLAN -> device + " has VLAN " + target + (expect.isBlank() ? "" : " named " + expect);
			case CONFIG -> device + "'s config has \"" + target + "\"";
			case STP_ROOT -> device + " is the root bridge for VLAN " + (target.isBlank() ? "1" : target);
		};
	}

	public String validate() {
		if (device.isBlank()) return "Enter the device's hostname.";
		if (!targetOptional() && target.isBlank()) return "Enter " + type.targetHint.toLowerCase(Locale.ROOT) + ".";
		if (type == Type.ROUTE && !com.redstonetracer.net.Ipv4.isValid(target.strip())) return "Enter an IP address, e.g. 10.0.2.1.";
		if (type == Type.VLAN && vlanId() < 0) return "Enter a VLAN id from 1 to 4094.";
		if (type == Type.STP_ROOT && (stpVlan() < 1 || stpVlan() > 4094)) return "Enter a VLAN id from 1 to 4094, or leave it blank for VLAN 1.";
		if (type == Type.OUTPUT && !target.toLowerCase(Locale.ROOT).startsWith("sh")) return "The command must be a show command.";
		if (type == Type.OUTPUT && expect.isBlank()) return "Enter the text the output should contain.";
		return null;
	}

	public int vlanId() {
		try {
			int v = Integer.parseInt(target.strip());
			return v >= 1 && v <= 4094 ? v : -1;
		} catch (NumberFormatException e) {
			return -1;
		}
	}
}
