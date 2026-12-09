package com.redstonetracer.shell;

import com.redstonetracer.service.PortSecurity;
import com.redstonetracer.block.entity.SwitchBlockEntity;
import com.redstonetracer.block.entity.SwitchBlockEntity.MacEntry;
import com.redstonetracer.net.Mac;
import com.redstonetracer.shell.IosCli.Mode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class SwitchCli {
	private SwitchCli() {}

	private static final IosCli<SwitchBlockEntity> CLI = new IosCli<SwitchBlockEntity>()
		.addStandardCommands()
		.add(IosCli.EXEC, "show interfaces status", "Port status for every interface", (c, out) -> showInterfacesStatus(c.device(), out))
		.add(IosCli.EXEC, "show interfaces trunk", "Trunk ports and the VLANs they carry", (c, out) -> showTrunks(c.device(), out))
		.add(IosCli.EXEC, "show vlan brief", "VLANs and their access ports", (c, out) -> showVlanBrief(c.device(), out))
		.add(IosCli.EXEC, "show vlan", "VLANs and their access ports", (c, out) -> showVlanBrief(c.device(), out))
		.add(IosCli.EXEC, "show mac address-table", "Learned MAC addresses", (c, out) -> showMacTable(c.device(), out))
		.add(IosCli.EXEC, "show version", "Software and hardware info", (c, out) -> showVersion(c.device(), out))
		.add(Mode.PRIVILEGED, "show running-config", "Current configuration", (c, out) -> showRunningConfig(c.device(), out))
		.add(Mode.PRIVILEGED, "clear mac address-table dynamic", "Forget learned MAC addresses", (c, out) -> c.device().getMacTable().clear())
		.add(IosCli.CONFIGURE, "vlan " + IosCli.ARG, "Create a VLAN and configure it, e.g. vlan 10",
			(c, out) -> vlan(c.device(), c.args()[1], out))
		.add(IosCli.CONFIGURE, "no vlan " + IosCli.ARG, "Delete a VLAN", (c, out) -> noVlan(c.device(), c.args()[2], out))
		.add(Mode.CONFIG_VLAN, "name " + IosCli.ARG, "Name the VLAN, e.g. name Sales", (c, out) -> {
			String name = c.args()[1];
			if (name.length() > 32) out.add("% VLAN names can be up to 32 characters");
			else c.device().nameVlan(c.device().getEditingVlan(), name);
		})
		.add(IosCli.INTERFACE, "shutdown", "Turn the port off", (c, out) -> setShutdown(c.device(), true, out))
		.add(IosCli.INTERFACE, "no shutdown", "Turn the port on", (c, out) -> setShutdown(c.device(), false, out))
		.add(IosCli.INTERFACE, "switchport mode access", "Carry one VLAN, untagged (for PCs, servers, APs)",
			(c, out) -> eachPort(c.device(), port -> c.device().setTrunk(port, false)))
		.add(IosCli.INTERFACE, "switchport mode trunk", "Carry every VLAN, tagged (to switches and routers)",
			(c, out) -> eachPort(c.device(), port -> c.device().setTrunk(port, true)))
		.add(IosCli.INTERFACE, "switchport access vlan " + IosCli.ARG, "Put the port in a VLAN, e.g. switchport access vlan 10",
			(c, out) -> withVlan(c.args()[3], out, vlan -> {
				if (!c.device().getVlans().containsKey(vlan)) out.add("% Access VLAN does not exist. Creating vlan " + vlan);
				eachPort(c.device(), port -> c.device().setAccessVlan(port, vlan));
			}))
		.add(IosCli.INTERFACE, "no switchport access vlan", "Put the port back in VLAN 1",
			(c, out) -> eachPort(c.device(), port -> c.device().setAccessVlan(port, 1)))
		.add(IosCli.INTERFACE, "switchport trunk native vlan " + IosCli.ARG, "The VLAN a trunk carries untagged (default 1)",
			(c, out) -> withVlan(c.args()[4], out, vlan -> eachPort(c.device(), port -> c.device().setNativeVlan(port, vlan))))
		.add(IosCli.INTERFACE, "no switchport trunk native vlan", "Native VLAN back to 1",
			(c, out) -> eachPort(c.device(), port -> c.device().setNativeVlan(port, 1)))
		.add(IosCli.INTERFACE, "switchport trunk encapsulation dot1q", "Use 802.1Q tagging (the only kind supported)", (c, out) -> {})
		.add(IosCli.INTERFACE, "switchport trunk allowed vlan " + IosCli.ARG, "VLANs the trunk carries: 1,10,20-30, all or none",
			(c, out) -> allowed(c.device(), "set", c.args()[4], out))
		.add(IosCli.INTERFACE, "switchport trunk allowed vlan " + IosCli.ARG + " " + IosCli.ARG, "add, remove or except VLANs, e.g. add 30",
			(c, out) -> allowed(c.device(), c.args()[4], c.args()[5], out))
		.add(IosCli.INTERFACE, "no switchport trunk allowed vlan", "The trunk carries every VLAN again",
			(c, out) -> eachPort(c.device(), port -> c.device().setAllowedVlans(port, null)))
		.add(IosCli.INTERFACE, "switchport voice vlan " + IosCli.ARG, "VLAN for an IP phone's voice traffic, e.g. switchport voice vlan 20",
			(c, out) -> withVlan(c.args()[3], out, vlan -> {
				if (!c.device().getVlans().containsKey(vlan)) out.add("% Voice VLAN does not exist. Creating vlan " + vlan);
				eachPort(c.device(), port -> c.device().setVoiceVlan(port, vlan));
			}))
		.add(IosCli.INTERFACE, "no switchport voice vlan", "Remove the voice VLAN",
			(c, out) -> eachPort(c.device(), port -> c.device().setVoiceVlan(port, 0)))
		.add(IosCli.INTERFACE, "speed " + IosCli.ARG, "(Ports always auto-negotiate here)",
			(c, out) -> out.add("% Note: Redstone Tracer ports always auto-negotiate the fastest speed both ends support."))
		.add(IosCli.INTERFACE, "duplex " + IosCli.ARG, "(Ports always run full duplex here)", (c, out) -> {});

	static {
		StringBuilder pattern = new StringBuilder("interface");
		for (int words = 1; words <= 8; words++) {
			pattern.append(' ').append(IosCli.ARG);
			CLI.add(IosCli.CONFIGURE, pattern.toString(), words == 1 ? "Configure a port (interface fa0/1) or several (interface range fa0/1 - 12)" : "",
				(c, out) -> selectInterface(c.device(), c.args(), out));
		}
	}

	static {
		SecurityCli.register(CLI);
		StpCli.register(CLI);
		InterfacesCli.registerSwitch(CLI);
		EtherChannelCli.register(CLI);
		CLI.add(IosCli.INTERFACE, "switchport port-security", "Only let known MAC addresses use this port", (c, out) ->
			eachSecure(c.device(), out, ps -> ps.enabled = true));
		CLI.add(IosCli.INTERFACE, "no switchport port-security", "Turn port security off", (c, out) ->
			eachSecure(c.device(), out, PortSecurity::disable));
		CLI.add(IosCli.INTERFACE, "switchport port-security maximum " + IosCli.ARG, "How many MACs may use the port, e.g. maximum 2",
			(c, out) -> {
				int max;
				try {
					max = Integer.parseInt(c.args()[3]);
				} catch (NumberFormatException e) {
					max = -1;
				}
				if (max < 1 || max > 132) {
					out.add("% Maximum goes from 1 to 132");
					return;
				}
				int value = max;
				eachSecure(c.device(), out, ps -> ps.maximum = value);
			});
		CLI.add(IosCli.INTERFACE, "switchport port-security mac-address sticky", "Remember the MACs it learns (saved in the config)",
			(c, out) -> eachSecure(c.device(), out, ps -> ps.setSticky(true)));
		CLI.add(IosCli.INTERFACE, "no switchport port-security mac-address sticky", "Forget sticky MACs",
			(c, out) -> eachSecure(c.device(), out, ps -> ps.setSticky(false)));
		CLI.add(IosCli.INTERFACE, "switchport port-security mac-address " + IosCli.ARG, "Allow one MAC: mac-address 0200.1234.5678",
			(c, out) -> {
				String mac = Mac.parse(c.args()[3]);
				if (mac == null) {
					out.add("% Invalid MAC address (e.g. 0200.1234.5678)");
					return;
				}
				eachSecure(c.device(), out, ps -> {
					ps.dynamicMacs.remove(mac);
					ps.staticMacs.add(mac);
				});
			});
		CLI.add(IosCli.INTERFACE, "switchport port-security mac-address sticky " + IosCli.ARG, "", (c, out) -> {
			String mac = Mac.parse(c.args()[4]);
			if (mac == null) {
				out.add("% Invalid MAC address (e.g. 0200.1234.5678)");
				return;
			}
			eachSecure(c.device(), out, ps -> {
				ps.sticky = true;
				ps.dynamicMacs.remove(mac);
				ps.stickyMacs.add(mac);
			});
		});
		CLI.add(IosCli.INTERFACE, "no switchport port-security mac-address " + IosCli.ARG, "", (c, out) -> {
			String mac = Mac.parse(c.args()[4]);
			if (mac != null) eachSecure(c.device(), out, ps -> {
				ps.staticMacs.remove(mac);
				ps.stickyMacs.remove(mac);
			});
		});
		CLI.add(IosCli.INTERFACE, "switchport port-security violation " + IosCli.ARG, "What to do with a stranger: shutdown, restrict or protect",
			(c, out) -> {
				PortSecurity.Violation v = switch (c.args()[3].toLowerCase(java.util.Locale.ROOT)) {
					case "shutdown" -> PortSecurity.Violation.SHUTDOWN;
					case "restrict" -> PortSecurity.Violation.RESTRICT;
					case "protect" -> PortSecurity.Violation.PROTECT;
					default -> null;
				};
				if (v == null) out.add("% Use shutdown, restrict or protect");
				else eachSecure(c.device(), out, ps -> ps.violation = v);
			});
		CLI.add(IosCli.EXEC, "show port-security", "Ports with port security", (c, out) -> showPortSecurity(c.device(), out));
		CLI.add(IosCli.EXEC, "show port-security address", "Secure MAC addresses", (c, out) -> showSecureAddresses(c.device(), out));
		CLI.add(IosCli.EXEC, "show port-security interface " + IosCli.ARG, "Port security on one port",
			(c, out) -> showPortSecurityInterface(c.device(), c.args()[3], out));
		CLI.add(Mode.PRIVILEGED, "errdisable recovery cause psecure-violation", "(Use shutdown then no shutdown to bring the port back)",
			(c, out) -> {});
	}

	private static void allowed(SwitchBlockEntity sw, String how, String list, List<String> out) {
		java.util.BitSet given = com.redstonetracer.net.VlanList.parse(list);
		String verb = how.toLowerCase(Locale.ROOT);
		boolean set = verb.equals("set");
		if (given == null || (!set && (list.equalsIgnoreCase("all") || list.equalsIgnoreCase("none")))) {
			out.add("% Give VLANs like 10 or 1,10,20-30" + (set ? " (or all, or none)" : ""));
			return;
		}
		if (!set && !"add".startsWith(verb) && !"remove".startsWith(verb) && !"except".startsWith(verb)) {
			out.add("% Use add, remove or except, e.g. switchport trunk allowed vlan add 30");
			return;
		}
		for (int port : sw.getEditingPorts()) {
			java.util.BitSet next = sw.allowedVlans(port);
			if (set) {
				next = given;
			} else if ("add".startsWith(verb)) {
				next.or(given);
			} else if ("remove".startsWith(verb)) {
				next.andNot(given);
			} else {
				next = com.redstonetracer.net.VlanList.parse("all");
				next.andNot(given);
			}
			sw.setAllowedVlans(port, next);
		}
	}

	private static void eachSecure(SwitchBlockEntity sw, List<String> out, java.util.function.Consumer<PortSecurity> change) {
		for (int port : sw.getEditingPorts()) {
			if (sw.isTrunk(port)) {
				out.add("% Command rejected: " + sw.fullPortName(port) + " is a trunk port.");
				continue;
			}
			change.accept(sw.portSecurity(port));
			sw.portSecurityChanged(port);
		}
	}

	private static void showPortSecurity(SwitchBlockEntity sw, List<String> out) {
		out.add("Secure Port  MaxSecureAddr  CurrentAddr  SecurityViolation  Security Action");
		out.add("               (Count)       (Count)          (Count)");
		out.add("---------------------------------------------------------------------------");
		int total = 0;
		for (int port = 0; port < SwitchBlockEntity.PORTS; port++) {
			PortSecurity ps = sw.portSecurity(port);
			if (!ps.enabled) continue;
			total += ps.secureCount();
			out.add(String.format("%11s %14d %12d %18d %16s", sw.portName(port), ps.maximum, ps.secureCount(), ps.violations,
				ps.violation.name().charAt(0) + ps.violation.name().substring(1).toLowerCase(java.util.Locale.ROOT)));
		}
		out.add("---------------------------------------------------------------------------");
		out.add("Total Addresses in System : " + total);
	}

	private static void showSecureAddresses(SwitchBlockEntity sw, List<String> out) {
		out.add("          Secure Mac Address Table");
		out.add("-----------------------------------------------------------------");
		out.add("Vlan    Mac Address       Type                     Ports");
		out.add("----    -----------       ----                     -----");
		for (int port = 0; port < SwitchBlockEntity.PORTS; port++) {
			PortSecurity ps = sw.portSecurity(port);
			if (!ps.enabled) continue;
			int vlan = sw.getAccessVlan(port);
			for (String m : ps.staticMacs) out.add(String.format("%4d    %-17s %-24s %s", vlan, Mac.dotted(m), "SecureConfigured", sw.portName(port)));
			for (String m : ps.stickyMacs) out.add(String.format("%4d    %-17s %-24s %s", vlan, Mac.dotted(m), "SecureSticky", sw.portName(port)));
			for (String m : ps.dynamicMacs) out.add(String.format("%4d    %-17s %-24s %s", vlan, Mac.dotted(m), "SecureDynamic", sw.portName(port)));
		}
	}

	private static void showPortSecurityInterface(SwitchBlockEntity sw, String name, List<String> out) {
		int port = sw.parseInterface(name);
		if (port < 0 || port >= SwitchBlockEntity.PORTS) {
			out.add("% Invalid interface " + name);
			return;
		}
		PortSecurity ps = sw.portSecurity(port);
		String v = ps.violation.name().charAt(0) + ps.violation.name().substring(1).toLowerCase(java.util.Locale.ROOT);
		out.add("Port Security              : " + (ps.enabled ? "Enabled" : "Disabled"));
		out.add("Port Status                : " + (!ps.enabled ? "Secure-down" : ps.errDisabled ? "Secure-shutdown" : "Secure-up"));
		out.add("Violation Mode             : " + v);
		out.add("Maximum MAC Addresses      : " + ps.maximum);
		out.add("Total MAC Addresses        : " + ps.secureCount());
		out.add("Configured MAC Addresses   : " + ps.staticMacs.size());
		out.add("Sticky MAC Addresses       : " + ps.stickyMacs.size());
		out.add("Last Source Address:Vlan   : " + (ps.lastViolator.isEmpty() ? "0000.0000.0000:0" : Mac.dotted(ps.lastViolator) + ":" + sw.getAccessVlan(port)));
		out.add("Security Violation Count   : " + ps.violations);
	}

	public static ShellResult execute(SwitchBlockEntity sw, String line) {
		return CLI.execute(sw, line);
	}

	private interface PortAction { void apply(int port); }

	private static void eachPort(SwitchBlockEntity sw, PortAction action) {
		for (int port : sw.getEditingPorts()) action.apply(port);
	}

	private static void withVlan(String text, List<String> out, java.util.function.IntConsumer then) {
		int vlan = parseVlan(text);
		if (vlan < 0) out.add("% VLAN ids go from 1 to " + SwitchBlockEntity.MAX_VLAN);
		else then.accept(vlan);
	}

	private static int parseVlan(String text) {
		try {
			int vlan = Integer.parseInt(text);
			return vlan >= 1 && vlan <= SwitchBlockEntity.MAX_VLAN ? vlan : -1;
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private static void selectInterface(SwitchBlockEntity sw, String[] args, List<String> out) {
		String first = args[1].toLowerCase(Locale.ROOT);
		boolean range = "range".startsWith(first) && args.length > 2;
		String rest = String.join(" ", java.util.Arrays.copyOfRange(args, range ? 2 : 1, args.length));
		if (!range) {
			int group = EtherChannelCli.portChannel(rest);
			if (group == 0) {
				out.add("% Port-channel numbers go from 1 to " + com.redstonetracer.net.EtherChannel.MAX_GROUP);
				return;
			}
			if (group > 0) {
				int[] members = EtherChannelCli.members(sw, group);
				if (members.length == 0) {
					out.add("% Port-channel" + group + " has no ports yet: add them with channel-group " + group + " mode active");
					return;
				}
				sw.setEditingPorts(members);
				sw.setMode(Mode.CONFIG_IF_RANGE);
				return;
			}
			int port = sw.parseInterface(rest);
			if (port < 0) {
				out.add("% Invalid interface. This switch has FastEthernet0/1 to 0/" + SwitchBlockEntity.FAST_PORTS
					+ " and GigabitEthernet0/1 to 0/" + SwitchBlockEntity.GIG_PORTS + ".");
				return;
			}
			sw.setEditingPorts(port);
			sw.setMode(Mode.CONFIG_IF);
			return;
		}
		Set<Integer> ports = parseRange(sw, rest);
		if (ports == null) {
			out.add("% Invalid range. Example: interface range fa0/1 - 12   or   interface range fa0/1-4, fa0/7");
			return;
		}
		sw.setEditingPorts(ports.stream().mapToInt(Integer::intValue).toArray());
		sw.setMode(Mode.CONFIG_IF_RANGE);
	}

	private static Set<Integer> parseRange(SwitchBlockEntity sw, String text) {
		Set<Integer> ports = new LinkedHashSet<>();
		for (String part : text.split(",")) {
			String p = part.strip();
			if (p.isEmpty()) continue;
			int dash = p.indexOf('-');
			String start = (dash < 0 ? p : p.substring(0, dash)).strip();
			int from = sw.parseInterface(start);
			if (from < 0) return null;
			int to = from;
			if (dash >= 0) {
				String end = p.substring(dash + 1).strip();
				if (!end.matches("\\d+")) return null;
				to = sw.parseInterface(start.replaceFirst("\\d+$", end));
				if (to < from) return null;
			}
			for (int i = from; i <= to; i++) ports.add(i);
		}
		return ports.isEmpty() ? null : ports;
	}

	private static void vlan(SwitchBlockEntity sw, String text, List<String> out) {
		List<Integer> ids = new ArrayList<>();
		for (String part : text.split(",")) {
			int vlan = parseVlan(part.strip());
			if (vlan < 0) {
				out.add("% VLAN ids go from 1 to " + SwitchBlockEntity.MAX_VLAN);
				return;
			}
			ids.add(vlan);
		}
		ids.forEach(sw::createVlan);
		sw.setEditingVlan(ids.getLast());
		sw.setMode(Mode.CONFIG_VLAN);
	}

	private static void noVlan(SwitchBlockEntity sw, String text, List<String> out) {
		int vlan = parseVlan(text);
		if (vlan == 1) {
			out.add("%Default VLAN 1 may not be deleted.");
		} else if (vlan < 0 || !sw.deleteVlan(vlan)) {
			out.add("% VLAN " + text + " doesn't exist.");
		}
	}

	private static void setShutdown(SwitchBlockEntity sw, boolean off, List<String> out) {
		for (int port : sw.getEditingPorts()) {
			if (sw.isShutdown(port) == off && !(sw.isErrDisabled(port) && !off)) continue;
			sw.setShutdown(port, off);
			String name = sw.fullPortName(port);
			if (off) {
				out.add("%LINK-5-CHANGED: Interface " + name + ", changed state to administratively down");
			} else if (sw.isLinkUp(port)) {
				out.add("%LINK-5-CHANGED: Interface " + name + ", changed state to up");
				out.add("%LINEPROTO-5-UPDOWN: Line protocol on Interface " + name + ", changed state to up");
			} else {
				out.add("%LINK-3-UPDOWN: Interface " + name + ", changed state to down");
			}
		}
	}

	private static void showInterfacesStatus(SwitchBlockEntity sw, List<String> out) {
		out.add("Port      Status       Vlan  Duplex  Speed  Type");
		for (int port = 0; port < SwitchBlockEntity.PORTS; port++) {
			boolean up = sw.isLinkUp(port);
			String status = sw.isShutdown(port) ? "disabled" : sw.isErrDisabled(port) ? "err-disabled" : sw.isInactive(port) ? "inactive" : up ? "connected" : "notconnect";
			String vlan = sw.isTrunk(port) ? "trunk" : String.valueOf(sw.getAccessVlan(port));
			int speed = sw.linkSpeed(port);
			out.add(String.format("%-9s %-12s %-5s %-7s %-6s %s", sw.portName(port), status, vlan,
				up ? "a-full" : "auto", up ? "a-" + speed : "auto",
				SwitchBlockEntity.isGigabit(port) ? "10/100/1000BaseTX" : "10/100BaseTX"));
		}
	}

	private static void showVlanBrief(SwitchBlockEntity sw, List<String> out) {
		out.add("VLAN Name                             Status    Ports");
		out.add("---- -------------------------------- --------- -------------------------------");
		for (Map.Entry<Integer, String> v : sw.getVlans().entrySet()) {
			List<String> ports = new ArrayList<>();
			for (int port = 0; port < SwitchBlockEntity.PORTS; port++) {
				if (!sw.isTrunk(port) && sw.getAccessVlan(port) == v.getKey()) ports.add(sw.portName(port));
			}
			String head = String.format("%-4d %-32s %-9s ", v.getKey(), v.getValue(), "active");
			if (ports.isEmpty()) {
				out.add(head);
				continue;
			}
			for (int i = 0; i < ports.size(); i += 4) {
				String chunk = String.join(", ", ports.subList(i, Math.min(ports.size(), i + 4)));
				if (i + 4 < ports.size()) chunk += ",";
				out.add((i == 0 ? head : " ".repeat(head.length())) + chunk);
			}
		}
	}

	private static void showTrunks(SwitchBlockEntity sw, List<String> out) {
		List<Integer> trunks = new ArrayList<>();
		for (int port = 0; port < SwitchBlockEntity.PORTS; port++) if (sw.isTrunk(port)) trunks.add(port);
		if (trunks.isEmpty()) {
			out.add("(No trunk ports. Make one with: interface gi0/1, then switchport mode trunk)");
			return;
		}
		out.add("Port        Mode         Encapsulation  Status        Native vlan");
		for (int port : trunks) {
			out.add(String.format("%-11s %-12s %-14s %-13s %d", sw.portName(port), "on", "802.1q",
				sw.isLinkUp(port) ? "trunking" : "not-trunking", sw.getNativeVlan(port)));
		}
		out.add("");
		out.add("Port        Vlans allowed on trunk");
		for (int port : trunks) out.add(String.format("%-11s %s", sw.portName(port), sw.allowedText(port)));
		out.add("");
		out.add("Port        Vlans allowed and active in management domain");
		for (int port : trunks) out.add(String.format("%-11s %s", sw.portName(port), com.redstonetracer.net.VlanList.format(active(sw, port, false))));
		out.add("");
		out.add("Port        Vlans in spanning tree forwarding state and not pruned");
		for (int port : trunks) out.add(String.format("%-11s %s", sw.portName(port), com.redstonetracer.net.VlanList.format(active(sw, port, true))));
	}

	private static java.util.BitSet active(SwitchBlockEntity sw, int port, boolean forwarding) {
		java.util.BitSet out = new java.util.BitSet();
		for (int vlan : sw.getVlans().keySet()) {
			if (!sw.allows(port, vlan)) continue;
			if (forwarding && (!sw.isLinkUp(port) || sw.stpEnabled(vlan) && !com.redstonetracer.net.Stp.tree(sw, vlan).forwards(sw, port))) continue;
			out.set(vlan);
		}
		return out;
	}

	private static void showMacTable(SwitchBlockEntity sw, List<String> out) {
		out.add("          Mac Address Table");
		out.add("-------------------------------------------");
		out.add("");
		out.add("Vlan    Mac Address       Type        Ports");
		out.add("----    -----------       --------    -----");
		List<MacEntry> entries = new ArrayList<>(sw.getMacTable().values());
		entries.sort(Comparator.comparingInt(MacEntry::vlan));
		for (MacEntry e : entries) {
			out.add(String.format("%4d    %-17s %-11s %s", e.vlan(), Mac.dotted(e.mac()), "DYNAMIC", sw.portName(e.port())));
		}
		out.add("Total Mac Addresses for this criterion: " + entries.size());
	}

	private static void showVersion(SwitchBlockEntity sw, List<String> out) {
		int connected = 0;
		for (int port = 0; port < SwitchBlockEntity.PORTS; port++) if (sw.isLinkUp(port)) connected++;
		out.add("Redstone Tracer IOS Software, RT-2960 Software, Version 1.0");
		out.add(SwitchBlockEntity.FAST_PORTS + " FastEthernet interfaces");
		out.add(SwitchBlockEntity.GIG_PORTS + " Gigabit Ethernet interfaces");
		out.add(connected + " interfaces connected");
		out.add("Base ethernet MAC Address : " + Mac.dotted(sw.getMac()));
	}

	private static void showRunningConfig(SwitchBlockEntity sw, List<String> out) {
		out.add("Building configuration...");
		out.add("");
		if (sw.security().encryptPasswords) out.add("service password-encryption");
		out.add("hostname " + sw.getHostname());
		out.add("!");
		sw.security().globalConfig().forEach(out::add);
		if (!sw.security().globalConfig().isEmpty()) out.add("!");
		StpCli.globalConfig(sw).forEach(out::add);
		CdpCli.globalConfig(sw.cdp()).forEach(out::add);
		out.add("!");
		for (Map.Entry<Integer, String> v : sw.getVlans().entrySet()) {
			if (v.getKey() == 1) continue;
			out.add("vlan " + v.getKey());
			if (!v.getValue().equals(SwitchBlockEntity.defaultVlanName(v.getKey()))) out.add(" name " + v.getValue());
			out.add("!");
		}
		EtherChannelCli.runningConfig(sw).forEach(out::add);
		for (int port = 0; port < SwitchBlockEntity.PORTS; port++) {
			out.add("interface " + sw.fullPortName(port));
			if (sw.isTrunk(port)) {
				out.add(" switchport mode trunk");
				if (sw.getNativeVlan(port) != 1) out.add(" switchport trunk native vlan " + sw.getNativeVlan(port));
				if (!sw.allowsAll(port)) out.add(" switchport trunk allowed vlan " + sw.allowedText(port));
			} else if (sw.getAccessVlan(port) != 1) {
				out.add(" switchport access vlan " + sw.getAccessVlan(port));
				out.add(" switchport mode access");
			}
			if (sw.getVoiceVlan(port) > 0) out.add(" switchport voice vlan " + sw.getVoiceVlan(port));
			PortSecurity ps = sw.portSecurity(port);
			if (ps.enabled) out.add(" switchport port-security");
			if (ps.maximum != 1) out.add(" switchport port-security maximum " + ps.maximum);
			if (ps.sticky) out.add(" switchport port-security mac-address sticky");
			for (String m : ps.staticMacs) out.add(" switchport port-security mac-address " + Mac.dotted(m));
			for (String m : ps.stickyMacs) out.add(" switchport port-security mac-address sticky " + Mac.dotted(m));
			if (ps.violation != PortSecurity.Violation.SHUTDOWN) out.add(" switchport port-security violation " + ps.violation.name().toLowerCase(java.util.Locale.ROOT));
			EtherChannelCli.interfaceConfig(sw, port).forEach(out::add);
			StpCli.interfaceConfig(sw, port).forEach(out::add);
			CdpCli.interfaceConfig(sw.cdp(), port).forEach(out::add);
			if (sw.isShutdown(port)) out.add(" shutdown");
			out.add("!");
		}
		sw.security().lineConfig().forEach(out::add);
		out.add("end");
	}
}
