package com.redstonetracer.shell;

import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import com.redstonetracer.block.entity.RouterBlockEntity;
import com.redstonetracer.block.entity.SwitchBlockEntity;
import com.redstonetracer.net.DynamicRouting;
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.net.Mac;
import com.redstonetracer.net.VlanList;
import com.redstonetracer.service.RoutingConfig.Protocol;
import java.util.List;
import java.util.function.IntConsumer;
import org.jspecify.annotations.Nullable;

public final class InterfacesCli {
	private InterfacesCli() {}

	private static final String A = IosCli.ARG;

	public static void registerRouter(IosCli<RouterBlockEntity> cli) {
		cli.add(IosCli.EXEC, "show interfaces", "Detailed status of every interface", (c, out) -> {
			for (int i = 0; i < c.device().ifaceCount(); i++) router(c.device(), i, out);
		});
		cli.add(IosCli.EXEC, "show interfaces " + A, "One interface in detail, e.g. show interfaces g0/0",
			(c, out) -> routerIface(c.device(), c.args()[2], out, i -> router(c.device(), i, out)));
		cli.add(IosCli.EXEC, "show interfaces " + A + " " + A, "",
			(c, out) -> routerIface(c.device(), c.args()[2] + c.args()[3], out, i -> router(c.device(), i, out)));
		cli.add(IosCli.EXEC, "show ip interface", "IP settings of every interface: ACLs, helper, NAT", (c, out) -> {
			for (int i = 0; i < c.device().ifaceCount(); i++) routerIp(c.device(), i, out);
		});
		cli.add(IosCli.EXEC, "show ip interface " + A, "One interface's IP settings, e.g. show ip interface g0/0",
			(c, out) -> routerIface(c.device(), c.args()[3], out, i -> routerIp(c.device(), i, out)));
		cli.add(IosCli.EXEC, "show ip interface " + A + " " + A, "",
			(c, out) -> routerIface(c.device(), c.args()[3] + c.args()[4], out, i -> routerIp(c.device(), i, out)));
		cli.add(IosCli.EXEC, "show ip ospf", "OSPF process summary", (c, out) -> ospf(c.device(), out));
		cli.add(IosCli.EXEC, "show ip ospf interface", "OSPF on each interface: area, cost, neighbours", (c, out) -> {
			if (ospfOff(c.device(), out)) return;
			for (int i = 0; i < c.device().ifaceCount(); i++) if (ospfArea(c.device(), i) >= 0) ospfIface(c.device(), i, out);
		});
		cli.add(IosCli.EXEC, "show ip ospf interface brief", "One line per OSPF interface", (c, out) -> ospfBrief(c.device(), out));
		cli.add(IosCli.EXEC, "show ip ospf interface " + A, "", (c, out) -> ospfOne(c.device(), c.args()[4], out));
		cli.add(IosCli.EXEC, "show ip ospf interface " + A + " " + A, "", (c, out) -> ospfOne(c.device(), c.args()[4] + c.args()[5], out));
	}

	public static void registerSwitch(IosCli<SwitchBlockEntity> cli) {
		cli.add(IosCli.EXEC, "show interfaces", "Detailed status of every port", (c, out) -> {
			for (int p = 0; p < SwitchBlockEntity.PORTS; p++) port(c.device(), p, out);
		});
		cli.add(IosCli.EXEC, "show interfaces " + A, "One port in detail, e.g. show interfaces fa0/1",
			(c, out) -> switchPort(c.device(), c.args()[2], out, p -> port(c.device(), p, out)));
		cli.add(IosCli.EXEC, "show interfaces " + A + " " + A, "",
			(c, out) -> switchPort(c.device(), c.args()[2] + c.args()[3], out, p -> port(c.device(), p, out)));
		cli.add(IosCli.EXEC, "show interfaces switchport", "VLAN settings of every port", (c, out) -> {
			for (int p = 0; p < SwitchBlockEntity.PORTS; p++) switchport(c.device(), p, out);
		});
		cli.add(IosCli.EXEC, "show interfaces " + A + " switchport", "One port's VLAN settings, e.g. show interfaces fa0/1 switchport",
			(c, out) -> switchPort(c.device(), c.args()[2], out, p -> switchport(c.device(), p, out)));
		cli.add(IosCli.EXEC, "show interfaces " + A + " " + A + " switchport", "",
			(c, out) -> switchPort(c.device(), c.args()[2] + c.args()[3], out, p -> switchport(c.device(), p, out)));
		cli.add(IosCli.EXEC, "show ip interface brief", "Interfaces and their status", (c, out) -> switchBrief(c.device(), out));
	}

