package com.redstonetracer.shell;

import com.redstonetracer.block.entity.SwitchBlockEntity;
import com.redstonetracer.net.EtherChannel;
import com.redstonetracer.net.EtherChannel.Status;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class EtherChannelCli {
	private EtherChannelCli() {}

	private static final Pattern PORT_CHANNEL = Pattern.compile("po(r(t(-(c(h(a(n(n(el?)?)?)?)?)?)?)?)?)?\\s*(\\d+)");

	public static void register(IosCli<SwitchBlockEntity> cli) {
		cli.add(IosCli.INTERFACE, "channel-group " + IosCli.ARG + " mode " + IosCli.ARG,
			"Bundle ports into an EtherChannel: channel-group 1 mode active (LACP), desirable (PAgP) or on",
			(c, out) -> channelGroup(c.device(), c.args()[1], c.args()[3], out));
		cli.add(IosCli.INTERFACE, "no channel-group", "Take the port out of its EtherChannel", (c, out) -> {
			for (int port : c.device().getEditingPorts()) c.device().setChannel(port, 0, null);
		});
		cli.add(IosCli.INTERFACE, "channel-protocol " + IosCli.ARG, "lacp or pagp (the mode already picks it)", (c, out) -> {
			String p = c.args()[1].toLowerCase(Locale.ROOT);
			if (!"lacp".startsWith(p) && !"pagp".startsWith(p)) out.add("% Use lacp or pagp");
		});
		cli.add(IosCli.EXEC, "show etherchannel summary", "EtherChannels and their member ports", (c, out) -> summary(c.device(), out));
		cli.add(IosCli.EXEC, "show etherchannel", "EtherChannels and their member ports", (c, out) -> summary(c.device(), out));
	}

	public static int portChannel(String name) {
		Matcher m = PORT_CHANNEL.matcher(name.toLowerCase(Locale.ROOT).strip());
		if (!m.matches()) return -1;
		try {
			int group = Integer.parseInt(m.group(10));
			return group >= 1 && group <= EtherChannel.MAX_GROUP ? group : 0;
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	public static int[] members(SwitchBlockEntity sw, int group) {
		List<Integer> ports = new ArrayList<>();
		for (int p = 0; p < SwitchBlockEntity.PORTS; p++) if (sw.channelGroup(p) == group) ports.add(p);
		return ports.stream().mapToInt(Integer::intValue).toArray();
	}

	private static void channelGroup(SwitchBlockEntity sw, String number, String modeText, List<String> out) {
		int group;
		try {
			group = Integer.parseInt(number);
		} catch (NumberFormatException e) {
			group = -1;
		}
		if (group < 1 || group > EtherChannel.MAX_GROUP) {
			out.add("% Channel groups go from 1 to " + EtherChannel.MAX_GROUP);
			return;
		}
		EtherChannel.Mode mode = EtherChannel.Mode.parse(modeText);
		if (mode == null) {
			out.add("% Mode is active or passive (LACP), desirable or auto (PAgP), or on");
			return;
		}
		for (int p = 0; p < SwitchBlockEntity.PORTS; p++) {
			if (sw.channelGroup(p) != group || sw.channelMode(p) == null) continue;
			if (!sw.channelMode(p).protocol.equals(mode.protocol)) {
				out.add("% Port-channel " + group + " already uses " + label(sw.channelMode(p)) + "; every port in it needs the same protocol");
				return;
			}
		}
		if (members(sw, group).length == 0) out.add("Creating a port-channel interface Port-channel " + group);
		for (int port : sw.getEditingPorts()) sw.setChannel(port, group, mode);
	}

	private static String label(EtherChannel.Mode mode) {
		return mode == EtherChannel.Mode.ON ? "mode on" : mode.protocol;
	}

	private static String flag(Status s) {
		return switch (s) {
			case BUNDLED -> "P";
			case SUSPENDED -> "s";
			case STANDALONE -> "I";
			default -> "D";
		};
	}

	private static void summary(SwitchBlockEntity sw, List<String> out) {
		TreeMap<Integer, List<Integer>> groups = new TreeMap<>();
		for (int p = 0; p < SwitchBlockEntity.PORTS; p++) {
			if (sw.channelGroup(p) > 0) groups.computeIfAbsent(sw.channelGroup(p), g -> new ArrayList<>()).add(p);
		}
		out.add("Flags:  D - down        P - bundled in port-channel");
		out.add("        I - stand-alone s - suspended");
		out.add("        S - Layer2      U - in use");
		out.add("");
		out.add("Number of channel-groups in use: " + groups.size());
		out.add("Number of aggregators:           " + groups.size());
		out.add("");
		out.add("Group  Port-channel  Protocol    Ports");
		out.add("------+-------------+-----------+-----------------------------------------------");
		groups.forEach((group, ports) -> {
			boolean inUse = ports.stream().anyMatch(p -> EtherChannel.status(sw, p) == Status.BUNDLED);
			EtherChannel.Mode mode = sw.channelMode(ports.getFirst());
			StringBuilder line = new StringBuilder(String.format("%-6d %-13s %-11s", group, EtherChannel.name(group) + "(S" + (inUse ? "U" : "D") + ")",
				mode == null ? "-" : mode.protocol));
			for (int p : ports) line.append(String.format(" %-11s", sw.portName(p) + "(" + flag(EtherChannel.status(sw, p)) + ")"));
			out.add(line.toString().stripTrailing());
		});
		if (groups.isEmpty()) out.add("(No EtherChannels. Try: interface range fa0/1 - 2, then channel-group 1 mode active)");
		for (int p = 0; p < SwitchBlockEntity.PORTS; p++) {
			Status s = EtherChannel.status(sw, p);
			if (s == Status.SUSPENDED) {
				out.add("% " + sw.portName(p) + " is suspended: its VLAN settings differ from "
					+ sw.portName(EtherChannel.reference(sw, sw.channelGroup(p))) + " (configure interface port-channel " + sw.channelGroup(p) + ")");
			} else if (s == Status.STANDALONE) {
				out.add("% " + sw.portName(p) + " is stand-alone: " + standaloneReason(sw, p));
			}
		}
	}

	private static String standaloneReason(SwitchBlockEntity sw, int port) {
		if (!(sw.activePeer(port) instanceof SwitchBlockEntity peer)) return "the other end isn't a switch";
		int far = sw.link(port).peerPort();
		if (far >= SwitchBlockEntity.PORTS || peer.channelGroup(far) == 0) return "the other end (" + peer.getHostname() + " " + peer.portName(far) + ") has no channel-group";
		if (!EtherChannel.consistent(peer, far)) return "the other end's port is suspended";
		EtherChannel.Mode mine = sw.channelMode(port), theirs = peer.channelMode(far);
		return "mode " + (mine == null ? "?" : mine.word) + " doesn't negotiate with mode " + (theirs == null ? "?" : theirs.word)
			+ " on " + peer.getHostname() + (mine == EtherChannel.Mode.PASSIVE || mine == EtherChannel.Mode.AUTO ? " (one end must be active or desirable)" : "");
	}

	public static List<String> runningConfig(SwitchBlockEntity sw) {
		List<String> out = new ArrayList<>();
		for (int group = 1; group <= EtherChannel.MAX_GROUP; group++) {
			int ref = EtherChannel.reference(sw, group);
			if (ref < 0) continue;
			out.add("interface Port-channel" + group);
			if (sw.isTrunk(ref)) {
				out.add(" switchport mode trunk");
				if (sw.getNativeVlan(ref) != 1) out.add(" switchport trunk native vlan " + sw.getNativeVlan(ref));
				if (!sw.allowsAll(ref)) out.add(" switchport trunk allowed vlan " + sw.allowedText(ref));
			} else if (sw.getAccessVlan(ref) != 1) {
				out.add(" switchport access vlan " + sw.getAccessVlan(ref));
			}
			out.add("!");
		}
		return out;
	}

	public static List<String> interfaceConfig(SwitchBlockEntity sw, int port) {
		EtherChannel.Mode mode = sw.channelMode(port);
		if (sw.channelGroup(port) == 0 || mode == null) return List.of();
		return List.of(" channel-group " + sw.channelGroup(port) + " mode " + mode.word);
	}
}
