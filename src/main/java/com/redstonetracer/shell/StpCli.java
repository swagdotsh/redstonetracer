package com.redstonetracer.shell;

import com.redstonetracer.block.entity.SwitchBlockEntity;
import com.redstonetracer.net.Mac;
import com.redstonetracer.net.SpanningTree;
import com.redstonetracer.net.Stp;
import com.redstonetracer.shell.IosCli.Mode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

public final class StpCli {
	private StpCli() {}

	public static final int ROOT_PRIMARY = 24576;
	public static final int ROOT_SECONDARY = 28672;

	static void register(IosCli<SwitchBlockEntity> cli) {
		String arg = IosCli.ARG;
		cli.add(IosCli.EXEC, "show spanning-tree", "Spanning tree for every VLAN", (c, out) -> show(c.device(), null, out));
		cli.add(IosCli.EXEC, "show spanning-tree vlan " + arg, "Spanning tree for one VLAN, e.g. show spanning-tree vlan 1",
			(c, out) -> {
				TreeSet<Integer> vlans = parseVlans(c.args()[3]);
				if (vlans == null) out.add("% VLAN ids go from 1 to " + SwitchBlockEntity.MAX_VLAN);
				else show(c.device(), vlans, out);
			});
		cli.add(IosCli.EXEC, "show spanning-tree summary", "Spanning tree settings and port counts", (c, out) -> summary(c.device(), out));

		cli.add(IosCli.CONFIGURE, "spanning-tree mode " + arg, "pvst or rapid-pvst", (c, out) -> {
			String m = c.args()[2].toLowerCase(Locale.ROOT);
			if ("rapid-pvst".startsWith(m) && m.startsWith("r")) c.device().setStpMode("rapid-pvst");
			else if ("pvst".startsWith(m)) c.device().setStpMode("pvst");
			else out.add("% Use pvst or rapid-pvst");
		});
		cli.add(IosCli.CONFIGURE, "spanning-tree vlan " + arg, "Turn spanning tree back on for VLANs", (c, out) ->
			withVlans(c.args()[2], out, vlan -> c.device().setStpEnabled(vlan, true)));
		cli.add(IosCli.CONFIGURE, "no spanning-tree vlan " + arg, "Turn spanning tree off for VLANs (loops become broadcast storms!)",
			(c, out) -> withVlans(c.args()[3], out, vlan -> c.device().setStpEnabled(vlan, false)));
		cli.add(IosCli.CONFIGURE, "spanning-tree vlan " + arg + " priority " + arg, "Bridge priority, 0-61440 in steps of 4096 (lower wins root)",
			(c, out) -> {
				int priority = parsePriority(c.args()[4]);
				if (priority < 0) {
					out.add("% Bridge Priority must be in increments of 4096.");
					out.add("% Allowed values are:");
					out.add("  0     4096  8192  12288 16384 20480 24576 28672");
					out.add("  32768 36864 40960 45056 49152 53248 57344 61440");
					return;
				}
				withVlans(c.args()[2], out, vlan -> c.device().setStpPriority(vlan, priority));
			});
		cli.add(IosCli.CONFIGURE, "no spanning-tree vlan " + arg + " priority", "Bridge priority back to 32768", (c, out) ->
			withVlans(c.args()[3], out, vlan -> c.device().setStpPriority(vlan, SpanningTree.DEFAULT_PRIORITY)));
		cli.add(IosCli.CONFIGURE, "spanning-tree vlan " + arg + " root " + arg, "Make this switch the root: root primary, or root secondary",
			(c, out) -> {
				String which = c.args()[4].toLowerCase(Locale.ROOT);
				boolean primary = "primary".startsWith(which);
				if (!primary && !"secondary".startsWith(which)) {
					out.add("% Use root primary or root secondary");
					return;
				}
				withVlans(c.args()[2], out, vlan -> c.device().setStpPriority(vlan, primary ? rootPrimary(c.device(), vlan) : ROOT_SECONDARY));
			});

		cli.add(IosCli.INTERFACE, "spanning-tree portfast", "Edge port: for PCs and servers, never for switches", (c, out) -> {
			out.add("%Warning: portfast should only be enabled on ports connected to a single");
			out.add(" host. Connecting hubs, concentrators, switches, bridges, etc... to this");
			out.add(" interface  when portfast is enabled, can cause temporary bridging loops.");
			out.add(" Use with CAUTION");
			for (int port : c.device().getEditingPorts()) c.device().setPortfast(port, true);
		});
		cli.add(IosCli.INTERFACE, "no spanning-tree portfast", "Not an edge port", (c, out) -> {
			for (int port : c.device().getEditingPorts()) c.device().setPortfast(port, false);
		});
		cli.add(IosCli.INTERFACE, "spanning-tree bpduguard enable", "Err-disable the port if a switch is plugged in", (c, out) -> {
			for (int port : c.device().getEditingPorts()) c.device().setBpduGuard(port, true);
		});
		cli.add(IosCli.INTERFACE, "spanning-tree bpduguard disable", "Turn BPDU guard off", (c, out) -> {
			for (int port : c.device().getEditingPorts()) c.device().setBpduGuard(port, false);
		});
		cli.add(IosCli.INTERFACE, "no spanning-tree bpduguard", "Turn BPDU guard off", (c, out) -> {
			for (int port : c.device().getEditingPorts()) c.device().setBpduGuard(port, false);
		});
		cli.add(IosCli.INTERFACE, "spanning-tree cost " + arg, "Port cost to the root, 1-200000000 (default from speed: 100 Mb/s 19, 1 Gb/s 4)",
			(c, out) -> {
				int cost = parseInt(c.args()[2]);
				if (cost < 1 || cost > 200000000) {
					out.add("% Cost goes from 1 to 200000000");
					return;
				}
				for (int port : c.device().getEditingPorts()) c.device().setStpCost(port, cost);
			});
		cli.add(IosCli.INTERFACE, "no spanning-tree cost", "Cost from the link speed again", (c, out) -> {
			for (int port : c.device().getEditingPorts()) c.device().setStpCost(port, 0);
		});
		cli.add(IosCli.INTERFACE, "spanning-tree port-priority " + arg, "Port priority, 0-240 in steps of 16 (default 128)", (c, out) -> {
			int p = parseInt(c.args()[2]);
			if (p < 0 || p > 240 || p % 16 != 0) {
				out.add("% Port Priority in increments of 16 is required");
				return;
			}
			for (int port : c.device().getEditingPorts()) c.device().setPortPriority(port, p);
		});
		cli.add(IosCli.INTERFACE, "no spanning-tree port-priority", "Port priority back to 128", (c, out) -> {
			for (int port : c.device().getEditingPorts()) c.device().setPortPriority(port, SpanningTree.DEFAULT_PORT_PRIORITY);
		});
	}

