package com.redstonetracer.shell;

import com.redstonetracer.block.entity.AccessPointBlockEntity;
import com.redstonetracer.block.entity.IpPhoneBlockEntity;
import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import com.redstonetracer.block.entity.RouterBlockEntity;
import com.redstonetracer.block.entity.SwitchBlockEntity;
import com.redstonetracer.net.Cables;
import com.redstonetracer.service.Cdp;
import com.redstonetracer.shell.IosCli.Mode;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

public final class CdpCli {
	private CdpCli() {}

	public record Neighbor(String deviceId, int localPort, String localInterface, int holdtime, String capabilities, String platform,
						   String portId, @Nullable String address, String version, int nativeVlan) {}

	private record Identity(String capabilities, String capabilityText, String platform, String version) {}

	static <D extends NetworkDeviceBlockEntity & IosCli.Device> void register(IosCli<D> cli) {
		cli.add(IosCli.EXEC, "show cdp", "CDP timers and whether CDP is on", (c, out) -> showGlobal(c.device(), out));
		cli.add(IosCli.EXEC, "show cdp neighbors", "Cisco devices cabled to this one", (c, out) -> showNeighbors(c.device(), out));
		cli.add(IosCli.EXEC, "show cdp neighbors detail", "Neighbors with their IP address and software", (c, out) -> showDetail(c.device(), out));
		cli.add(IosCli.CONFIGURE, "cdp run", "Turn CDP on for the whole device", (c, out) -> {
			c.device().cdp().setRun(true);
			c.device().setChanged();
		});
		cli.add(IosCli.CONFIGURE, "no cdp run", "Turn CDP off for the whole device", (c, out) -> {
			c.device().cdp().setRun(false);
			c.device().setChanged();
		});
		cli.add(IosCli.INTERFACE, "cdp enable", "Send and listen for CDP on this port", (c, out) -> setPorts(c.device(), true));
		cli.add(IosCli.INTERFACE, "no cdp enable", "Stop CDP on this port (e.g. towards the ISP)", (c, out) -> setPorts(c.device(), false));
	}

	private static <D extends NetworkDeviceBlockEntity & IosCli.Device> void setPorts(D device, boolean on) {
		for (int port : device.editingPhysicalPorts()) device.cdp().setEnabled(port, on);
		device.setChanged();
	}

	private static @Nullable Identity identity(NetworkDeviceBlockEntity d, int port) {
		if (d instanceof RouterBlockEntity r) {
			return r.cdp().enabledOn(port) ? new Identity("R B S I", "Router Source-Route-Bridge Switch IGMP", "RT-1941",
				"Redstone Tracer IOS Software, RT-1941 Software, Version 1.0") : null;
		}
		if (d instanceof SwitchBlockEntity s) {
			return s.cdp().enabledOn(port) ? new Identity("S I", "Switch IGMP", "RT-2960",
				"Redstone Tracer IOS Software, RT-2960 Software, Version 1.0") : null;
		}
		if (d instanceof IpPhoneBlockEntity) return new Identity("H P M", "Host Phone Two-port Mac Relay", "IP Phone 7960", "P00308010200");
		if (d instanceof AccessPointBlockEntity && port == AccessPointBlockEntity.ETHERNET) {
			return new Identity("T I", "Trans-Bridge IGMP", "AIR-AP", "Redstone Tracer AP Software, Version 1.0");
		}
		return null;
	}

	public static String fullName(NetworkDeviceBlockEntity d, int port) {
		if (d instanceof RouterBlockEntity r) return r.fullPortName(port);
		if (d instanceof SwitchBlockEntity s) return s.fullPortName(port);
		return d.portName(port);
	}

	static String shortName(String full) {
		if (full.startsWith("GigabitEthernet")) return "Gig " + full.substring("GigabitEthernet".length());
		if (full.startsWith("FastEthernet")) return "Fas " + full.substring("FastEthernet".length());
		if (full.startsWith("Serial")) return "Ser " + full.substring("Serial".length());
		return full;
	}

	private static @Nullable String addressOf(NetworkDeviceBlockEntity d, int port) {
		if (d instanceof RouterBlockEntity r) {
			for (int i = 0; i < r.ifaceCount(); i++) if (r.iface(i).port == port && r.iface(i).hasAddress()) return r.iface(i).ip;
			return null;
		}
		if (d instanceof IpPhoneBlockEntity phone) return phone.hasAddress() ? phone.getIpAddress() : null;
		return null;
	}

	private static int nativeOf(NetworkDeviceBlockEntity d, int port) {
		if (!(d instanceof SwitchBlockEntity s) || port >= SwitchBlockEntity.PORTS) return 0;
		return s.isTrunk(port) ? s.getNativeVlan(port) : s.getAccessVlan(port);
	}