	static String speedText(int mbps) {
		return mbps >= 1000 ? (mbps / 1000) + "Gb/s" : mbps + "Mb/s";
	}

	static String lineState(boolean adminDown, boolean errDisabled, boolean up, boolean cabled) {
		if (adminDown) return "administratively down, line protocol is down";
		if (errDisabled) return "down, line protocol is down (err-disabled)";
		if (up) return "up, line protocol is up";
		return cabled ? "up, line protocol is down" : "down, line protocol is down";
	}

	static @Nullable String whyDown(NetworkDeviceBlockEntity d, int port) {
		if (d.isLinkUp(port)) return null;
		String own = d.portDownReason(port);
		if (own != null) return "this port " + own;
		if (d.link(port) == null) return "no cable is plugged in";
		NetworkDeviceBlockEntity peer = d.peerDevice(port);
		if (peer == null) return "the cable's other end isn't plugged into anything";
		String problem = d.cableProblem(port);
		if (problem != null) return problem;
		String far = peer.portDownReason(d.link(port).peerPort());
		if (far != null) return "the other end (" + peer.getHostname() + " " + peer.portName(d.link(port).peerPort()) + ") " + far;
		return "the other end isn't a matching port";
	}

	private static void routerIface(RouterBlockEntity r, String name, List<String> out, IntConsumer show) {
		int index = r.parseInterface(name);
		if (index < 0) out.add("% Invalid interface: " + name + " (try g0/0, g0/0.10 or s0/0/0)");
		else show.accept(index);
	}

	private static void switchPort(SwitchBlockEntity sw, String name, List<String> out, IntConsumer show) {
		int port = sw.parseInterface(name);
		if (port < 0) out.add("% Invalid interface: " + name + " (try fa0/1 to fa0/" + SwitchBlockEntity.FAST_PORTS + ", g0/1 or g0/2)");
		else show.accept(port);
	}

	private static boolean routerAdminDown(RouterBlockEntity r, int index) {
		RouterBlockEntity.Interface i = r.iface(index);
		return i.shutdown || r.iface(i.port).shutdown;
	}

