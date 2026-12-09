package com.redstonetracer.shell;

import com.redstonetracer.block.entity.RouterBlockEntity;
import com.redstonetracer.block.entity.RouterBlockEntity.StaticRoute;
import com.redstonetracer.net.IpDevice;
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.net.Mac;
import com.redstonetracer.net.NetworkSimulator;
import com.redstonetracer.service.Telephony;
import com.redstonetracer.shell.IosCli.Mode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public final class RouterCli {
	private RouterCli() {}

	private static final IosCli<RouterBlockEntity> CLI = new IosCli<RouterBlockEntity>()
		.addStandardCommands()
		.add(IosCli.EXEC, "show ip interface brief", "Interface addresses and status", (c, out) -> showIpInterfaceBrief(c.device(), out))
		.add(IosCli.EXEC, "show ip route", "The routing table", (c, out) -> showIpRoute(c.device(), out))
		.add(IosCli.EXEC, "show arp", "The ARP table", (c, out) -> showArp(c.device(), out))
		.add(IosCli.EXEC, "show ip arp", "The ARP table", (c, out) -> showArp(c.device(), out))
		.add(IosCli.EXEC, "show version", "Software and hardware info", (c, out) -> showVersion(c.device(), out))
		.add(IosCli.EXEC, "ping " + IosCli.ARG, "Send echo messages", (c, out) -> ping(c.device(), c.args()[1], out))
		.add(IosCli.EXEC, "traceroute " + IosCli.ARG, "Trace the route to a destination", (c, out) -> traceroute(c.device(), c.args()[1], out))
		.add(IosCli.EXEC, "tracert " + IosCli.ARG, "Same as traceroute", (c, out) -> traceroute(c.device(), c.args()[1], out))
		.add(Mode.PRIVILEGED, "show running-config", "Current configuration", (c, out) -> showRunningConfig(c.device(), out))
		.add(Mode.PRIVILEGED, "clear arp-cache", "Forget learned ARP entries", (c, out) -> c.device().getArp().clear())
		.add(IosCli.CONFIGURE, "interface " + IosCli.ARG, "Configure an interface, e.g. interface g0/0 or g0/0.10",
			(c, out) -> selectInterface(c.device(), c.args()[1], out))
		.add(IosCli.CONFIGURE, "interface " + IosCli.ARG + " " + IosCli.ARG, "",
			(c, out) -> selectInterface(c.device(), c.args()[1] + c.args()[2], out))
		.add(IosCli.CONFIGURE, "no interface " + IosCli.ARG, "Delete a sub-interface", (c, out) -> noInterface(c.device(), c.args()[2], out))
		.add(IosCli.CONFIGURE, "ip route " + IosCli.ARG + " " + IosCli.ARG + " " + IosCli.ARG,
			"Static route: ip route <network> <mask> <next-hop>", (c, out) -> ipRoute(c.device(), c.args(), true, out))
		.add(IosCli.CONFIGURE, "no ip route " + IosCli.ARG + " " + IosCli.ARG + " " + IosCli.ARG,
			"Remove a static route", (c, out) -> ipRoute(c.device(), c.args(), false, out))
		.add(IosCli.CONFIGURE, "access-list " + IosCli.ARG + " " + IosCli.ARG + " " + IosCli.REST,
			"ACL: access-list 1 permit 192.168.1.0 0.0.0.255, or access-list 101 deny tcp any host 10.0.0.5 eq www",
			(c, out) -> accessList(c.device(), c.args(), out))
		.add(IosCli.CONFIGURE, "no access-list " + IosCli.ARG, "Delete an access list", (c, out) -> {
			Integer n = aclNumber(c.args()[2], out);
			if (n != null && !c.device().removeAcl(n)) out.add("% Access list " + n + " doesn't exist");
		})
		.add(IosCli.CONFIGURE, "ip nat inside source list " + IosCli.ARG + " interface " + IosCli.ARG + " overload",
			"PAT: hosts the ACL permits share the interface's address", (c, out) -> natOverload(c.device(), c.args()[5], c.args()[7], true, out))
		.add(IosCli.CONFIGURE, "no ip nat inside source list " + IosCli.ARG + " interface " + IosCli.ARG + " overload",
			"Remove PAT", (c, out) -> natOverload(c.device(), c.args()[6], c.args()[8], false, out))
		.add(IosCli.CONFIGURE, "ip nat inside source static " + IosCli.ARG + " " + IosCli.ARG,
			"Static NAT: ip nat inside source static <inside-ip> <public-ip>", (c, out) -> staticNat(c.device(), c.args()[5], c.args()[6], true, out))
		.add(IosCli.CONFIGURE, "no ip nat inside source static " + IosCli.ARG + " " + IosCli.ARG,
			"Remove a static NAT", (c, out) -> staticNat(c.device(), c.args()[6], c.args()[7], false, out))
		.add(Mode.PRIVILEGED, "clear ip nat translation *", "Forget dynamic NAT translations", (c, out) -> c.device().clearTranslations())
		.add(IosCli.EXEC, "show ip nat translations", "Live NAT translations", (c, out) -> showNatTranslations(c.device(), out))
		.add(IosCli.EXEC, "show access-lists", "Access lists", (c, out) -> showAccessLists(c.device(), out))
		.add(IosCli.EXEC, "show access-lists " + IosCli.ARG, "", (c, out) -> showAccessLists(c.device(), out))
		.add(Mode.PRIVILEGED, "clear access-list counters", "Reset the match counters", (c, out) -> c.device().clearAclCounters())
		.add(IosCli.INTERFACE, "ip access-group " + IosCli.ARG + " " + IosCli.ARG, "Filter traffic: ip access-group 101 in (or out)",
			(c, out) -> accessGroup(c.device(), c.args()[2], c.args()[3], true, out))
		.add(IosCli.INTERFACE, "no ip access-group " + IosCli.ARG + " " + IosCli.ARG, "Stop filtering",
			(c, out) -> accessGroup(c.device(), c.args()[3], c.args()[4], false, out))
		.add(IosCli.INTERFACE, "no ip access-group " + IosCli.ARG, "",
			(c, out) -> accessGroup(c.device(), "0", c.args()[3], false, out))
		.add(Mode.CONFIG_SUBIF, "encapsulation dot1Q " + IosCli.ARG, "Tag this sub-interface with a VLAN: encapsulation dot1Q 10",
			(c, out) -> encapsulation(c.device(), c.args()[2], out))
		.add(IosCli.INTERFACE, "ip address " + IosCli.ARG + " " + IosCli.ARG, "Set the address: ip address <ip> <mask>",
			(c, out) -> ipAddress(c.device(), c.args()[2], c.args()[3], out))
		.add(IosCli.INTERFACE, "no ip address", "Remove the address", (c, out) -> c.device().clearAddress(c.device().getEditingPort()))
		.add(IosCli.INTERFACE, "ip helper-address " + IosCli.ARG, "Relay DHCP requests to a server: ip helper-address <server-ip>",
			(c, out) -> {
				if (!Ipv4.isValid(c.args()[2])) out.add("% Invalid address");
				else c.device().setHelper(c.device().getEditingPort(), c.args()[2]);
			})
		.add(IosCli.INTERFACE, "no ip helper-address", "Stop relaying DHCP", (c, out) -> c.device().setHelper(c.device().getEditingPort(), ""))
		.add(IosCli.INTERFACE, "ip nat inside", "This interface faces the private network",
			(c, out) -> c.device().setNat(c.device().getEditingPort(), RouterBlockEntity.NatSide.INSIDE))
		.add(IosCli.INTERFACE, "ip nat outside", "This interface faces the Internet",
			(c, out) -> c.device().setNat(c.device().getEditingPort(), RouterBlockEntity.NatSide.OUTSIDE))
		.add(IosCli.INTERFACE, "no ip nat inside", "Stop doing NAT on this interface",
			(c, out) -> c.device().setNat(c.device().getEditingPort(), RouterBlockEntity.NatSide.NONE))
		.add(IosCli.INTERFACE, "no ip nat outside", "Stop doing NAT on this interface",
			(c, out) -> c.device().setNat(c.device().getEditingPort(), RouterBlockEntity.NatSide.NONE))
		.add(IosCli.INTERFACE, "shutdown", "Turn the interface off", (c, out) -> setShutdown(c.device(), true, out))
		.add(IosCli.INTERFACE, "no shutdown", "Turn the interface on", (c, out) -> setShutdown(c.device(), false, out));

	static {
		CLI.add(IosCli.CONFIGURE, "telephony-service", "Turn on the call manager for IP phones", (c, out) -> {
			c.device().getTelephony().enabled = true;
			c.device().telephonyChanged();
			c.device().setMode(Mode.CONFIG_TELEPHONY);
		});
		CLI.add(IosCli.CONFIGURE, "no telephony-service", "Turn the call manager off (phones unregister)", (c, out) -> {
			c.device().getTelephony().reset();
			c.device().telephonyChanged();
		});
		CLI.add(Mode.CONFIG_TELEPHONY, "max-ephones " + IosCli.ARG, "How many phones may register, e.g. max-ephones 10",
			(c, out) -> withNumber(c.args()[1], 1, Telephony.MAX_EPHONES, out, n -> {
				c.device().getTelephony().maxEphones = n;
				c.device().telephonyChanged();
			}));
		CLI.add(Mode.CONFIG_TELEPHONY, "max-dn " + IosCli.ARG, "How many directory numbers (ephone-dn) may exist, e.g. max-dn 10",
			(c, out) -> withNumber(c.args()[1], 1, Telephony.MAX_DNS, out, n -> {
				c.device().getTelephony().maxDn = n;
				c.device().telephonyChanged();
			}));
		CLI.add(Mode.CONFIG_TELEPHONY, "ip source-address " + IosCli.ARG + " port " + IosCli.ARG,
			"Where phones register: ip source-address <router-ip> port 2000", (c, out) -> sourceAddress(c.device(), c.args()[2], c.args()[4], out));
		CLI.add(Mode.CONFIG_TELEPHONY, "ip source-address " + IosCli.ARG, "", (c, out) -> sourceAddress(c.device(), c.args()[2], "2000", out));
		CLI.add(Mode.CONFIG_TELEPHONY, "auto assign " + IosCli.ARG + " to " + IosCli.ARG,
			"Give registering phones ephone-dns in this range: auto assign 1 to 10", (c, out) -> {
				Integer from = number(c.args()[2]), to = number(c.args()[4]);
				if (from == null || to == null || from < 1 || to < from) {
					out.add("% Usage: auto assign <first-dn> to <last-dn>");
					return;
				}
				c.device().getTelephony().autoFrom = from;
				c.device().getTelephony().autoTo = to;
				c.device().telephonyChanged();
			});
		CLI.add(Mode.CONFIG_TELEPHONY, "auto-reg-ephone", "(Phones always auto-register here)", (c, out) -> {});
		CLI.add(Mode.CONFIG_TELEPHONY, "create cnf-files", "Build the phones' configuration files", (c, out) ->
			out.add("CNF-FILES: Clock tick for building XML files"));
		CLI.add(IosCli.CONFIGURE, "ephone-dn " + IosCli.ARG, "Create a directory number (a phone line), e.g. ephone-dn 1", (c, out) -> {
			Telephony t = c.device().getTelephony();
			Integer tag = number(c.args()[1]);
			if (tag == null || tag < 1) {
				out.add("% Invalid ephone-dn tag");
				return;
			}
			if (!t.dns.containsKey(tag) && (tag > t.maxDn || t.dns.size() >= t.maxDn)) {
				out.add("% Increase max-dn first (it is " + t.maxDn + "): telephony-service, then max-dn " + Math.max(tag, t.dns.size() + 1));
				return;
			}
			if (!t.dns.containsKey(tag)) {
				t.dns.put(tag, "");
				out.add("%LINK-3-UPDOWN: Interface ephone_dsp DN " + tag + ".1, changed state to up");
			}
			t.editingDn = tag;
			c.device().telephonyChanged();
			c.device().setMode(Mode.CONFIG_EPHONE_DN);
		});
		CLI.add(IosCli.CONFIGURE, "no ephone-dn " + IosCli.ARG, "Delete a directory number", (c, out) -> {
			Integer tag = number(c.args()[2]);
			if (tag == null || !c.device().getTelephony().dns.containsKey(tag)) out.add("% ephone-dn " + c.args()[2] + " doesn't exist");
			else {
				c.device().getTelephony().removeDn(tag);
				c.device().telephonyChanged();
			}
		});
		CLI.add(Mode.CONFIG_EPHONE_DN, "number " + IosCli.ARG, "The phone number for this line, e.g. number 1001", (c, out) -> {
			Telephony t = c.device().getTelephony();
			String n = c.args()[1];
			if (!n.matches("\\d{1,16}")) {
				out.add("% Numbers are digits only, e.g. number 1001");
				return;
			}
			for (var e : t.dns.entrySet()) {
				if (e.getKey() != t.editingDn && e.getValue().equals(n)) {
					out.add("% Number " + n + " is already used by ephone-dn " + e.getKey());
					return;
				}
			}
			t.dns.put(t.editingDn, n);
			c.device().telephonyChanged();
		});
		CLI.add(Mode.CONFIG_EPHONE_DN, "name " + IosCli.ARG, "(Display names aren't shown here)", (c, out) -> {});
		CLI.add(IosCli.EXEC, "show ephone", "Registered IP phones", (c, out) -> showEphone(c.device(), out));
		CLI.add(IosCli.EXEC, "show ephone-dn summary", "Directory numbers", (c, out) -> showEphoneDn(c.device(), out));
		CLI.add(IosCli.EXEC, "show telephony-service", "Call manager settings", (c, out) -> showTelephony(c.device(), out));
	}

	public static final int[] CLOCK_RATES = {1200, 2400, 4800, 9600, 19200, 38400, 56000, 64000, 72000, 125000, 128000,
		148000, 250000, 500000, 800000, 1000000, 1300000, 2000000, 4000000};

	static {
		CLI.add(Mode.CONFIG_IF, "clock rate " + IosCli.ARG, "Clock a serial DCE: clock rate 64000", (c, out) -> {
			RouterBlockEntity r = c.device();
			int port = r.getEditingPort();
			if (!RouterBlockEntity.isSerial(port)) {
				out.add("% Clock rate only applies to serial interfaces");
				return;
			}
			Integer rate = number(c.args()[2]);
			if (rate == null || java.util.Arrays.stream(CLOCK_RATES).noneMatch(x -> x == rate)) {
				out.add("% Invalid clock rate. Pick one of: " + java.util.Arrays.toString(CLOCK_RATES).replaceAll("[\\[\\]]", ""));
				return;
			}
			if (r.serialRole(port).equals("DTE")) {
				out.add("This command applies only to DCE interfaces");
				return;
			}
			r.setClockRate(port, rate);
			if (r.isLinkUp(port)) {
				out.add("%LINEPROTO-5-UPDOWN: Line protocol on Interface " + r.fullIfaceName(port) + ", changed state to up");
			}
		});
		CLI.add(Mode.CONFIG_IF, "no clock rate", "Stop providing the clock", (c, out) -> {
			int port = c.device().getEditingPort();
			if (RouterBlockEntity.isSerial(port)) c.device().setClockRate(port, 0);
		});
		CLI.add(Mode.CONFIG_IF, "encapsulation " + IosCli.ARG, "Serial framing: encapsulation hdlc | ppp", (c, out) -> {
			RouterBlockEntity r = c.device();
			int port = r.getEditingPort();
			String e = c.args()[1].toLowerCase(java.util.Locale.ROOT);
			if (!RouterBlockEntity.isSerial(port)) {
				out.add("% Use encapsulation on serial interfaces, or encapsulation dot1Q <vlan> on a sub-interface");
				return;
			}
			if ("ppp".startsWith(e)) r.setEncapsulation(port, "ppp");
			else if ("hdlc".startsWith(e)) r.setEncapsulation(port, "hdlc");
			else out.add("% Serial encapsulations: hdlc (default) or ppp");
		});
		CLI.add(Mode.CONFIG_IF, "bandwidth " + IosCli.ARG, "Bandwidth in kbit/s (used by routing protocols)", (c, out) -> {});
		CLI.add(IosCli.EXEC, "show controllers " + IosCli.ARG, "Serial cable and clock: show controllers serial0/0/0",
			(c, out) -> showControllers(c.device(), c.args()[2], out));
		CLI.add(IosCli.EXEC, "show controllers " + IosCli.ARG + " " + IosCli.ARG, "",
			(c, out) -> showControllers(c.device(), c.args()[2] + c.args()[3], out));
	}

	private static void showControllers(RouterBlockEntity r, String name, List<String> out) {
		int port = r.parseInterface(name);
		if (port < 0 || !RouterBlockEntity.isSerial(port)) {
			out.add("% show controllers is for serial interfaces, e.g. show controllers serial0/0/0");
			return;
		}
		out.add("Interface " + r.fullIfaceName(port));
		out.add("Hardware is PowerQUICC MPC860");
		String role = r.serialRole(port);
		int rate = r.iface(port).clockRate;
		if (role.isEmpty()) out.add("No serial cable attached");
		else if (role.equals("DCE")) out.add("DCE V.35, " + (rate > 0 ? "clock rate " + rate : "clock rate not set"));
		else out.add("DTE V.35 " + (r.physicalPeer(port) != null && r.isLinkUp(port) ? "TX and RX clocks detected." : "clocks stopped."));
		out.add("idb at 0x81081AC4, driver data structure at 0x81084AC0");
	}

	private static @org.jspecify.annotations.Nullable Integer number(String text) {
		try {
			return Integer.parseInt(text);
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static void withNumber(String text, int min, int max, List<String> out, java.util.function.IntConsumer then) {
		Integer n = number(text);
		if (n == null || n < min || n > max) out.add("% Enter a number from " + min + " to " + max);
		else then.accept(n);
	}

	private static void sourceAddress(RouterBlockEntity r, String ip, String port, List<String> out) {
		Integer p = number(port);
		if (!Ipv4.isValid(ip) || p == null || p < 1 || p > 65535) {
			out.add("% Usage: ip source-address <ip> port <port>");
			return;
		}
		if (!r.ownsIp(ip)) out.add("% Warning: " + ip + " isn't one of this router's addresses, so phones can't register");
		r.getTelephony().sourceAddress = ip;
		r.getTelephony().sourcePort = p;
		r.telephonyChanged();
	}

	private static void showEphone(RouterBlockEntity r, List<String> out) {
		Telephony t = r.getTelephony();
		if (t.ephones.isEmpty()) {
			out.add(t.enabled ? "(No phones registered yet. Phones register with " + (t.sourceAddress.isEmpty() ? "the ip source-address" : t.sourceAddress)
				+ "; they need an IP address and a route to it.)" : "% telephony-service is not configured");
			return;
		}
		for (Telephony.Ephone e : t.ephones) {
			out.add("ephone-" + e.id() + " Mac:" + Mac.dotted(e.mac()) + " TCP socket:[" + (e.id() + 1) + "] activeLine:0 REGISTERED");
			out.add("  button 1: dn " + e.dn() + "  number " + t.numberOf(e) + " CH1   IDLE");
			out.add("");
		}
	}

	private static void showEphoneDn(RouterBlockEntity r, List<String> out) {
		Telephony t = r.getTelephony();
		out.add("PORT       CH   NAME          NUMBER      STATE    EPHONE");
		out.add("========== ==   ============  ==========  =======  ======");
		t.dns.forEach((tag, number) -> {
			Telephony.Ephone owner = t.ephones.stream().filter(e -> e.dn() == tag).findFirst().orElse(null);
			out.add(String.format("50/0/%-5d 1    %-12s  %-10s  %-7s  %s", tag, "", number.isEmpty() ? "-" : number,
				owner == null ? "IDLE" : "UP", owner == null ? "-" : "ephone-" + owner.id()));
		});
	}

	private static void showTelephony(RouterBlockEntity r, List<String> out) {
		Telephony t = r.getTelephony();
		if (!t.enabled) {
			out.add("% telephony-service is not configured");
			return;
		}
		out.add("CONFIG (Version=12.1)");
		out.add("=====================");
		out.add("ip source-address " + (t.sourceAddress.isEmpty() ? "(not set)" : t.sourceAddress) + " port " + t.sourcePort);
		out.add("max-ephones " + t.maxEphones + "  (" + t.ephones.size() + " registered)");
		out.add("max-dn " + t.maxDn + "  (" + t.dns.size() + " configured)");
		out.add(t.autoFrom > 0 ? "auto assign " + t.autoFrom + " to " + t.autoTo : "auto assign (not set)");
	}

	static {
		CLI.add(IosCli.CONFIGURE, "ip dhcp pool " + IosCli.ARG, "Create a DHCP pool on this router, e.g. ip dhcp pool LAN", (c, out) -> {
			c.device().editPool(c.args()[3]);
			c.device().setMode(Mode.CONFIG_DHCP);
		});
		CLI.add(IosCli.CONFIGURE, "no ip dhcp pool " + IosCli.ARG, "Delete a DHCP pool", (c, out) -> {
			if (!c.device().removePool(c.args()[4])) out.add("% Pool " + c.args()[4] + " doesn't exist");
		});
		CLI.add(IosCli.CONFIGURE, "ip dhcp excluded-address " + IosCli.ARG, "Never hand out this address", (c, out) ->
			excludedAddress(c.device(), c.args()[3], c.args()[3], true, out));
		CLI.add(IosCli.CONFIGURE, "ip dhcp excluded-address " + IosCli.ARG + " " + IosCli.ARG,
			"Never hand out a range: ip dhcp excluded-address 192.168.1.1 192.168.1.10", (c, out) ->
			excludedAddress(c.device(), c.args()[3], c.args()[4], true, out));
		CLI.add(IosCli.CONFIGURE, "no ip dhcp excluded-address " + IosCli.ARG, "", (c, out) ->
			excludedAddress(c.device(), c.args()[4], c.args()[4], false, out));
		CLI.add(IosCli.CONFIGURE, "no ip dhcp excluded-address " + IosCli.ARG + " " + IosCli.ARG, "Hand a range out again", (c, out) ->
			excludedAddress(c.device(), c.args()[4], c.args()[5], false, out));
		CLI.add(IosCli.CONFIGURE, "service dhcp", "Turn the DHCP server on (default)", (c, out) -> c.device().setDhcpService(true));
		CLI.add(IosCli.CONFIGURE, "no service dhcp", "Turn the DHCP server off", (c, out) -> c.device().setDhcpService(false));
		CLI.add(Mode.CONFIG_DHCP, "network " + IosCli.ARG + " " + IosCli.ARG, "Addresses to lease: network 192.168.1.0 255.255.255.0",
			(c, out) -> {
				RouterBlockEntity.DhcpPool pool = c.device().editingPool();
				Integer net = Ipv4.parse(c.args()[1]);
				int prefix = c.args()[2].startsWith("/") ? parsePrefix(c.args()[2].substring(1)) : Ipv4.prefixOf(c.args()[2]);
				if (pool == null) return;
				if (net == null || prefix < 0 || prefix > 30) {
					out.add("% Invalid network or mask");
					return;
				}
				pool.network = Ipv4.format(Ipv4.network(net, prefix));
				pool.prefix = prefix;
				c.device().setChanged();
			});
		CLI.add(Mode.CONFIG_DHCP, "default-router " + IosCli.ARG, "Gateway handed to clients: default-router 192.168.1.1",
			(c, out) -> poolField(c.device(), c.args()[1], out, (p, v) -> p.defaultRouter = v));
		CLI.add(Mode.CONFIG_DHCP, "dns-server " + IosCli.ARG, "DNS server handed to clients: dns-server 8.8.8.8",
			(c, out) -> poolField(c.device(), c.args()[1], out, (p, v) -> p.dns = v));
		CLI.add(Mode.CONFIG_DHCP, "domain-name " + IosCli.ARG, "Domain handed to clients", (c, out) -> {
			RouterBlockEntity.DhcpPool pool = c.device().editingPool();
			if (pool != null) {
				pool.domain = c.args()[1];
				c.device().setChanged();
			}
		});
		CLI.add(Mode.CONFIG_DHCP, "no default-router", "", (c, out) -> poolField(c.device(), "", out, (p, v) -> p.defaultRouter = v));
		CLI.add(Mode.CONFIG_DHCP, "no dns-server", "", (c, out) -> poolField(c.device(), "", out, (p, v) -> p.dns = v));
		CLI.add(Mode.CONFIG_DHCP, "lease " + IosCli.REST, "(Leases here never expire)", (c, out) -> {});
		CLI.add(IosCli.EXEC, "show ip dhcp binding", "Addresses this router has leased", (c, out) -> showDhcpBinding(c.device(), out));
		CLI.add(IosCli.EXEC, "show ip dhcp pool", "DHCP pools and how full they are", (c, out) -> showDhcpPool(c.device(), out));
		CLI.add(Mode.PRIVILEGED, "clear ip dhcp binding *", "Forget every lease", (c, out) -> c.device().clearBindings());
	}

	private static int parsePrefix(String s) {
		try {
			return Integer.parseInt(s);
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private static void poolField(RouterBlockEntity r, String value, List<String> out,
								  java.util.function.BiConsumer<RouterBlockEntity.DhcpPool, String> set) {
		RouterBlockEntity.DhcpPool pool = r.editingPool();
		if (pool == null) return;
		if (!value.isEmpty() && !Ipv4.isValid(value)) {
			out.add("% Invalid address");
			return;
		}
		set.accept(pool, value);
		r.setChanged();
	}

	private static void excludedAddress(RouterBlockEntity r, String start, String end, boolean add, List<String> out) {
		if (!Ipv4.isValid(start) || !Ipv4.isValid(end)) {
			out.add("% Invalid address");
			return;
		}
		RouterBlockEntity.Excluded range = new RouterBlockEntity.Excluded(start, end);
		if (Integer.toUnsignedLong(Ipv4.parse(start)) > Integer.toUnsignedLong(Ipv4.parse(end))) {
			out.add("% The first address must come before the last one");
		} else if (add) {
			r.addExcluded(range);
		} else if (!r.removeExcluded(range)) {
			out.add("% That range isn't excluded");
		}
	}

	private static void showDhcpBinding(RouterBlockEntity r, List<String> out) {
		out.add("IP address       Client-ID/Hardware address  Lease expiration   Type       Host");
		for (RouterBlockEntity.Binding b : r.getDhcpBindings().values()) {
			out.add(String.format("%-16s %-27s %-18s %-10s %s", b.ip(), Mac.dotted(b.mac()), "Infinite", "Automatic", b.hostname()));
		}
	}

	private static void showDhcpPool(RouterBlockEntity r, List<String> out) {
		if (r.getDhcpPools().isEmpty()) {
			out.add("(No pools. Example: ip dhcp pool LAN, then network 192.168.1.0 255.255.255.0)");
			return;
		}
		if (!r.isDhcpService()) out.add("% The DHCP service is off (service dhcp turns it on)");
		for (RouterBlockEntity.DhcpPool p : r.getDhcpPools().values()) {
			long leased = r.getDhcpBindings().values().stream().filter(b -> p.covers(b.ip())).count();
			out.add("");
			out.add("Pool " + p.name + " :");
			out.add(" Network            : " + (p.prefix < 0 ? "(not set)" : p.network + "/" + p.prefix));
			out.add(" Default router     : " + (p.defaultRouter.isEmpty() ? "(not set)" : p.defaultRouter));
			out.add(" DNS server         : " + (p.dns.isEmpty() ? "(not set)" : p.dns));
			out.add(" Total addresses    : " + r.poolSize(p));
			out.add(" Leased addresses   : " + leased);
		}
	}

	static {
		SecurityCli.register(CLI);
		RoutingCli.register(CLI);
		InterfacesCli.registerRouter(CLI);
	}

	static String learnedLine(RouterBlockEntity r, com.redstonetracer.net.DynamicRouting.Learned l) {
		return String.format("%-9s%s/%d [%d/%d] via %s, 00:00:%02d, %s", l.code(), l.network(), l.prefix(), l.distance(), l.metric(),
			l.nextHop(), 5 + Math.floorMod(l.network().hashCode(), 20), r.fullIfaceName(l.iface()));
	}

	public static ShellResult execute(RouterBlockEntity router, String line) {
		return CLI.execute(router, line);
	}

	private static void selectInterface(RouterBlockEntity r, String name, List<String> out) {
		int index = r.parseInterface(name, true);
		if (index < 0) {
			out.add("% Invalid interface. This router has GigabitEthernet0/0 to 0/" + (RouterBlockEntity.GIG_PORTS - 1)
				+ " (sub-interfaces like g0/0.10) and Serial0/0/0 to 0/0/" + (RouterBlockEntity.SERIAL_PORTS - 1) + ".");
			return;
		}
		r.setEditingPort(index);
		r.setMode(r.iface(index).isSub() ? Mode.CONFIG_SUBIF : Mode.CONFIG_IF);
	}

	private static void noInterface(RouterBlockEntity r, String name, List<String> out) {
		int index = r.parseInterface(name, false);
		if (index >= 0 && index < RouterBlockEntity.PORTS) {
			out.add("% Physical interfaces can't be deleted (use 'shutdown').");
		} else if (index < 0 || !r.removeSubInterface(index)) {
			out.add("% No such sub-interface: " + name);
		}
	}

	private static void encapsulation(RouterBlockEntity r, String text, List<String> out) {
		int vlan;
		try {
			vlan = Integer.parseInt(text);
		} catch (NumberFormatException e) {
			vlan = -1;
		}
		if (vlan < 1 || vlan > 4094) {
			out.add("% VLAN ids go from 1 to 4094");
			return;
		}
		int index = r.getEditingPort();
		int port = r.iface(index).port;
		for (int i = RouterBlockEntity.PORTS; i < r.ifaceCount(); i++) {
			if (i != index && r.iface(i).port == port && r.iface(i).vlan == vlan) {
				out.add("% VLAN " + vlan + " is already used by " + r.fullIfaceName(i));
				return;
			}
		}
		r.setVlan(index, vlan);
	}

	private static Integer aclNumber(String text, List<String> out) {
		try {
			int n = Integer.parseInt(text);
			if (n >= 1 && n <= 99) return n;
		} catch (NumberFormatException ignored) {
		}
		out.add("% Standard access lists are numbered 1 to 99");
		return null;
	}

	private static Integer anyAclNumber(String text, List<String> out) {
		try {
			int n = Integer.parseInt(text);
			if (n >= 1 && n <= 199) return n;
		} catch (NumberFormatException ignored) {
		}
		out.add("% Access lists are numbered 1 to 99 (standard) or 100 to 199 (extended)");
		return null;
	}

	private static void accessGroup(RouterBlockEntity r, String number, String dir, boolean add, List<String> out) {
		String d = dir.toLowerCase(java.util.Locale.ROOT);
		if (!d.equals("in") && !d.equals("out")) {
			out.add("% Use in or out");
			return;
		}
		int n = 0;
		if (add) {
			Integer parsed = anyAclNumber(number, out);
			if (parsed == null) return;
			n = parsed;
		}
		r.setAccessGroup(r.getEditingPort(), d.equals("in"), n);
		if (add && !r.getAccessLists().containsKey(n)) out.add("% Note: access list " + n + " doesn't exist yet, so everything is allowed");
	}

	private record Spec(String address, String wildcard, int next) {}

	private static Spec spec(String[] t, int i) {
		if (i >= t.length) return null;
		String w = t[i].toLowerCase(java.util.Locale.ROOT);
		if (w.equals("any")) return new Spec("0.0.0.0", "255.255.255.255", i + 1);
		if (w.equals("host")) return i + 1 < t.length && Ipv4.isValid(t[i + 1]) ? new Spec(t[i + 1], "0.0.0.0", i + 2) : null;
		if (!Ipv4.isValid(t[i])) return null;
		if (i + 1 < t.length && Ipv4.isValid(t[i + 1])) return new Spec(t[i], t[i + 1], i + 2);
		return new Spec(t[i], "0.0.0.0", i + 1);
	}

	private static void extendedAcl(RouterBlockEntity r, int n, boolean permit, String[] t, List<String> out) {
		String usage = "% Example: access-list " + n + " permit tcp 192.168.1.0 0.0.0.255 host 10.0.0.5 eq www";
		String proto = t[3].toLowerCase(java.util.Locale.ROOT);
		if (!List.of("ip", "tcp", "udp", "icmp").contains(proto)) {
			out.add("% Protocol must be ip, tcp, udp or icmp");
			return;
		}
		Spec src = spec(t, 4);
		if (src == null) {
			out.add(usage);
			return;
		}
		int i = src.next();
		int srcPort = -1;
		boolean ports = proto.equals("tcp") || proto.equals("udp");
		if (ports && i + 1 < t.length && t[i].equalsIgnoreCase("eq")) {
			srcPort = RouterBlockEntity.AclEntry.portNumber(t[i + 1]);
			if (srcPort < 0) {
				out.add("% Unknown port " + t[i + 1]);
				return;
			}
			i += 2;
		}
		Spec dst = spec(t, i);
		if (dst == null) {
			out.add(usage);
			return;
		}
		i = dst.next();
		int dstPort = -1;
		if (ports && i + 1 < t.length && t[i].equalsIgnoreCase("eq")) {
			dstPort = RouterBlockEntity.AclEntry.portNumber(t[i + 1]);
			if (dstPort < 0) {
				out.add("% Unknown port " + t[i + 1]);
				return;
			}
			i += 2;
		}
		boolean established = false;
		if (i < t.length && t[i].equalsIgnoreCase("established") && proto.equals("tcp")) {
			established = true;
			i++;
		}
		if (i < t.length) {
			out.add("% Didn't understand \"" + t[i] + "\". Only eq ports and established are supported.");
			return;
		}
		r.addAclEntry(n, new RouterBlockEntity.AclEntry(permit, src.address(), src.wildcard(), proto, srcPort, dst.address(), dst.wildcard(),
			dstPort, established));
	}

	private static void accessList(RouterBlockEntity r, String[] args, List<String> out) {
		Integer n = anyAclNumber(args[1], out);
		if (n == null) return;
		String action = args[2].toLowerCase(java.util.Locale.ROOT);
		if (action.equals("remark")) return;
		boolean permit;
		if ("permit".startsWith(action)) permit = true;
		else if ("deny".startsWith(action)) permit = false;
		else {
			out.add("% Use permit or deny");
			return;
		}
		if (n >= 100) {
			if (args.length < 5) {
				out.add("% Example: access-list " + n + " permit tcp any host 10.0.0.5 eq www");
				return;
			}
			extendedAcl(r, n, permit, args, out);
			return;
		}
		if (args.length > 5) {
			out.add("% Standard lists only match the source. For more, use an extended list (100-199).");
			return;
		}
		String address, wildcard;
		if (args.length == 4 && "any".startsWith(args[3].toLowerCase(java.util.Locale.ROOT))) {
			address = "0.0.0.0";
			wildcard = "255.255.255.255";
		} else if (args.length == 4) {
			address = args[3];
			wildcard = "0.0.0.0";
		} else if ("host".startsWith(args[3].toLowerCase(java.util.Locale.ROOT))) {
			address = args[4];
			wildcard = "0.0.0.0";
		} else {
			address = args[3];
			wildcard = args[4];
		}
		if (!Ipv4.isValid(address) || !Ipv4.isValid(wildcard)) {
			out.add("% Invalid address or wildcard. Example: access-list 1 permit 192.168.1.0 0.0.0.255");
			return;
		}
		r.addAclEntry(n, new RouterBlockEntity.AclEntry(permit, address, wildcard));
	}

	private static void natOverload(RouterBlockEntity r, String acl, String iface, boolean add, List<String> out) {
		Integer n = aclNumber(acl, out);
		if (n == null) return;
		int index = r.parseInterface(iface);
		if (index < 0) {
			out.add("% Invalid interface " + iface);
			return;
		}
		if (add) {
			r.addNatOverload(new RouterBlockEntity.NatOverload(n, r.ifaceName(index)));
			if (!r.getAccessLists().containsKey(n)) out.add("% Note: access list " + n + " doesn't exist yet, so nothing is translated.");
			if (r.iface(index).nat != RouterBlockEntity.NatSide.OUTSIDE) {
				out.add("% Note: remember 'ip nat outside' on " + r.fullIfaceName(index) + " and 'ip nat inside' on the LAN side.");
			}
		} else if (!r.removeNatOverload(n)) {
			out.add("%No such NAT rule");
		}
	}

	private static void staticNat(RouterBlockEntity r, String local, String global, boolean add, List<String> out) {
		if (!Ipv4.isValid(local) || !Ipv4.isValid(global)) {
			out.add("% Invalid address");
			return;
		}
		RouterBlockEntity.StaticNat nat = new RouterBlockEntity.StaticNat(local, global);
		if (add) r.addStaticNat(nat);
		else if (!r.removeStaticNat(nat)) out.add("%No such static NAT entry");
	}

	private static void ipAddress(RouterBlockEntity r, String ip, String mask, List<String> out) {
		Integer addr = Ipv4.parse(ip);
		int prefix = Ipv4.prefixOf(mask);
		if (addr == null) {
			out.add("% Invalid IP address: " + ip);
			return;
		}
		if (prefix <= 0) {
			out.add("% Bad mask " + mask + " for address " + ip);
			return;
		}
		if (!Ipv4.isHostAddress(addr, prefix)) {
			out.add("% " + ip + " is a network or broadcast address for mask " + mask);
			return;
		}
		int port = r.getEditingPort();
		if (r.iface(port).isSub() && r.iface(port).vlan == 0) {
			out.add("% Configuring IP routing on a LAN subinterface is only allowed if that subinterface is already");
			out.add("% configured as part of an IEEE 802.1Q vLAN. Use 'encapsulation dot1Q <vlan>' first.");
			return;
		}
		for (int other = 0; other < r.ifaceCount(); other++) {
			RouterBlockEntity.Interface o = r.iface(other);
			if (other == port || !o.hasAddress()) continue;
			int otherPrefix = Math.min(prefix, o.prefix);
			if (Ipv4.inSubnet(ip, o.ip, otherPrefix)) {
				out.add("% " + Ipv4.format(Ipv4.network(addr, prefix)) + " overlaps with " + r.fullIfaceName(other));
				return;
			}
		}
		r.setAddress(port, ip, prefix);
	}

	private static void setShutdown(RouterBlockEntity r, boolean shutdown, List<String> out) {
		int port = r.getEditingPort();
		boolean wasShut = r.iface(port).shutdown;
		r.setShutdown(port, shutdown);
		if (wasShut == shutdown) return;
		String name = r.fullIfaceName(port);
		if (shutdown) {
			out.add("%LINK-5-CHANGED: Interface " + name + ", changed state to administratively down");
		} else if (r.isLinkUp(r.iface(port).port)) {
			out.add("%LINK-5-CHANGED: Interface " + name + ", changed state to up");
			out.add("%LINEPROTO-5-UPDOWN: Line protocol on Interface " + name + ", changed state to up");
		} else {
			out.add("%LINK-3-UPDOWN: Interface " + name + ", changed state to down  (no cable connected)");
		}
	}

	private static void ipRoute(RouterBlockEntity r, String[] args, boolean add, List<String> out) {
		int i = add ? 2 : 3;
		String network = args[i], mask = args[i + 1], nextHop = args[i + 2];
		Integer net = Ipv4.parse(network);
		int prefix = Ipv4.prefixOf(mask);
		if (net == null || prefix < 0) {
			out.add("% Invalid network or mask");
			return;
		}
		if (Ipv4.network(net, prefix) != net) {
			out.add("%Inconsistent address and mask");
			return;
		}
		if (!Ipv4.isValid(nextHop)) {
			out.add("% Invalid next hop address (exit interfaces aren't supported yet; use the next router's IP)");
			return;
		}
		StaticRoute route = new StaticRoute(network, prefix, nextHop);
		if (add) {
			r.addStaticRoute(route);
		} else if (!r.removeStaticRoute(route)) {
			out.add("%No matching route to delete");
		}
	}

	private static String status(RouterBlockEntity r, int index) {
		RouterBlockEntity.Interface i = r.iface(index);
		if (i.shutdown || r.iface(i.port).shutdown) return "administratively down down";
		if (r.isLinkUp(i.port)) return "up                    up";
		return r.physicalPeer(i.port) != null ? "up                    down" : "down                  down";
	}

	private static void showIpInterfaceBrief(RouterBlockEntity r, List<String> out) {
		out.add("Interface              IP-Address      OK? Method Status                Protocol");
		for (int port = 0; port < r.ifaceCount(); port++) {
			String ip = r.ipOn(port);
			out.add(String.format("%-22s %-15s YES %-6s %s", r.fullIfaceName(port), ip == null ? "unassigned" : ip,
				ip == null ? "unset" : "manual", status(r, port)));
		}
	}

	private static void showIpRoute(RouterBlockEntity r, List<String> out) {
		out.add("Codes: L - local, C - connected, S - static, R - RIP, O - OSPF, * - candidate default");
		out.add("");
		IpDevice.Route gateway = r.route("0.0.0.0");
		boolean hasDefault = r.hasUsableDefault() || com.redstonetracer.net.DynamicRouting.routes(r).stream().anyMatch(l -> l.prefix() == 0);
		out.add(!hasDefault || gateway == null ? "Gateway of last resort is not set"
			: "Gateway of last resort is " + gateway.nextHop() + " to network 0.0.0.0");
		out.add("");

		record Line(int network, int prefix, String text) {}
		List<Line> lines = new ArrayList<>();
		for (int port = 0; port < r.ifaceCount(); port++) {
			if (!r.interfaceUp(port)) continue;
			int addr = Ipv4.parse(r.ipOn(port));
			int prefix = r.prefixOn(port);
			int net = Ipv4.network(addr, prefix);
			lines.add(new Line(net, prefix, String.format("C        %s/%d is directly connected, %s", Ipv4.format(net), prefix, r.fullIfaceName(port))));
			lines.add(new Line(addr, 32, String.format("L        %s/32 is directly connected, %s", r.ipOn(port), r.fullIfaceName(port))));
		}
		for (StaticRoute s : r.getStaticRoutes()) {
			if (!r.isUsable(s)) continue;
			String code = s.prefix() == 0 ? "S*   " : "S    ";
			lines.add(new Line(Ipv4.parse(s.network()), s.prefix(),
				String.format("%s    %s/%d [1/0] via %s", code, s.network(), s.prefix(), s.nextHop())));
		}
		for (com.redstonetracer.net.DynamicRouting.Learned l : com.redstonetracer.net.DynamicRouting.routes(r)) {
			if (r.connectedTo(l.network(), l.prefix())) continue;
			if (r.getStaticRoutes().stream().anyMatch(s -> s.prefix() == l.prefix() && s.network().equals(l.network()) && r.isUsable(s))) continue;
			if (r.connectedPortFor(l.nextHop()) < 0) continue;
			lines.add(new Line(Ipv4.parse(l.network()), l.prefix(), learnedLine(r, l)));
		}
		lines.sort(Comparator.comparingLong((Line l) -> Integer.toUnsignedLong(l.network())).thenComparingInt(Line::prefix));
		for (Line l : lines) out.add(l.text());
	}

	private static void showArp(RouterBlockEntity r, List<String> out) {
		out.add("Protocol  Address          Age (min)  Hardware Addr   Type   Interface");
		for (int port = 0; port < r.ifaceCount(); port++) {
			if (r.interfaceUp(port)) {
				out.add(String.format("Internet  %-16s %9s  %-15s ARPA   %s", r.ipOn(port), "-", Mac.dotted(r.macOn(port)), r.fullIfaceName(port)));
			}
		}
		for (Map.Entry<String, RouterBlockEntity.ArpEntry> e : r.getArp().entrySet()) {
			int index = e.getValue().port();
			out.add(String.format("Internet  %-16s %9s  %-15s ARPA   %s", e.getKey(), "0", Mac.dotted(e.getValue().mac()),
				index < r.ifaceCount() ? r.fullIfaceName(index) : "?"));
		}
	}

	private static void showVersion(RouterBlockEntity r, List<String> out) {
		out.add("Redstone Tracer IOS Software, RT-1941 Software, Version 1.0");
		out.add(RouterBlockEntity.GIG_PORTS + " Gigabit Ethernet interfaces");
		out.add(RouterBlockEntity.SERIAL_PORTS + " Low-speed serial(sync/async) network interface(s)");
		out.add("Base ethernet MAC Address : " + Mac.dotted(r.getMac()));
	}

	private static void showRunningConfig(RouterBlockEntity r, List<String> out) {
		out.add("Building configuration...");
		out.add("");
		if (r.security().encryptPasswords) out.add("service password-encryption");
		out.add("hostname " + r.getHostname());
		out.add("!");
		r.security().globalConfig().forEach(out::add);
		if (!r.security().globalConfig().isEmpty()) out.add("!");
		CdpCli.globalConfig(r.cdp()).forEach(out::add);
		for (int index = 0; index < r.ifaceCount(); index++) {
			RouterBlockEntity.Interface i = r.iface(index);
			out.add("interface " + r.fullIfaceName(index));
			if (i.isSub() && i.vlan != 0) out.add(" encapsulation dot1Q " + i.vlan);
			if (RouterBlockEntity.isSerial(index) && i.encapsulation.equals("ppp")) out.add(" encapsulation ppp");
			out.add(i.hasAddress() ? " ip address " + i.ip + " " + Ipv4.format(Ipv4.maskOf(i.prefix)) : " no ip address");
			if (!i.helper.isEmpty()) out.add(" ip helper-address " + i.helper);
			if (i.nat == RouterBlockEntity.NatSide.INSIDE) out.add(" ip nat inside");
			if (i.nat == RouterBlockEntity.NatSide.OUTSIDE) out.add(" ip nat outside");
			if (i.aclIn != 0) out.add(" ip access-group " + i.aclIn + " in");
			if (i.aclOut != 0) out.add(" ip access-group " + i.aclOut + " out");
			if (RouterBlockEntity.isSerial(index) && i.clockRate > 0) out.add(" clock rate " + i.clockRate);
			if (!i.isSub()) CdpCli.interfaceConfig(r.cdp(), i.port).forEach(out::add);
			if (i.shutdown) out.add(" shutdown");
			out.add("!");
		}
		r.getExcludedAddresses().forEach(e -> out.add("ip dhcp excluded-address " + e.start() + (e.start().equals(e.end()) ? "" : " " + e.end())));
		for (RouterBlockEntity.DhcpPool p : r.getDhcpPools().values()) {
			out.add("ip dhcp pool " + p.name);
			if (p.prefix >= 0) out.add(" network " + p.network + " " + Ipv4.format(Ipv4.maskOf(p.prefix)));
			if (!p.defaultRouter.isEmpty()) out.add(" default-router " + p.defaultRouter);
			if (!p.dns.isEmpty()) out.add(" dns-server " + p.dns);
			if (!p.domain.isEmpty()) out.add(" domain-name " + p.domain);
			out.add("!");
		}
		if (!r.isDhcpService()) out.add("no service dhcp");
		for (RouterBlockEntity.NatOverload n : r.getNatOverloads()) {
			out.add("ip nat inside source list " + n.acl() + " interface " + n.iface() + " overload");
		}
		for (RouterBlockEntity.StaticNat n : r.getStaticNats()) {
			out.add("ip nat inside source static " + n.local() + " " + n.global());
		}
		for (StaticRoute s : r.getStaticRoutes()) {
			out.add("ip route " + s.network() + " " + Ipv4.format(Ipv4.maskOf(s.prefix())) + " " + s.nextHop());
		}
		out.add("!");
		r.getAccessLists().forEach((n, entries) -> {
			for (RouterBlockEntity.AclEntry e : entries) out.add("access-list " + n + (e.permit() ? " permit " : " deny ") + e.describe());
		});
		out.add("!");
		r.routing().runningConfig().forEach(out::add);
		r.getTelephony().runningConfig().forEach(out::add);
		r.security().lineConfig().forEach(out::add);
		out.add("end");
	}

	private static void showNatTranslations(RouterBlockEntity r, List<String> out) {
		out.add("Pro  Inside global         Inside local          Outside local         Outside global");
		for (RouterBlockEntity.StaticNat s : r.getStaticNats()) {
			out.add(String.format("---  %-21s %-21s %-21s %s", s.global(), s.local(), "---", "---"));
		}
		int port = 1024;
		for (RouterBlockEntity.NatEntry e : r.getTranslations()) {
			if (e.isStatic()) continue;
			String suffix = ":" + (port++);
			out.add(String.format("tcp  %-21s %-21s %-21s %s", e.global() + suffix, e.local() + suffix, e.outside() + ":80", e.outside() + ":80"));
		}
	}

	private static void showAccessLists(RouterBlockEntity r, List<String> out) {
		if (r.getAccessLists().isEmpty()) {
			out.add("(No access lists. Example: access-list 1 permit 192.168.1.0 0.0.0.255, or access-list 101 deny tcp any any eq telnet)");
			return;
		}
		r.getAccessLists().forEach((n, entries) -> {
			out.add((n >= 100 ? "Extended" : "Standard") + " IP access list " + n);
			int seq = 10;
			for (RouterBlockEntity.AclEntry e : entries) {
				int hits = r.aclHits(n, e);
				out.add("    " + seq + " " + (e.permit() ? "permit " : "deny ") + e.describe() + (hits > 0 ? " (" + hits + " match" + (hits == 1 ? ")" : "es)") : ""));
				seq += 10;
			}
		});
	}

	private static void ping(RouterBlockEntity r, String target, List<String> out) {
		if (!Ipv4.isValid(target)) {
			out.add("% Unrecognized host or address, or protocol not running.");
			return;
		}
		out.add("Type escape sequence to abort.");
		out.add("Sending 5, 100-byte ICMP Echos to " + target + ", timeout is 2 seconds:");

		IpDevice.Route route = r.route(target);
		boolean needsArp = route != null && !r.ownsIp(target) && r.arpLookup(route.nextHop()) == null;

		StringBuilder marks = new StringBuilder();
		List<Double> times = new ArrayList<>();
		String why = null;
		for (int i = 0; i < 5; i++) {
			NetworkSimulator.Echo echo = NetworkSimulator.echo(r, target);
			if (why == null) why = echo.reason();
			switch (echo.status()) {
				case REPLY -> {
					if (i == 0 && needsArp) {
						marks.append('.');
					} else {
						marks.append('!');
						times.add(echo.timeMs());
					}
				}
				case HOST_UNREACHABLE, NET_UNREACHABLE -> marks.append('U');
				default -> marks.append('.');
			}
		}
		out.add(marks.toString());
		int ok = times.size();
		String line = "Success rate is " + (ok * 20) + " percent (" + ok + "/5)";
		if (ok > 0) {
			long min = Math.round(times.stream().mapToDouble(d -> d).min().orElse(0));
			long max = Math.round(times.stream().mapToDouble(d -> d).max().orElse(0));
			long avg = Math.round(times.stream().mapToDouble(d -> d).average().orElse(0));
			line += ", round-trip min/avg/max = " + min + "/" + avg + "/" + max + " ms";
		}
		out.add(line);
		if (ok < 5 && !(ok == 4 && needsArp)) LinuxShell.explain(why, out);
	}

	private static void traceroute(RouterBlockEntity r, String target, List<String> out) {
		if (!Ipv4.isValid(target)) {
			out.add("% Unrecognized host or address, or protocol not running.");
			return;
		}
		out.add("Type escape sequence to abort.");
		out.add("Tracing the route to " + target);
		List<NetworkSimulator.TraceHop> hops = NetworkSimulator.trace(r, target);
		if (hops == null) {
			out.add("  1  *  *  *   (no route to " + target + ")");
			LinuxShell.explain(NetworkSimulator.noRoute(r, target), out);
			return;
		}
		for (NetworkSimulator.TraceHop hop : hops) {
			long ms = Math.max(0, Math.round(hop.timeMs()));
			String text = switch (hop.kind()) {
				case HOP, DESTINATION -> hop.ip() + " " + ms + " msec " + ms + " msec " + ms + " msec";
				case HOST_UNREACHABLE -> hop.ip() + " !H  !H  !H";
				case NET_UNREACHABLE -> hop.ip() + " !N  !N  !N";
				case TIMEOUT -> "*  *  *";
			};
			out.add(String.format("%3d %s", hop.ttl(), text));
		}
		NetworkSimulator.TraceHop last = hops.isEmpty() ? null : hops.getLast();
		if (last != null && last.kind() != NetworkSimulator.TraceKind.DESTINATION && last.kind() != NetworkSimulator.TraceKind.HOP) {
			LinuxShell.explain(last.reason(), out);
		}
	}
}