	public static <D extends NetworkDeviceBlockEntity & IosCli.Device> List<Neighbor> neighbors(D device) {
		List<Neighbor> out = new ArrayList<>();
		Cdp cdp = device.cdp();
		if (cdp == null || !cdp.runs()) return out;
		long seconds = device.getLevel() == null ? 0 : device.getLevel().getGameTime() / 20;
		for (int port = 0; port < device.portCount(); port++) {
			Cables.PortKind kind = device.portKind(port);
			if (kind != Cables.PortKind.ETHERNET && kind != Cables.PortKind.SERIAL) continue;
			if (!cdp.enabledOn(port) || !device.isLinkUp(port)) continue;
			NetworkDeviceBlockEntity peer = device.activePeer(port);
			NetworkDeviceBlockEntity.Link link = device.link(port);
			if (peer == null || link == null) continue;
			Identity id = identity(peer, link.peerPort());
			if (id == null) continue;
			int age = (int) Math.floorMod(seconds + peer.getBlockPos().hashCode(), Cdp.TIMER);
			out.add(new Neighbor(peer.getHostname(), port, fullName(device, port), Cdp.HOLDTIME - age, id.capabilities(), id.platform(),
				fullName(peer, link.peerPort()), addressOf(peer, link.peerPort()), id.version(), nativeOf(peer, link.peerPort())));
		}
		return out;
	}

	private static <D extends NetworkDeviceBlockEntity & IosCli.Device> boolean off(D device, List<String> out) {
		if (device.cdp().runs()) return false;
		out.add("% CDP is not enabled");
		return true;
	}

	private static <D extends NetworkDeviceBlockEntity & IosCli.Device> void showGlobal(D device, List<String> out) {
		if (off(device, out)) return;
		out.add("Global CDP information:");
		out.add("    Sending CDP packets every " + Cdp.TIMER + " seconds");
		out.add("    Sending a holdtime value of " + Cdp.HOLDTIME + " seconds");
		out.add("    Sending CDPv2 advertisements is enabled");
	}

	private static <D extends NetworkDeviceBlockEntity & IosCli.Device> void showNeighbors(D device, List<String> out) {
		if (off(device, out)) return;
		out.add("Capability Codes: R - Router, T - Trans Bridge, B - Source Route Bridge");
		out.add("                  S - Switch, H - Host, I - IGMP, r - Repeater, P - Phone");
		out.add("");
		out.add("Device ID        Local Intrfce    Holdtme    Capability   Platform         Port ID");
		List<Neighbor> list = neighbors(device);
		for (Neighbor n : list) {
			out.add(String.format("%-16s %-16s %-10d %-12s %-16s %s", n.deviceId(), shortName(n.localInterface()), n.holdtime(),
				n.capabilities(), n.platform(), shortName(n.portId())));
		}
		out.add("");
		out.add("Total cdp entries displayed : " + list.size());
	}

	private static <D extends NetworkDeviceBlockEntity & IosCli.Device> void showDetail(D device, List<String> out) {
		if (off(device, out)) return;
		List<Neighbor> list = neighbors(device);
		for (Neighbor n : list) {
			out.add("-------------------------");
			out.add("Device ID: " + n.deviceId());
			out.add("Entry address(es): ");
			if (n.address() != null) out.add("  IP address : " + n.address());
			out.add("Platform: " + n.platform() + ",  Capabilities: " + capabilityText(n.capabilities()));
			out.add("Interface: " + n.localInterface() + ",  Port ID (outgoing port): " + n.portId());
			out.add("Holdtime: " + n.holdtime());
			out.add("");
			out.add("Version :");
			out.add(n.version());
			out.add("");
			out.add("advertisement version: 2");
			if (n.nativeVlan() > 0) out.add("Native VLAN: " + n.nativeVlan());
			out.add("Duplex: full");
			out.add("");
		}
		out.add("Total cdp entries displayed : " + list.size());
	}

	private static String capabilityText(String codes) {
		List<String> words = new ArrayList<>();
		for (String c : codes.split(" ")) {
			words.add(switch (c) {
				case "R" -> "Router";
				case "B" -> "Source-Route-Bridge";
				case "S" -> "Switch";
				case "I" -> "IGMP";
				case "H" -> "Host";
				case "P" -> "Phone";
				case "T" -> "Trans-Bridge";
				case "M" -> "Two-port Mac Relay";
				default -> c;
			});
		}
		return String.join(" ", words);
	}

	static List<String> globalConfig(Cdp cdp) {
		return cdp.runs() ? List.of() : List.of("no cdp run");
	}

	static List<String> interfaceConfig(Cdp cdp, int port) {
		return cdp.disabledOn(port) ? List.of(" no cdp enable") : List.of();
	}
}
