package com.redstonetracer.network.app;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.redstonetracer.block.entity.RouterBlockEntity;
import com.redstonetracer.net.Ipv4;
import java.util.ArrayList;
import java.util.List;
import static com.redstonetracer.network.app.Args.*;

final class RouterApp {
	private RouterApp() {}

	static boolean handle(RouterBlockEntity router, String action, JsonObject a, Reply r) {
		switch (action) {
			case "router.iface" -> {
				int port = a.has("port") ? a.get("port").getAsInt() : -1;
				if (port < 0 || port >= router.ifaceCount()) return true;
				String ip = str(a, "ip"), helper = str(a, "helper");
				RouterBlockEntity.Interface self = router.iface(port);
				if (self.isSub()) {
					int vlan = a.has("vlan") ? a.get("vlan").getAsInt() : 0;
					if (vlan < 1 || vlan > 4094) {
						r.fail("Enter the VLAN this sub-interface carries (1-4094).");
						return true;
					}
					for (int i = RouterBlockEntity.PORTS; i < router.ifaceCount(); i++) {
						if (i != port && router.iface(i).port == self.port && router.iface(i).vlan == vlan) {
							r.fail("VLAN " + vlan + " is already used by " + router.ifaceName(i) + ".");
							return true;
						}
					}
					router.setVlan(port, vlan);
				}
				if (a.has("nat")) {
					try {
						router.setNat(port, RouterBlockEntity.NatSide.valueOf(str(a, "nat")));
					} catch (IllegalArgumentException ignored) {
					}
				}
				if (ip.isEmpty()) {
					router.clearAddress(port);
				} else {
					int prefix = parsePrefix(str(a, "mask"));
					if (!Ipv4.isValid(ip) || prefix <= 0 || prefix > 30) {
						r.fail("Enter an IP address and subnet mask, e.g. 192.168.1.1 and 255.255.255.0.");
						return true;
					}
					if (!Ipv4.isHostAddress(Ipv4.parse(ip), prefix)) {
						r.fail(ip + " is the network or broadcast address of its subnet.");
						return true;
					}
					for (int other = 0; other < router.ifaceCount(); other++) {
						RouterBlockEntity.Interface o = router.iface(other);
						if (other != port && o.hasAddress() && (Ipv4.inSubnet(ip, o.ip, o.prefix) || Ipv4.inSubnet(o.ip, ip, prefix))) {
							r.fail(ip + "/" + prefix + " overlaps with " + router.ifaceName(other) + " (" + o.ip + "/" + o.prefix + ").");
							return true;
						}
					}
					router.setAddress(port, ip, prefix);
				}
				if (!helper.isEmpty() && !Ipv4.isValid(helper)) {
					r.fail("'" + helper + "' isn't an IP address.");
					return true;
				}
				router.setHelper(port, helper);
				if (RouterBlockEntity.isSerial(port)) {
					if (a.has("encap")) router.setEncapsulation(port, str(a, "encap").equals("ppp") ? "ppp" : "hdlc");
					if (a.has("clock")) {
						String c = str(a, "clock");
						int rate = 0;
						if (!c.isEmpty()) {
							try {
								rate = Integer.parseInt(c);
							} catch (NumberFormatException e) {
								rate = -1;
							}
							final int fr = rate;
							if (java.util.Arrays.stream(com.redstonetracer.shell.RouterCli.CLOCK_RATES).noneMatch(x -> x == fr)) {
								r.fail("Pick a standard clock rate, e.g. 64000 or 128000.");
								return true;
							}
						}
						if (rate > 0 && router.serialRole(port).equals("DTE")) {
							r.fail("This end of the cable is the DTE. Set the clock rate on the DCE end.");
							return true;
						}
						router.setClockRate(port, rate);
					}
				}
				router.setShutdown(port, !(a.has("up") && a.get("up").getAsBoolean()));
				r.done(router.fullIfaceName(port) + " saved.");
			}
			case "router.route.add" -> {
				String network = str(a, "network"), next = str(a, "nextHop");
				int prefix = parsePrefix(str(a, "mask"));
				if (!Ipv4.isValid(network) || prefix < 0 || !Ipv4.isValid(next)) {
					r.fail("Enter a network, a mask and a next hop, e.g. 10.0.2.0, 255.255.255.0, 10.0.0.2.");
					return true;
				}
				network = Ipv4.format(Ipv4.network(Ipv4.parse(network), prefix));
				router.addStaticRoute(new RouterBlockEntity.StaticRoute(network, prefix, next));
				r.done("Route to " + network + "/" + prefix + " via " + next + " added.");
			}
			case "router.route.del" -> router.removeStaticRoute(new RouterBlockEntity.StaticRoute(str(a, "network"),
				a.has("prefix") ? a.get("prefix").getAsInt() : -1, str(a, "nextHop")));
			case "router.subif.add" -> {
				int port = a.has("port") ? a.get("port").getAsInt() : -1;
				int vlan = a.has("vlan") ? a.get("vlan").getAsInt() : -1;
				if (port < 0 || port >= RouterBlockEntity.GIG_PORTS || vlan < 1 || vlan > 4094) {
					r.fail("Pick a port and a VLAN from 1 to 4094.");
					return true;
				}
				if (router.parseInterface("g0/" + port + "." + vlan, false) >= 0) {
					r.fail("Gi0/" + port + "." + vlan + " already exists.");
					return true;
				}
				for (int i = RouterBlockEntity.PORTS; i < router.ifaceCount(); i++) {
					if (router.iface(i).port == port && router.iface(i).vlan == vlan) {
						r.fail("VLAN " + vlan + " is already used by " + router.ifaceName(i) + ".");
						return true;
					}
				}
				int index = router.parseInterface("g0/" + port + "." + vlan, true);
				router.setVlan(index, vlan);
				r.json.addProperty("created", index);
				r.done("Created Gi0/" + port + "." + vlan + " (802.1Q VLAN " + vlan + "). Give it an address, and make the switch port a trunk.");
			}
			case "router.subif.del" -> {
				int index = a.has("index") ? a.get("index").getAsInt() : -1;
				if (!router.removeSubInterface(index)) r.fail("That isn't a sub-interface.");
				else r.done("Sub-interface deleted.");
			}
			case "router.nat.pat" -> {
				String network = str(a, "network");
				int prefix = parsePrefix(str(a, "mask"));
				int out = router.parseInterface(str(a, "iface"));
				if (!Ipv4.isValid(network) || prefix < 0 || out < 0) {
					r.fail("Enter the inside network and mask (e.g. 192.168.1.0, 255.255.255.0) and pick the outside interface.");
					return true;
				}
				if (router.ipOn(out) == null) {
					r.fail(router.ifaceName(out) + " has no address yet: give it the public address from your ISP (the cloud) first.");
					return true;
				}
				network = Ipv4.format(Ipv4.network(Ipv4.parse(network), prefix));
				String wildcard = Ipv4.format(~Ipv4.maskOf(prefix));
				router.removeAcl(1);
				router.addAclEntry(1, new RouterBlockEntity.AclEntry(true, network, wildcard));
				router.addNatOverload(new RouterBlockEntity.NatOverload(1, router.ifaceName(out)));
				router.setNat(out, RouterBlockEntity.NatSide.OUTSIDE);
				List<String> inside = new ArrayList<>();
				for (int i = 0; i < router.ifaceCount(); i++) {
					RouterBlockEntity.Interface iface = router.iface(i);
					if (i != out && iface.hasAddress() && Ipv4.inSubnet(iface.ip, network, prefix)) {
						router.setNat(i, RouterBlockEntity.NatSide.INSIDE);
						inside.add(router.ifaceName(i));
					}
				}
				r.done("NAT overload on: " + network + "/" + prefix + " shares " + router.ipOn(out) + ". Inside: "
					+ (inside.isEmpty() ? "(none yet: set 'NAT: inside' on the LAN interface)" : String.join(", ", inside))
					+ ", outside: " + router.ifaceName(out) + ".");
			}
			case "router.nat.pat.del" -> {
				int acl = a.has("acl") ? a.get("acl").getAsInt() : -1;
				if (router.removeNatOverload(acl)) r.done("NAT overload removed.");
			}
			case "router.nat.static.add" -> {
				String local = str(a, "local"), global = str(a, "global");
				if (!Ipv4.isValid(local) || !Ipv4.isValid(global)) {
					r.fail("Enter the inside address and the public address, e.g. 192.168.1.10 and 203.0.113.10.");
					return true;
				}
				router.addStaticNat(new RouterBlockEntity.StaticNat(local, global));
				r.done(local + " is now reachable from the Internet as " + global + ".");
			}
			case "router.nat.static.del" -> router.removeStaticNat(new RouterBlockEntity.StaticNat(str(a, "local"), str(a, "global")));
			case "router.nat.clear" -> router.clearTranslations();
			default -> { return false; }
		}
		return true;
	}

