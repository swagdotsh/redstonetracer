package com.redstonetracer.net;

import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

public final class Cables {
	private Cables() {}

	public enum CableType {
		STRAIGHT("Copper Straight-Through", 24, 0x2E6BD9),
		CROSSOVER("Copper Cross-Over", 24, 0xD9452E),
		FIBER("Fiber", 64, 0xFF8C1A),
		CONSOLE("Console", 16, 0x8CCBF2),
		SERIAL_DCE("Serial DCE", 48, 0xB01E28),
		SERIAL_DTE("Serial DTE", 48, 0xB01E28);

		public final String displayName;
		public final int maxLength;
		public final int color;

		CableType(String displayName, int maxLength, int color) {
			this.displayName = displayName;
			this.maxLength = maxLength;
			this.color = color;
		}

		public String id() {
			return name().toLowerCase(Locale.ROOT);
		}

		public boolean isCopper() {
			return this == STRAIGHT || this == CROSSOVER;
		}

		public boolean isSerial() {
			return this == SERIAL_DCE || this == SERIAL_DTE;
		}

		public CableType otherEnd() {
			return this == SERIAL_DCE ? SERIAL_DTE : this == SERIAL_DTE ? SERIAL_DCE : this;
		}

		public static @Nullable CableType byId(String id) {
			for (CableType t : values()) if (t.id().equals(id)) return t;
			return null;
		}
	}

	public enum PortKind {
		ETHERNET,
		CONSOLE,
		RS232,
		SERIAL,
		RADIO
	}

	public static @Nullable String fitProblem(NetworkDeviceBlockEntity device, int port, CableType cable) {
		PortKind kind = device.portKind(port);
		String name = device.portName(port);
		return switch (kind) {
			case RADIO -> name + " is wireless: it doesn't take a cable";
			case CONSOLE, RS232 -> cable == CableType.CONSOLE ? null : name + " is a console port: it takes a console cable";
			case SERIAL -> cable.isSerial() ? null : name + " is a WAN serial port: it takes a serial DCE or DTE cable";
			case ETHERNET -> {
				if (cable == CableType.CONSOLE) yield name + " is an Ethernet port: console cables go in console/RS-232 ports";
				if (cable.isSerial()) yield name + " is an Ethernet port: serial cables go in Serial ports";
				if (cable == CableType.FIBER && !device.fiberCapable(port)) yield name + " is copper only: fiber needs a Gigabit fiber port";
				yield null;
			}
		};
	}

	public static boolean takesCable(NetworkDeviceBlockEntity device, int port) {
		return device.portKind(port) != PortKind.RADIO && device.acceptsCable(port);
	}

	public static @Nullable String connectProblem(NetworkDeviceBlockEntity a, int aPort, NetworkDeviceBlockEntity b, int bPort, CableType cable) {
		String p = fitProblem(a, aPort, cable);
		if (p != null) return p;
		p = fitProblem(b, bPort, cable);
		if (p != null) return p;
		if (cable == CableType.CONSOLE && a.portKind(aPort) == b.portKind(bPort)) {
			return "a console cable joins a PC's RS-232 port to a router's or switch's console port";
		}
		return null;
	}

	public static CableType copperFor(NetworkDeviceBlockEntity a, NetworkDeviceBlockEntity b) {
		return a.isMdix() == b.isMdix() ? CableType.CROSSOVER : CableType.STRAIGHT;
	}

	public static @Nullable String linkProblem(NetworkDeviceBlockEntity a, NetworkDeviceBlockEntity b, @Nullable CableType cable) {
		if (cable == null || !cable.isCopper()) return null;
		CableType needed = copperFor(a, b);
		return cable == needed ? null : "wrong cable: " + a.getHostname() + " to " + b.getHostname() + " needs a " + needed.displayName + " cable";
	}

	public static @Nullable String serialProblem(NetworkDeviceBlockEntity a, int aPort, NetworkDeviceBlockEntity b, int bPort) {
		NetworkDeviceBlockEntity.Link link = a.link(aPort);
		if (link == null || link.cable() == null || !link.cable().isSerial()) return null;
		boolean aIsDce = link.cable() == CableType.SERIAL_DCE;
		NetworkDeviceBlockEntity dce = aIsDce ? a : b;
		int dcePort = aIsDce ? aPort : bPort;
		if (dce.clockRate(dcePort) <= 0) {
			return "no clock rate on the DCE end (" + dce.getHostname() + " " + dce.portName(dcePort) + ": clock rate 64000)";
		}
		String ea = a.serialEncapsulation(aPort), eb = b.serialEncapsulation(bPort);
		if (!ea.equals(eb)) {
			return "encapsulation mismatch: " + a.getHostname() + " uses " + ea.toUpperCase(Locale.ROOT) + ", "
				+ b.getHostname() + " uses " + eb.toUpperCase(Locale.ROOT);
		}
		return null;
	}

	public static @Nullable CableType best(NetworkDeviceBlockEntity a, int aPort, NetworkDeviceBlockEntity b, int bPort, double distance) {
		PortKind ka = a.portKind(aPort), kb = b.portKind(bPort);
		if (ka == PortKind.RADIO || kb == PortKind.RADIO) return null;
		if (ka == PortKind.SERIAL || kb == PortKind.SERIAL) {
			return ka == kb ? CableType.SERIAL_DCE : null;
		}
		if (ka != PortKind.ETHERNET || kb != PortKind.ETHERNET) {
			return connectProblem(a, aPort, b, bPort, CableType.CONSOLE) == null ? CableType.CONSOLE : null;
		}
		CableType copper = copperFor(a, b);
		if (distance > copper.maxLength && a.fiberCapable(aPort) && b.fiberCapable(bPort)) return CableType.FIBER;
		return copper;
	}
}