	private static void router(RouterBlockEntity r, int index, List<String> out) {
		RouterBlockEntity.Interface i = r.iface(index);
		int port = i.port;
		boolean serial = RouterBlockEntity.isSerial(port);
		boolean adminDown = routerAdminDown(r, index);
		boolean up = !adminDown && r.isLinkUp(port);
		out.add(r.fullIfaceName(index) + " is " + lineState(adminDown, false, up, r.physicalPeer(port) != null));
		String why = adminDown ? null : whyDown(r, port);
		if (why != null) out.add("  Down because " + why);
		if (serial) {
			out.add("  Hardware is WIC MBRD Serial");
		} else {
			String mac = Mac.dotted(r.macOn(index));
			out.add("  Hardware is CN Gigabit Ethernet, address is " + mac + " (bia " + mac + ")");
		}
		if (i.hasAddress()) out.add("  Internet address is " + i.ip + "/" + i.prefix);
		int bw = serial ? 1544 : Math.max(1, r.linkSpeed(port) == 0 ? 1000 : r.linkSpeed(port)) * 1000;
		out.add("  MTU 1500 bytes, BW " + bw + " Kbit/sec, DLY " + (serial ? 20000 : 10) + " usec,");
		out.add("     reliability 255/255, txload 1/255, rxload 1/255");
		if (i.isSub()) out.add("  Encapsulation 802.1Q Virtual LAN, Vlan ID " + (i.vlan == 0 ? "not set" : i.vlan));
		else if (serial) out.add("  Encapsulation " + i.encapsulation.toUpperCase(java.util.Locale.ROOT) + ", loopback not set");
		else out.add("  Encapsulation ARPA, loopback not set");
		if (serial) {
			String role = r.serialRole(port);
			if (!role.isEmpty()) out.add("  " + role + " cable" + (role.equals("DCE") ? ", clock rate " + (i.clockRate == 0 ? "not set" : i.clockRate) : ""));
		} else if (!i.isSub()) {
			out.add("  Full-duplex, " + (up ? speedText(r.linkSpeed(port)) : "Auto-speed") + ", media type is RJ45");
		}
		out.add("  ARP type: ARPA, ARP Timeout 04:00:00");
		out.add("     0 input errors, 0 CRC, 0 frame, 0 overrun, 0 ignored");
		out.add("     0 output errors, 0 collisions, 0 interface resets");
		out.add("");
	}

	private static String acl(int number) {
		return number == 0 ? "not set" : String.valueOf(number);
	}

	private static void routerIp(RouterBlockEntity r, int index, List<String> out) {
		RouterBlockEntity.Interface i = r.iface(index);
		boolean adminDown = routerAdminDown(r, index);
		boolean up = !adminDown && r.isLinkUp(i.port);
		out.add(r.fullIfaceName(index) + " is " + lineState(adminDown, false, up, r.physicalPeer(i.port) != null));
		if (!i.hasAddress()) {
			out.add("  Internet protocol processing disabled");
			out.add("");
			return;
		}
		int addr = Ipv4.parse(i.ip);
		out.add("  Internet address is " + i.ip + "/" + i.prefix);
		out.add("  Broadcast address is " + Ipv4.format(Ipv4.network(addr, i.prefix) | ~Ipv4.maskOf(i.prefix)));
		out.add("  MTU is 1500 bytes");
		out.add(i.helper.isEmpty() ? "  Helper address is not set" : "  Helper address is " + i.helper);
		out.add("  Outgoing access list is " + acl(i.aclOut));
		out.add("  Inbound  access list is " + acl(i.aclIn));
		out.add("  Proxy ARP is enabled");
		out.add("  ICMP redirects are always sent");
		out.add("  IP fast switching is enabled");
		out.add("  Network address translation is " + switch (i.nat) {
			case INSIDE -> "enabled, interface in domain inside";
			case OUTSIDE -> "enabled, interface in domain outside";
			default -> "disabled";
		});
		out.add("");
	}

	private static boolean ospfOff(RouterBlockEntity r, List<String> out) {
		if (r.routing().ospf()) return false;
		out.add("% OSPF isn't running (router ospf 1)");
		return true;
	}

	private static int ospfArea(RouterBlockEntity r, int index) {
		String ip = r.ipOn(index);
		return ip == null ? -1 : r.routing().ospfArea(ip);
	}

	private static void ospf(RouterBlockEntity r, List<String> out) {
		if (ospfOff(r, out)) return;
		out.add(" Routing Process \"ospf " + r.routing().ospfProcess + "\" with ID " + r.ospfRouterId());
		out.add(" Supports only single TOS(TOS0) routes");
		if (r.routing().ospfDefault) out.add(" It is an autonomous system boundary router");
		out.add(" SPF schedule delay 5 secs, Hold time between two SPFs 10 secs");
		java.util.TreeMap<Integer, Integer> areas = new java.util.TreeMap<>();
		for (int i = 0; i < r.ifaceCount(); i++) {
			int area = ospfArea(r, i);
			if (area >= 0) areas.merge(area, 1, Integer::sum);
		}
		out.add(" Number of areas in this router is " + areas.size() + ". " + areas.size() + " normal 0 stub 0 nssa");
		areas.forEach((area, count) -> {
			out.add("    Area " + (area == 0 ? "BACKBONE(0)" : String.valueOf(area)));
			out.add("        Number of interfaces in this area is " + count);
		});
	}