	static int rootPrimary(SwitchBlockEntity sw, int vlan) {
		SpanningTree<SwitchBlockEntity> tree = Stp.tree(sw, vlan);
		SwitchBlockEntity root = tree.root(sw);
		if (root == null || root == sw) return ROOT_PRIMARY;
		int rootPriority = root.stpPriority(vlan);
		if (rootPriority > ROOT_PRIMARY) return ROOT_PRIMARY;
		if (rootPriority == ROOT_PRIMARY && sw.getMac().compareToIgnoreCase(root.getMac()) < 0) return ROOT_PRIMARY;
		return Math.max(0, rootPriority - 4096);
	}

	private static int parseInt(String s) {
		try {
			return Integer.parseInt(s);
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	static int parsePriority(String s) {
		int p = parseInt(s);
		return p >= 0 && p <= 61440 && p % 4096 == 0 ? p : -1;
	}

	static @Nullable TreeSet<Integer> parseVlans(String text) {
		TreeSet<Integer> out = new TreeSet<>();
		for (String part : text.split(",")) {
			String p = part.strip();
			if (p.isEmpty()) return null;
			int dash = p.indexOf('-');
			int from = parseInt(dash < 0 ? p : p.substring(0, dash).strip());
			int to = dash < 0 ? from : parseInt(p.substring(dash + 1).strip());
			if (from < 1 || to > SwitchBlockEntity.MAX_VLAN || to < from || to - from > SwitchBlockEntity.MAX_VLAN) return null;
			for (int v = from; v <= to; v++) out.add(v);
		}
		return out.isEmpty() ? null : out;
	}

	private static void withVlans(String text, List<String> out, java.util.function.IntConsumer then) {
		TreeSet<Integer> vlans = parseVlans(text);
		if (vlans == null) out.add("% VLAN ids go from 1 to " + SwitchBlockEntity.MAX_VLAN + ", e.g. 1 or 1,10,20 or 10-20");
		else vlans.forEach(then::accept);
	}

	private static String protocol(SwitchBlockEntity sw) {
		return sw.getStpMode().equals("rapid-pvst") ? "rstp" : "ieee";
	}

	private static void show(SwitchBlockEntity sw, @Nullable TreeSet<Integer> only, List<String> out) {
		boolean any = false;
		for (int vlan : sw.getVlans().keySet()) {
			if (only != null && !only.contains(vlan)) continue;
			List<Integer> ports = new ArrayList<>();
			for (int port = 0; port < SwitchBlockEntity.PORTS; port++) {
				if (sw.isLinkUp(port) && sw.egressTag(port, vlan) >= 0) ports.add(port);
			}
			if (ports.isEmpty() && only == null) continue;
			if (any) out.add("");
			any = true;
			out.add(String.format("VLAN%04d", vlan));
			if (!sw.stpEnabled(vlan)) {
				out.add("  Spanning tree is turned off for this VLAN (no spanning-tree vlan " + vlan + ")");
				continue;
			}
			if (ports.isEmpty()) {
				out.add("  Spanning tree instance for VLAN " + vlan + " has no active ports");
				continue;
			}
			SpanningTree<SwitchBlockEntity> tree = Stp.tree(sw, vlan);
			SpanningTree.BridgeId rootId = tree.rootId(sw), me = sw.bridgeId(vlan);
			out.add("  Spanning tree enabled protocol " + protocol(sw));
			out.add(String.format("  Root ID    Priority    %d", rootId.priority()));
			out.add("             Address     " + Mac.dotted(rootId.mac()).toUpperCase(Locale.ROOT));
			if (tree.isRoot(sw)) {
				out.add("             This bridge is the root");
			} else {
				int rp = tree.rootPort(sw);
				out.add("             Cost        " + tree.rootCost(sw));
				out.add("             Port        " + (rp + 1) + "(" + sw.fullPortName(rp) + ")");
			}
			out.add("             Hello Time  2 sec  Max Age 20 sec  Forward Delay 15 sec");
			out.add("");
			out.add(String.format("  Bridge ID  Priority    %d  (priority %d sys-id-ext %d)", me.priority(), sw.stpPriority(vlan), vlan));
			out.add("             Address     " + Mac.dotted(me.mac()).toUpperCase(Locale.ROOT));
			out.add("             Hello Time  2 sec  Max Age 20 sec  Forward Delay 15 sec");
			out.add("             Aging Time  20");
			out.add("");
			out.add("Interface        Role Sts Cost      Prio.Nbr Type");
			out.add("---------------- ---- --- --------- -------- --------------------------------");
			for (int port : ports) {
				SpanningTree.Role role = tree.role(sw, port);
				String type = "P2p" + (sw.isPortfast(port) ? " Edge" : "");
				out.add(String.format("%-16s %-4s %-3s %-9d %-8s %s", sw.portName(port), role.label, role.state, sw.stpCost(port),
					sw.stpPortId(port), type));
			}
		}
		if (!any) out.add(only == null ? "No spanning tree instance exists." : "No spanning tree instance exists for that VLAN.");
	}

	private static void summary(SwitchBlockEntity sw, List<String> out) {
		List<String> rootFor = new ArrayList<>();
		for (int vlan : sw.getVlans().keySet()) {
			if (sw.stpEnabled(vlan) && Stp.tree(sw, vlan).isRoot(sw)) rootFor.add(String.format("VLAN%04d", vlan));
		}
		boolean guardAny = false;
		for (int p = 0; p < SwitchBlockEntity.PORTS; p++) guardAny |= sw.hasBpduGuard(p);
		out.add("Switch is in " + sw.getStpMode() + " mode");
		out.add("Root bridge for: " + (rootFor.isEmpty() ? "none" : String.join(", ", rootFor)));
		out.add("BPDU Guard is " + (guardAny ? "enabled on some ports" : "disabled"));
		out.add("");
		out.add("Name                   Blocking Listening Learning Forwarding STP Active");
		out.add("---------------------- -------- --------- -------- ---------- ----------");
		int tb = 0, tf = 0, n = 0;
		for (int vlan : sw.getVlans().keySet()) {
			if (!sw.stpEnabled(vlan)) continue;
			int blocking = 0, forwarding = 0;
			SpanningTree<SwitchBlockEntity> tree = null;
			for (int port = 0; port < SwitchBlockEntity.PORTS; port++) {
				if (!sw.isLinkUp(port) || sw.egressTag(port, vlan) < 0) continue;
				if (tree == null) tree = Stp.tree(sw, vlan);
				if (tree.forwards(sw, port)) forwarding++;
				else blocking++;
			}
			if (blocking + forwarding == 0) continue;
			n++;
			tb += blocking;
			tf += forwarding;
			out.add(String.format("%-22s %8d %9d %8d %10d %10d", String.format("VLAN%04d", vlan), blocking, 0, 0, forwarding, blocking + forwarding));
		}
		out.add("---------------------- -------- --------- -------- ---------- ----------");
		out.add(String.format("%-22s %8d %9d %8d %10d %10d", n + " vlans", tb, 0, 0, tf, tb + tf));
	}

	static List<String> globalConfig(SwitchBlockEntity sw) {
		List<String> out = new ArrayList<>();
		out.add("spanning-tree mode " + sw.getStpMode());
		for (int vlan : sw.stpDisabledVlans()) out.add("no spanning-tree vlan " + vlan);
		sw.stpPriorities().entrySet().stream().sorted(java.util.Map.Entry.comparingByKey())
			.forEach(e -> out.add("spanning-tree vlan " + e.getKey() + " priority " + e.getValue()));
		return out;
	}

	static List<String> interfaceConfig(SwitchBlockEntity sw, int port) {
		List<String> out = new ArrayList<>();
		if (sw.isPortfast(port)) out.add(" spanning-tree portfast");
		if (sw.hasBpduGuard(port)) out.add(" spanning-tree bpduguard enable");
		if (sw.getStpCostSetting(port) > 0) out.add(" spanning-tree cost " + sw.getStpCostSetting(port));
		if (sw.getPortPriority(port) != SpanningTree.DEFAULT_PORT_PRIORITY) out.add(" spanning-tree port-priority " + sw.getPortPriority(port));
		return out;
	}
}
