package com.redstonetracer.shell;

import com.redstonetracer.block.entity.RouterBlockEntity;
import com.redstonetracer.net.DynamicRouting;
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.service.RoutingConfig;
import com.redstonetracer.service.RoutingConfig.Protocol;
import com.redstonetracer.shell.IosCli.Mode;
import java.util.List;

final class RoutingCli {
	private RoutingCli() {}

	static void register(IosCli<RouterBlockEntity> cli) {
		cli.add(IosCli.CONFIGURE, "router rip", "Turn on RIP (distance-vector routing)", (c, out) -> {
			c.device().routing().rip = true;
			c.device().routing().editing = Protocol.RIP;
			c.device().setChanged();
			c.device().setMode(Mode.CONFIG_ROUTER);
		});
		cli.add(IosCli.CONFIGURE, "no router rip", "Turn RIP off", (c, out) -> {
			c.device().routing().resetRip();
			c.device().setChanged();
		});
		cli.add(IosCli.CONFIGURE, "router ospf " + IosCli.ARG, "Turn on OSPF (link-state routing), e.g. router ospf 1", (c, out) -> {
			Integer id = number(c.args()[2], 1, 65535, out);
			if (id == null) return;
			RoutingConfig r = c.device().routing();
			if (r.ospf() && r.ospfProcess != id) {
				out.add("% OSPF process " + r.ospfProcess + " is already running (one process per router here)");
				return;
			}
			r.ospfProcess = id;
			r.editing = Protocol.OSPF;
			c.device().setChanged();
			c.device().setMode(Mode.CONFIG_ROUTER);
		});
		cli.add(IosCli.CONFIGURE, "no router ospf " + IosCli.ARG, "Turn OSPF off", (c, out) -> {
			c.device().routing().resetOspf();
			c.device().setChanged();
		});

		cli.add(Mode.CONFIG_ROUTER, "network " + IosCli.ARG, "RIP: advertise a classful network, e.g. network 192.168.1.0", (c, out) -> {
			if (!rip(c, out)) return;
			String net = RoutingConfig.classfulNetwork(c.args()[1]);
			if (net == null) {
				out.add("% Invalid address");
				return;
			}
			if (!c.device().routing().ripNetworks.contains(net)) c.device().routing().ripNetworks.add(net);
			c.device().setChanged();
		});
		cli.add(Mode.CONFIG_ROUTER, "no network " + IosCli.ARG, "", (c, out) -> {
			if (!rip(c, out)) return;
			c.device().routing().ripNetworks.remove(RoutingConfig.classfulNetwork(c.args()[2]));
			c.device().setChanged();
		});
		cli.add(Mode.CONFIG_ROUTER, "network " + IosCli.ARG + " " + IosCli.ARG + " area " + IosCli.ARG,
			"OSPF: network 10.0.0.0 0.0.0.255 area 0", (c, out) -> ospfNetwork(c, c.args()[1], c.args()[2], c.args()[4], true, out));
		cli.add(Mode.CONFIG_ROUTER, "no network " + IosCli.ARG + " " + IosCli.ARG + " area " + IosCli.ARG, "",
			(c, out) -> ospfNetwork(c, c.args()[2], c.args()[3], c.args()[5], false, out));
		cli.add(Mode.CONFIG_ROUTER, "version " + IosCli.ARG, "RIP: version 1 or 2", (c, out) -> {
			if (!rip(c, out)) return;
			Integer v = number(c.args()[1], 1, 2, out);
			if (v == null) return;
			c.device().routing().ripVersion = v;
			c.device().setChanged();
		});
		cli.add(Mode.CONFIG_ROUTER, "no version", "", (c, out) -> {
			if (!rip(c, out)) return;
			c.device().routing().ripVersion = 0;
			c.device().setChanged();
		});
		cli.add(Mode.CONFIG_ROUTER, "auto-summary", "RIP: summarise to classful networks", (c, out) -> {
			if (!rip(c, out)) return;
			c.device().routing().ripAutoSummary = true;
			c.device().setChanged();
		});
		cli.add(Mode.CONFIG_ROUTER, "no auto-summary", "RIP: send real subnet masks", (c, out) -> {
			if (!rip(c, out)) return;
			c.device().routing().ripAutoSummary = false;
			c.device().setChanged();
		});
		cli.add(Mode.CONFIG_ROUTER, "router-id " + IosCli.ARG, "OSPF: name this router, e.g. router-id 1.1.1.1", (c, out) -> {
			if (!ospf(c, out)) return;
			if (!Ipv4.isValid(c.args()[1])) {
				out.add("% Invalid router ID");
				return;
			}
			c.device().routing().ospfRouterId = c.args()[1];
			c.device().setChanged();
		});
		cli.add(Mode.CONFIG_ROUTER, "no router-id", "", (c, out) -> {
			if (!ospf(c, out)) return;
			c.device().routing().ospfRouterId = "";
			c.device().setChanged();
		});
		cli.add(Mode.CONFIG_ROUTER, "passive-interface " + IosCli.ARG, "Advertise this network but send no updates out of it",
			(c, out) -> passive(c, c.args()[1], true, out));
		cli.add(Mode.CONFIG_ROUTER, "passive-interface " + IosCli.ARG + " " + IosCli.ARG, "",
			(c, out) -> passive(c, c.args()[1] + c.args()[2], true, out));
		cli.add(Mode.CONFIG_ROUTER, "no passive-interface " + IosCli.ARG, "", (c, out) -> passive(c, c.args()[2], false, out));
		cli.add(Mode.CONFIG_ROUTER, "no passive-interface " + IosCli.ARG + " " + IosCli.ARG, "",
			(c, out) -> passive(c, c.args()[2] + c.args()[3], false, out));
		cli.add(Mode.CONFIG_ROUTER, "default-information originate", "Share this router's default route", (c, out) -> {
			RoutingConfig r = c.device().routing();
			if (r.editing == Protocol.RIP) r.ripDefault = true;
			else r.ospfDefault = true;
			c.device().setChanged();
			if (!c.device().hasUsableDefault()) out.add("% Note: nothing is shared until this router has a working default route (ip route 0.0.0.0 0.0.0.0 <next-hop>)");
		});
		cli.add(Mode.CONFIG_ROUTER, "no default-information originate", "", (c, out) -> {
			RoutingConfig r = c.device().routing();
			if (r.editing == Protocol.RIP) r.ripDefault = false;
			else r.ospfDefault = false;
			c.device().setChanged();
		});

		cli.add(IosCli.EXEC, "show ip protocols", "Routing protocols running here", (c, out) -> showProtocols(c.device(), out));
		cli.add(IosCli.EXEC, "show ip ospf neighbor", "OSPF neighbours", (c, out) -> showOspfNeighbors(c.device(), out));
		cli.add(IosCli.EXEC, "show ip rip database", "Networks learned by RIP", (c, out) -> showLearned(c.device(), Protocol.RIP, out));
		cli.add(IosCli.EXEC, "show ip route rip", "Only routes learned by RIP", (c, out) -> showLearned(c.device(), Protocol.RIP, out));
		cli.add(IosCli.EXEC, "show ip route ospf", "Only routes learned by OSPF", (c, out) -> showLearned(c.device(), Protocol.OSPF, out));
	}