	private static void ospfIface(RouterBlockEntity r, int index, List<String> out) {
		RouterBlockEntity.Interface i = r.iface(index);
		boolean adminDown = routerAdminDown(r, index);
		boolean up = !adminDown && r.isLinkUp(i.port);
		boolean serial = RouterBlockEntity.isSerial(i.port);
		boolean passive = r.routing().ospfPassive.contains(r.fullIfaceName(index));
		out.add(r.fullIfaceName(index) + " is " + lineState(adminDown, false, up, r.physicalPeer(i.port) != null));
		out.add("  Internet address is " + i.ip + "/" + i.prefix + ", Area " + ospfArea(r, index));
		out.add("  Process ID " + r.routing().ospfProcess + ", Router ID " + r.ospfRouterId() + ", Network Type "
			+ (serial ? "POINT-TO-POINT" : "BROADCAST") + ", Cost: " + DynamicRouting.cost(r, index, Protocol.OSPF));
		out.add("  Transmit Delay is 1 sec, State " + (!up ? "DOWN" : serial ? "POINT-TO-POINT" : "DR") + (serial ? "" : ", Priority 1"));
		out.add("  Timer intervals configured, Hello 10, Dead 40, Wait 40, Retransmit 5");
		if (passive) {
			out.add("  No Hellos (Passive interface)");
		} else {
			long n = DynamicRouting.adjacencies(r, Protocol.OSPF).stream().filter(a -> a.localIface() == index).count();
			out.add("  Neighbor Count is " + n + ", Adjacent neighbor count is " + n);
			for (DynamicRouting.Adjacency a : DynamicRouting.adjacencies(r, Protocol.OSPF)) {
				if (a.localIface() == index) out.add("    Adjacent with neighbor " + a.peer().ospfRouterId());
			}
		}
		out.add("");
	}

	private static void ospfOne(RouterBlockEntity r, String name, List<String> out) {
		if (ospfOff(r, out)) return;
		routerIface(r, name, out, i -> {
			if (ospfArea(r, i) < 0) out.add("% OSPF isn't enabled on " + r.fullIfaceName(i) + " (no network statement covers its address)");
			else ospfIface(r, i, out);
		});
	}

	private static void ospfBrief(RouterBlockEntity r, List<String> out) {
		if (ospfOff(r, out)) return;
		out.add("Interface    PID   Area            IP Address/Mask    Cost  State Nbrs F/C");
		for (int i = 0; i < r.ifaceCount(); i++) {
			int area = ospfArea(r, i);
			if (area < 0) continue;
			RouterBlockEntity.Interface it = r.iface(i);
			boolean up = !routerAdminDown(r, i) && r.isLinkUp(it.port);
			int index = i;
			long n = DynamicRouting.adjacencies(r, Protocol.OSPF).stream().filter(a -> a.localIface() == index).count();
			String state = !up ? "DOWN" : RouterBlockEntity.isSerial(it.port) ? "P2P" : "DR";
			out.add(String.format("%-12s %-5d %-15d %-18s %-5d %-5s %d/%d", r.ifaceName(i), r.routing().ospfProcess, area,
				it.ip + "/" + it.prefix, DynamicRouting.cost(r, i, Protocol.OSPF), state, n, n));
		}
	}

	private static String switchStatus(SwitchBlockEntity sw, int p) {
		if (sw.isShutdown(p)) return "disabled";
		if (sw.isErrDisabled(p)) return "err-disabled";
		return sw.isLinkUp(p) ? "connected" : "notconnect";
	}