	static void state(RouterBlockEntity router, JsonObject s) {
		JsonArray ifaces = new JsonArray();
		for (int index = 0; index < router.ifaceCount(); index++) {
			RouterBlockEntity.Interface i = router.iface(index);
			JsonObject o = new JsonObject();
			o.addProperty("port", index);
			o.addProperty("physical", i.port);
			o.addProperty("sub", i.sub);
			o.addProperty("vlan", i.vlan);
			o.addProperty("name", router.fullIfaceName(index));
			o.addProperty("short", router.ifaceName(index));
			o.addProperty("ip", i.ip);
			o.addProperty("mask", i.hasAddress() ? Ipv4.format(Ipv4.maskOf(i.prefix)) : "");
			o.addProperty("up", !i.shutdown);
			o.addProperty("parentUp", !router.iface(i.port).shutdown);
			o.addProperty("link", router.isLinkUp(i.port));
			o.addProperty("cable", router.link(i.port) != null);
			o.addProperty("speed", router.linkSpeed(i.port));
			o.addProperty("helper", i.helper);
			o.addProperty("nat", i.nat.name());
			o.addProperty("mac", router.macOn(index));
			if (RouterBlockEntity.isSerial(index)) {
				o.addProperty("serial", true);
				o.addProperty("role", router.serialRole(index));
				o.addProperty("clock", i.clockRate);
				o.addProperty("encap", i.encapsulation);
				String problem = router.physicalPeer(index) != null ? router.cableProblem(index) : null;
				o.addProperty("problem", problem == null ? "" : problem);
			}
			ifaces.add(o);
		}
		s.add("interfaces", ifaces);
		JsonObject nat = new JsonObject();
		JsonArray overloads = new JsonArray();
		for (RouterBlockEntity.NatOverload n : router.getNatOverloads()) {
			JsonObject o = new JsonObject();
			o.addProperty("acl", n.acl());
			o.addProperty("iface", n.iface());
			List<String> lines = new ArrayList<>();
			for (RouterBlockEntity.AclEntry e : router.getAccessLists().getOrDefault(n.acl(), List.of())) {
				lines.add((e.permit() ? "permit " : "deny ") + e.describe());
			}
			o.addProperty("acl_text", lines.isEmpty() ? "(access list " + n.acl() + " is empty)" : String.join(", ", lines));
			overloads.add(o);
		}
		nat.add("overload", overloads);
		JsonArray statics = new JsonArray();
		for (RouterBlockEntity.StaticNat n : router.getStaticNats()) {
			JsonObject o = new JsonObject();
			o.addProperty("local", n.local());
			o.addProperty("global", n.global());
			statics.add(o);
		}
		nat.add("static", statics);
		JsonArray translations = new JsonArray();
		for (RouterBlockEntity.NatEntry e : router.getTranslations().reversed()) {
			translations.add(e.local() + " -> " + e.global() + "  talking to " + e.outside() + (e.isStatic() ? "  (static)" : ""));
		}
		nat.add("translations", translations);
		s.add("nat", nat);
		JsonArray routes = new JsonArray();
		for (RouterBlockEntity.StaticRoute rt : router.getStaticRoutes()) {
			JsonObject o = new JsonObject();
			o.addProperty("network", rt.network());
			o.addProperty("prefix", rt.prefix());
			o.addProperty("mask", Ipv4.format(Ipv4.maskOf(rt.prefix())));
			o.addProperty("nextHop", rt.nextHop());
			o.addProperty("usable", router.isUsable(rt));
			routes.add(o);
		}
		s.add("routes", routes);
	}
}