	private static Integer number(String s, int min, int max, List<String> out) {
		try {
			int n = Integer.parseInt(s);
			if (n >= min && n <= max) return n;
		} catch (NumberFormatException ignored) {
		}
		out.add("% Expected a number from " + min + " to " + max);
		return null;
	}

	private static boolean rip(IosCli.Call<RouterBlockEntity> c, List<String> out) {
		if (c.device().routing().editing == Protocol.RIP) return true;
		out.add("% That command is for RIP (you're configuring OSPF)");
		return false;
	}

	private static boolean ospf(IosCli.Call<RouterBlockEntity> c, List<String> out) {
		if (c.device().routing().editing == Protocol.OSPF) return true;
		out.add("% That command is for OSPF (you're configuring RIP)");
		return false;
	}

	private static void ospfNetwork(IosCli.Call<RouterBlockEntity> c, String address, String wildcard, String area, boolean add,
									List<String> out) {
		if (!ospf(c, out)) return;
		if (!Ipv4.isValid(address) || !Ipv4.isValid(wildcard)) {
			out.add("% Invalid address or wildcard (e.g. network 10.0.0.0 0.0.0.255 area 0)");
			return;
		}
		Integer a = number(area, 0, 4294967, out);
		if (a == null) return;
		RoutingConfig.OspfNetwork n = new RoutingConfig.OspfNetwork(address, wildcard, a);
		List<RoutingConfig.OspfNetwork> list = c.device().routing().ospfNetworks;
		if (add && !list.contains(n)) list.add(n);
		if (!add && !list.remove(n)) out.add("% That network statement doesn't exist");
		c.device().setChanged();
	}