	private static void port(SwitchBlockEntity sw, int p, List<String> out) {
		boolean up = sw.isLinkUp(p);
		out.add(sw.fullPortName(p) + " is " + lineState(sw.isShutdown(p), sw.isErrDisabled(p), up, sw.physicalPeer(p) != null)
			+ " (" + switchStatus(sw, p) + ")");
		String why = sw.isShutdown(p) ? null : whyDown(sw, p);
		if (why != null) out.add("  Down because " + why);
		String mac = Mac.dotted(sw.getMac());
		out.add("  Hardware is " + (SwitchBlockEntity.isGigabit(p) ? "Gigabit Ethernet" : "Fast Ethernet") + ", address is " + mac + " (bia " + mac + ")");
		int speed = up ? sw.linkSpeed(p) : SwitchBlockEntity.isGigabit(p) ? 1000 : 100;
		out.add("  MTU 1500 bytes, BW " + speed * 1000 + " Kbit/sec, DLY " + (speed >= 1000 ? 10 : 100) + " usec,");
		out.add("     reliability 255/255, txload 1/255, rxload 1/255");
		out.add("  Encapsulation ARPA, loopback not set");
		out.add("  " + (up ? "Full-duplex, " + speedText(sw.linkSpeed(p)) : "Auto-duplex, Auto-speed")
			+ ", media type is " + (SwitchBlockEntity.isGigabit(p) ? "10/100/1000BaseTX" : "10/100BaseTX"));
		out.add("     0 input errors, 0 CRC, 0 frame, 0 overrun, 0 ignored");
		out.add("     0 output errors, 0 collisions, 0 interface resets");
		out.add("");
	}

	private static void switchport(SwitchBlockEntity sw, int p, List<String> out) {
		boolean trunk = sw.isTrunk(p);
		out.add("Name: " + sw.portName(p));
		out.add("Switchport: Enabled");
		out.add("Administrative Mode: " + (trunk ? "trunk" : "static access"));
		out.add("Operational Mode: " + (!sw.isLinkUp(p) ? "down" : trunk ? "trunk" : "static access"));
		out.add("Administrative Trunking Encapsulation: dot1q");
		out.add("Operational Trunking Encapsulation: " + (trunk && sw.isLinkUp(p) ? "dot1q" : "native"));
		out.add("Negotiation of Trunking: Off");
		String access = sw.getVlans().get(sw.getAccessVlan(p));
		out.add("Access Mode VLAN: " + sw.getAccessVlan(p) + " (" + (access == null ? "Inactive" : access) + ")");
		String nat = sw.getVlans().get(sw.getNativeVlan(p));
		out.add("Trunking Native Mode VLAN: " + sw.getNativeVlan(p) + " (" + (nat == null ? "Inactive" : nat) + ")");
		out.add("Voice VLAN: " + (sw.getVoiceVlan(p) == 0 ? "none" : String.valueOf(sw.getVoiceVlan(p))));
		out.add("Trunking VLANs Enabled: " + (sw.allowsAll(p) ? "ALL" : VlanList.format(sw.allowedVlans(p))));
		out.add("Pruning VLANs Enabled: 2-1001");
		out.add("Protected: false");
		out.add("");
	}

	private static void switchBrief(SwitchBlockEntity sw, List<String> out) {
		out.add("Interface              IP-Address      OK? Method Status                Protocol");
		for (int p = 0; p < SwitchBlockEntity.PORTS; p++) {
			String status = sw.isShutdown(p) ? "administratively down" : sw.isLinkUp(p) ? "up" : "down";
			out.add(String.format("%-22s %-15s YES %-6s %-21s %s", sw.fullPortName(p), "unassigned", "unset", status, sw.isLinkUp(p) ? "up" : "down"));
		}
		out.add(String.format("%-22s %-15s YES %-6s %-21s %s", "Vlan1", "unassigned", "unset", "administratively down", "down"));
	}
}