	private static void passive(IosCli.Call<RouterBlockEntity> c, String name, boolean add, List<String> out) {
		RouterBlockEntity r = c.device();
		int index = r.parseInterface(name, false);
		if (index < 0) {
			out.add("% Invalid interface " + name);
			return;
		}
		String full = r.fullIfaceName(index);
		if (add) r.routing().passive(r.routing().editing).add(full);
		else r.routing().passive(r.routing().editing).remove(full);
		r.setChanged();
	}

	private static void showProtocols(RouterBlockEntity r, List<String> out) {
		RoutingConfig cfg = r.routing();
		if (!cfg.rip && !cfg.ospf()) {
			out.add("(No routing protocols. Try: router rip, or router ospf 1)");
			return;
		}
		if (cfg.rip) {
			out.add("Routing Protocol is \"rip\"");
			out.add("  Sending updates every 30 seconds");
			out.add("  Default version control: " + (cfg.ripVersion == 0 ? "send version 1, receive any version" : "send and receive version " + cfg.ripVersion));
			out.add("  Automatic network summarization is " + (cfg.ripAutoSummary ? "in effect" : "not in effect"));
			out.add("  Routing for Networks:");
			cfg.ripNetworks.forEach(n -> out.add("    " + n));
			if (!cfg.ripPassive.isEmpty()) {
				out.add("  Passive Interface(s):");
				cfg.ripPassive.forEach(p -> out.add("    " + p));
			}
			out.add("  Routing Information Sources:");
			out.add("    Gateway         Distance");
			for (DynamicRouting.Adjacency a : DynamicRouting.adjacencies(r, Protocol.RIP)) out.add(String.format("    %-15s %d", a.peerIp(), 120));
			out.add("  Distance: (default is 120)");
			out.add("");
		}
		if (cfg.ospf()) {
			out.add("Routing Protocol is \"ospf " + cfg.ospfProcess + "\"");
			out.add("  Router ID " + r.ospfRouterId());
			out.add("  Routing for Networks:");
			cfg.ospfNetworks.forEach(n -> out.add("    " + n.address() + " " + n.wildcard() + " area " + n.area()));
			if (!cfg.ospfPassive.isEmpty()) {
				out.add("  Passive Interface(s):");
				cfg.ospfPassive.forEach(p -> out.add("    " + p));
			}
			out.add("  Routing Information Sources:");
			out.add("    Gateway         Distance");
			for (DynamicRouting.Adjacency a : DynamicRouting.adjacencies(r, Protocol.OSPF)) out.add(String.format("    %-15s %d", a.peer().ospfRouterId(), 110));
			out.add("  Distance: (default is 110)");
		}
	}

	private static void showOspfNeighbors(RouterBlockEntity r, List<String> out) {
		if (!r.routing().ospf()) {
			out.add("% OSPF isn't running (router ospf 1)");
			return;
		}
		out.add("Neighbor ID     Pri   State           Dead Time   Address         Interface");
		for (DynamicRouting.Adjacency a : DynamicRouting.adjacencies(r, Protocol.OSPF)) {
			String state = RouterBlockEntity.isSerial(r.physicalPort(a.localIface())) ? "FULL/  -       " : "FULL/DR        ";
			out.add(String.format("%-15s %3d   %s 00:00:3%d    %-15s %s", a.peer().ospfRouterId(), 1, state,
				(int) (Math.random() * 10), a.peerIp(), r.fullIfaceName(a.localIface())));
		}
	}

	private static void showLearned(RouterBlockEntity r, Protocol p, List<String> out) {
		boolean any = false;
		for (DynamicRouting.Learned l : DynamicRouting.routes(r)) {
			if (l.protocol() != p) continue;
			out.add(RouterCli.learnedLine(r, l));
			any = true;
		}
		if (!any) out.add("(No " + (p == Protocol.RIP ? "RIP" : "OSPF") + " routes learned yet)");
	}
}
