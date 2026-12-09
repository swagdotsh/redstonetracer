package com.redstonetracer.net;

import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import com.redstonetracer.block.entity.PcBlockEntity;
import com.redstonetracer.block.entity.RouterBlockEntity;
import com.redstonetracer.block.entity.ServerBlockEntity;
import com.redstonetracer.block.entity.SwitchBlockEntity;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

public final class NetworkSimulator {
	private NetworkSimulator() {}

	private static final ThreadLocal<Boolean> REPLY = ThreadLocal.withInitial(() -> false);

	public static boolean isReply() { return REPLY.get(); }

	private static final ThreadLocal<Boolean> PROBE = ThreadLocal.withInitial(() -> false);

	public static boolean isProbe() { return PROBE.get(); }

	public static <T> T probe(java.util.function.Supplier<T> body) {
		boolean prev = PROBE.get();
		PROBE.set(true);
		try {
			return body.get();
		} finally {
			PROBE.set(prev);
		}
	}

	public static <T> T reply(java.util.function.Supplier<T> body) {
		boolean prev = REPLY.get();
		REPLY.set(true);
		try {
			return body.get();
		} finally {
			REPLY.set(prev);
		}
	}

	private record Visit(NetworkDeviceBlockEntity device, int inPort, int tag, int vlan, @Nullable BlockPos parent, int parentPort, int hops) {
		Visit withVlan(int v) { return new Visit(device, inPort, tag, v, parent, parentPort, hops); }
	}

	private static final class Domain {
		final Map<BlockPos, Visit> visits = new HashMap<>();
		final List<Visit> hosts = new ArrayList<>();
		final List<String> problems = new ArrayList<>();
		final Stp.Cache stp = new Stp.Cache();
		@Nullable String storm;
		final java.util.Set<BlockPos> rejected = new java.util.HashSet<>();

		void problem(@Nullable String text) {
			if (text != null && problems.size() < 8 && !problems.contains(text)) problems.add(text);
		}
	}

	private static Domain flood(NetworkDeviceBlockEntity src, int srcPort, int srcTag, String srcMac) {
		Domain domain = new Domain();
		domain.visits.put(src.getBlockPos(), new Visit(src, srcPort, srcTag, -1, null, -1, 0));
		ArrayDeque<Visit> queue = new ArrayDeque<>();
		domain.problem(linkProblem(src, srcPort));
		for (NetworkDeviceBlockEntity.Neighbor n : src.neighbors(srcPort)) {
			if (blockedOnArrival(domain, n, srcTag)) continue;
			enqueue(domain, queue, new Visit(n.device(), n.port(), srcTag, -1, src.getBlockPos(), srcPort, 1));
		}

		while (!queue.isEmpty()) {
			Visit visit = queue.poll();
			if (!(visit.device() instanceof Bridge bridge)) {
				domain.hosts.add(visit);
				continue;
			}
			int vlan = bridge.ingressVlan(visit.inPort(), visit.tag());
			if (vlan < 0) {
				domain.rejected.add(visit.device().getBlockPos());
				domain.problem(visit.device().getHostname() + " " + visit.device().portName(visit.inPort()) + ": "
					+ bridge.ingressProblem(visit.inPort(), visit.tag()));
				continue;
			}
			if (!bridge.admit(visit.inPort(), srcMac)) {
				domain.rejected.add(visit.device().getBlockPos());
				domain.problem(visit.device().getHostname() + " " + visit.device().portName(visit.inPort())
					+ ": port security dropped the frame from MAC " + Mac.dotted(srcMac));
				continue;
			}
			domain.problem(nativeMismatch(domain, visit));
			visit = visit.withVlan(vlan);
			domain.visits.put(visit.device().getBlockPos(), visit);
			bridge.learn(srcMac, vlan, visit.inPort());
			NetworkDeviceBlockEntity device = visit.device();
			for (int port = 0; port < device.portCount(); port++) {
				var kind = device.portKind(port);
				if (kind == com.redstonetracer.net.Cables.PortKind.CONSOLE || kind == com.redstonetracer.net.Cables.PortKind.RS232) continue;
				int tag = bridge.egressTag(port, vlan);
				if (tag < 0) {
					if (port != visit.inPort()) domain.problem(bridge.egressProblem(port, vlan));
					continue;
				}
				if (domain.stp.blocks(device, port, vlan)) continue;
				if (port != visit.inPort()) domain.problem(linkProblem(device, port));
				for (NetworkDeviceBlockEntity.Neighbor n : device.neighbors(port)) {
					if (blockedOnArrival(domain, n, tag)) continue;
					if (port != visit.inPort() && domain.storm == null && n.device() instanceof Bridge far
						&& far.ingressVlan(n.port(), tag) >= 0 && domain.visits.containsKey(n.device().getBlockPos())
						&& !domain.rejected.contains(n.device().getBlockPos())) {
						domain.storm = stormReason(domain, device, n.device(), vlan);
					}
					enqueue(domain, queue, new Visit(n.device(), n.port(), tag, -1, device.getBlockPos(), port, visit.hops() + 1));
				}
			}
		}
		if (domain.storm != null) {
			domain.hosts.clear();
			domain.problems.addFirst(domain.storm);
		}
		return domain;
	}

	private static boolean blockedOnArrival(Domain domain, NetworkDeviceBlockEntity.Neighbor n, int tag) {
		if (!(n.device() instanceof com.redstonetracer.block.entity.SwitchBlockEntity sw)) return false;
		if (n.port() >= com.redstonetracer.block.entity.SwitchBlockEntity.PORTS) return false;
		if (EtherChannel.skips(sw, n.port())) return true;
		int vlan = sw.ingressVlan(n.port(), tag);
		return vlan >= 0 && domain.stp.blocks(sw, n.port(), vlan);
	}

	private static @Nullable String nativeMismatch(Domain domain, Visit visit) {
		if (visit.tag() != 0 || visit.parent() == null) return null;
		if (!(visit.device() instanceof com.redstonetracer.block.entity.SwitchBlockEntity sw)) return null;
		Visit from = domain.visits.get(visit.parent());
		if (from == null || !(from.device() instanceof com.redstonetracer.block.entity.SwitchBlockEntity up)) return null;
		int theirs = sw.nativeMismatchWith(visit.inPort());
		if (theirs == 0 || up != sw.activePeer(visit.inPort())) return null;
		return "native VLAN mismatch between " + up.getHostname() + " " + up.portName(visit.parentPort()) + " (native " + theirs + ") and "
			+ sw.getHostname() + " " + sw.portName(visit.inPort()) + " (native " + sw.getNativeVlan(visit.inPort())
			+ "): untagged frames change VLAN on this trunk. Set the same switchport trunk native vlan on both ends";
	}

	private static String stormReason(Domain domain, NetworkDeviceBlockEntity a, NetworkDeviceBlockEntity b, int vlan) {
		List<String> off = new ArrayList<>();
		for (Visit v : domain.visits.values()) {
			if (v.device() instanceof com.redstonetracer.block.entity.SwitchBlockEntity sw && !sw.stpEnabled(vlan)) off.add(sw.getHostname());
		}
		off.sort(null);
		String where = "Broadcast storm in VLAN " + vlan + ": frames loop forever between " + a.getHostname() + " and " + b.getHostname();
		if (!off.isEmpty()) {
			return where + " because spanning tree is off on " + String.join(", ", off) + " (turn it back on: spanning-tree vlan " + vlan + ")";
		}
		return where + ". There's a switching loop that spanning tree can't see: remove the extra cable";
	}

	private static void enqueue(Domain domain, ArrayDeque<Visit> queue, Visit v) {
		if (domain.visits.containsKey(v.device().getBlockPos())) return;
		domain.visits.put(v.device().getBlockPos(), v);
		queue.add(v);
	}

	private static void learnAlongPath(Domain domain, BlockPos from, String mac) {
		Visit visit = domain.visits.get(from);
		while (visit != null && visit.parent() != null) {
			Visit parent = domain.visits.get(visit.parent());
			if (parent != null && parent.device() instanceof Bridge b && parent.vlan() >= 0) b.learn(mac, parent.vlan(), visit.parentPort());
			visit = parent;
		}
	}

	private static List<PacketTrace.Segment> pathTo(Domain domain, Visit to) {
		List<PacketTrace.Segment> path = new ArrayList<>();
		Visit visit = to;
		while (visit != null && visit.parent() != null) {
			path.addFirst(new PacketTrace.Segment(visit.parent(), visit.parentPort(), visit.device().getBlockPos(), visit.inPort()));
			visit = domain.visits.get(visit.parent());
		}
		return path;
	}

	private static List<Visit> chain(Domain domain, Visit to) {
		List<Visit> out = new ArrayList<>();
		Visit visit = to;
		while (visit != null && visit.parent() != null) {
			out.addFirst(visit);
			visit = domain.visits.get(visit.parent());
		}
		return out;
	}

	public static @Nullable String linkProblem(NetworkDeviceBlockEntity device, int port) {
		if (port < 0 || port >= device.portCount()) return null;
		NetworkDeviceBlockEntity.Link link = device.link(port);
		if (link == null || device.isLinkUp(port)) return null;
		String where = device.getHostname() + " " + device.portName(port);
		NetworkDeviceBlockEntity peer = device.peerDevice(port);
		if (peer == null) return where + ": the cable's other end isn't plugged into anything";
		String cable = device.cableProblem(port);
		if (cable != null) return where + ": " + cable;
		String down = device.portDownReason(port);
		if (down != null) return where + " " + down;
		down = peer.portDownReason(link.peerPort());
		if (down != null) return peer.getHostname() + " " + peer.portName(link.peerPort()) + " " + down;
		return where + ": the link is down";
	}

	private static String name(IpDevice d) {
		return d.asBlockEntity().getHostname();
	}

	private static String where(IpDevice d, int iface) {
		return name(d) + " " + d.ifaceLabel(iface);
	}

	private static PacketTrace.Event event(IpDevice d, int iface, int segment, String title, List<String> details, boolean drop) {
		int port = iface < 0 ? -1 : d.physicalPort(iface);
		return new PacketTrace.Event(d.asBlockEntity().getBlockPos(), port, segment, name(d), title, details, drop);
	}

	private static String flowText(Flow flow) {
		String p = flow.proto().toUpperCase(java.util.Locale.ROOT);
		return flow.port() > 0 ? p + " port " + flow.port() : p;
	}

	private static void bridgeEvents(Domain domain, Visit to, int segmentBase, String dstMac, List<PacketTrace.Event> events) {
		List<Visit> hops = chain(domain, to);
		for (int i = 0; i < hops.size() - 1; i++) {
			Visit v = hops.get(i);
			NetworkDeviceBlockEntity d = v.device();
			int out = hops.get(i + 1).parentPort();
			List<String> details = new ArrayList<>();
			details.add("In on " + d.portName(v.inPort()) + ", out on " + d.portName(out));
			if (v.vlan() > 0) details.add("VLAN " + v.vlan() + (hops.get(i + 1).tag() > 0 ? ", sent tagged (trunk)" : ""));
			if (dstMac != null && !dstMac.isEmpty()) details.add("Destination MAC " + Mac.dotted(dstMac) + " is reached via " + d.portName(out));
			String title = d instanceof com.redstonetracer.block.entity.AccessPointBlockEntity
				? d.getHostname() + " relays the frame (" + d.portName(v.inPort()) + " -> " + d.portName(out) + ")"
				: d.getHostname() + " switches the frame (" + d.portName(v.inPort()) + " -> " + d.portName(out) + ")";
			events.add(new PacketTrace.Event(d.getBlockPos(), v.inPort(), segmentBase + i + 1, d.getHostname(), title, details, false));
		}
	}

	private static String arpFailure(IpDevice current, int iface, String nextHop, String dst, Domain domain) {
		if (domain.storm != null) return domain.storm;
		NetworkDeviceBlockEntity be = current.asBlockEntity();
		int phys = current.physicalPort(iface);
		if (!be.isLinkUp(phys)) {
			String lp = linkProblem(be, phys);
			if (lp != null) return lp;
			if (be instanceof com.redstonetracer.block.entity.LaptopBlockEntity) return name(current) + " isn't connected to a Wi-Fi network";
			if (!be.isPortEnabled(phys)) return where(current, iface) + " is turned off";
			return where(current, iface) + " has no cable plugged in";
		}
		for (Visit v : domain.hosts) {
			if (!(v.device() instanceof IpDevice d)) continue;
			int i = ifaceOf(v);
			if (i < 0) {
				if (v.tag() > 0) domain.problem(v.device().getHostname() + " " + v.device().portName(v.inPort())
					+ " got a frame tagged VLAN " + v.tag() + " but has no interface for that VLAN");
				continue;
			}
			if (d.answersArp(i, nextHop) && !d.interfaceUp(i)) return where(d, i) + " has " + nextHop + " but the interface is down";
		}
		String what = nextHop.equals(dst)
			? "No device on " + where(current, iface) + "'s network answered ARP for " + dst
			: "The next hop " + nextHop + " didn't answer ARP from " + where(current, iface);
		if (!domain.problems.isEmpty()) return what + ". Possible cause: " + domain.problems.getFirst();
		return what + ". Check its IP address, subnet mask, cables and VLAN.";
	}

	public static String noRoute(IpDevice at, String dst) {
		if (at instanceof RouterBlockEntity) return name(at) + " has no route to " + dst + " (no matching route and no gateway of last resort)";
		return name(at) + " has no route to " + dst + ": it has no default gateway, or " + dst + " isn't on its subnet";
	}

	public record L2Peer(IpDevice device, int iface) {}

	public static List<L2Peer> l2Peers(IpDevice device, int iface) {
		List<L2Peer> out = new ArrayList<>();
		Domain domain = flood(device.asBlockEntity(), device.physicalPort(iface), device.vlanTag(iface), device.macOn(iface));
		for (Visit v : domain.hosts) {
			if (!(v.device() instanceof IpDevice peer) || peer == device) continue;
			int pi = ifaceOf(v);
			if (pi >= 0 && peer.interfaceUp(pi)) out.add(new L2Peer(peer, pi));
		}
		return out;
	}

	private static int ifaceOf(Visit visit) {
		return visit.device() instanceof IpDevice d ? d.ifaceFor(visit.inPort(), visit.tag()) : -1;
	}

	private static @Nullable Visit arp(Domain domain, String ip) {
		for (Visit visit : domain.hosts) {
			if (!(visit.device() instanceof IpDevice d)) continue;
			int iface = ifaceOf(visit);
			if (iface >= 0 && d.answersArp(iface, ip) && d.interfaceUp(iface)) return visit;
		}
		return null;
	}

	public enum Result {
		DELIVERED,
		NO_ROUTE_AT_SOURCE,
		NET_UNREACHABLE,
		HOST_UNREACHABLE,
		TTL_EXCEEDED,
		DROPPED
	}

	public record Trip(Result result, @Nullable IpDevice reached, @Nullable String errorFrom, List<String> routerHops, int wireHops,
					   @Nullable String srcSeen, @Nullable String reason) {}

	public static Trip send(IpDevice from, String dst, int ttl) {
		return send(from, sourceAddressFor(from, dst), dst, ttl);
	}

	public static Trip send(IpDevice from, @Nullable String src, String dst, int ttl) {
		List<PacketTrace.Segment> path = new ArrayList<>();
		List<PacketTrace.Event> events = PacketTrace.active() ? new ArrayList<>() : null;
		Trip trip = follow(from, src, dst, ttl, path, events);
		PacketTrace.record(path, trip.result() != Result.DELIVERED, events == null ? List.of() : events);
		return trip;
	}

	private static Trip follow(IpDevice from, @Nullable String src, String dst, int ttl, List<PacketTrace.Segment> path,
							   @Nullable List<PacketTrace.Event> ev) {
		List<String> routerHops = new ArrayList<>();
		final String label = PacketTrace.label();
		if (from.ownsIp(dst)) {
			if (ev != null) ev.add(event(from, -1, 0, name(from) + " sends a " + label + " to itself", List.of(dst + " is its own address"), false));
			return new Trip(Result.DELIVERED, from, null, routerHops, 0, src, null);
		}

		IpDevice current = from;
		String currentInIp = null;
		int currentInIface = -1;
		int wire = 0;
		List<String> arrival = new ArrayList<>();
		for (int guard = 0; guard < 256; guard++) {
			List<String> details = new ArrayList<>(arrival);
			arrival.clear();
			if (current == from) {
				details.add("IP: " + (src == null ? "?" : src) + " -> " + dst + ", TTL " + ttl);
				details.add("Payload: " + flowText(Flow.of(src, dst)));
			}
			IpDevice.Route route = current.route(dst);
			if (route == null) {
				String reason = noRoute(current, dst);
				if (ev != null) {
					details.add("Drop: " + reason);
					ev.add(event(current, currentInIface, path.size(), name(current) + " drops it: no route to " + dst, details, true));
				}
				return current == from
					? new Trip(Result.NO_ROUTE_AT_SOURCE, null, null, routerHops, wire, src, reason)
					: new Trip(Result.NET_UNREACHABLE, null, currentInIp, routerHops, wire, src, reason);
			}
			details.add("Route lookup for " + dst + ": out " + current.ifaceLabel(route.port())
				+ (route.nextHop().equals(dst) ? " (directly connected)" : " via next hop " + route.nextHop()));
			if (current instanceof RouterBlockEntity router && currentInIface >= 0) {
				String before = src;
				src = router.translateOutbound(src, dst, currentInIface, route.port());
				if (src != null && !src.equals(before)) details.add("NAT: source " + before + " -> " + src);
				if (!router.aclAllows(route.port(), false, Flow.of(src, dst))) {
					String reason = name(router) + ": " + router.aclDenial(route.port(), false, Flow.of(src, dst));
					if (ev != null) {
						details.add("Drop: " + reason);
						ev.add(event(current, route.port(), path.size(), name(current) + " drops it: access list (out)", details, true));
					}
					return new Trip(Result.HOST_UNREACHABLE, null, currentInIp, routerHops, wire, src, reason);
				}
			}

			String outMac = current.macOn(route.port());
			String outIp = current.ipOn(route.port());
			Domain domain = flood(current.asBlockEntity(), current.physicalPort(route.port()), current.vlanTag(route.port()), outMac);
			Visit hop = arp(domain, route.nextHop());
			if (hop == null) {
				String reporter = current == from ? outIp : currentInIp;
				String reason = arpFailure(current, route.port(), route.nextHop(), dst, domain);
				if (ev != null) {
					details.add("ARP: who has " + route.nextHop() + "? No answer.");
					details.add("Drop: " + reason);
					ev.add(event(current, route.port(), path.size(), name(current) + " can't reach " + route.nextHop() + " (ARP failed)", details, true));
				}
				return new Trip(Result.HOST_UNREACHABLE, null, reporter, routerHops, wire, src, reason);
			}
			IpDevice next = (IpDevice) hop.device();
			int nextIface = ifaceOf(hop);
			String nextMac = next.macOn(nextIface);
			details.add("Ethernet: " + Mac.dotted(outMac) + " -> " + Mac.dotted(nextMac) + " (" + route.nextHop() + ")");
			if (ev != null) {
				String verb = current == from ? " sends a " + label + " to " + dst : " forwards it out " + current.ifaceLabel(route.port());
				ev.add(event(current, route.port(), path.size(), name(current) + verb, details, false));
			}
			learnAlongPath(domain, hop.device().getBlockPos(), nextMac);
			current.learnArp(route.port(), route.nextHop(), nextMac);
			if (outIp != null) next.learnArp(nextIface, outIp, outMac);
			wire += hop.hops();
			int base = path.size();
			path.addAll(pathTo(domain, hop));
			if (ev != null) bridgeEvents(domain, hop, base, nextMac, ev);

			int seg = path.size();
			String in = "In on " + next.ifaceLabel(nextIface);
			if (next.dropsPrivateSources() && src != null && Ipv4.isPrivate(src)) {
				String reason = name(next) + " drops packets from the private address " + src
					+ ": private addresses aren't routed on the Internet. Set up NAT (ip nat inside/outside) on the edge router.";
				if (ev != null) ev.add(event(next, nextIface, seg, name(next) + " drops it: private source address", List.of(in, "Drop: " + reason), true));
				return new Trip(Result.DROPPED, null, null, routerHops, wire, src, reason);
			}
			if (next instanceof RouterBlockEntity router) {
				if (!router.aclAllows(nextIface, true, Flow.of(src, dst))) {
					String reason = name(router) + ": " + router.aclDenial(nextIface, true, Flow.of(src, dst));
					if (ev != null) ev.add(event(next, nextIface, seg, name(next) + " drops it: access list (in)", List.of(in, "Drop: " + reason), true));
					return new Trip(Result.HOST_UNREACHABLE, null, next.ipOn(nextIface), routerHops, wire, src, reason);
				}
				String inside = router.translateInbound(dst, src, nextIface);
				if (inside != null && !inside.equals(dst)) {
					arrival.add("NAT: destination " + dst + " -> " + inside);
					dst = inside;
				}
			}

			String inIp = next.ipOn(nextIface);
			if (next.ownsIp(dst)) {
				if (ev != null) {
					List<String> d = new ArrayList<>(arrival);
					d.addFirst(in);
					d.add(dst + " is this device's address: delivered");
					ev.add(event(next, nextIface, seg, name(next) + " receives the " + label, d, false));
				}
				return new Trip(Result.DELIVERED, next, null, routerHops, wire, src, null);
			}
			if (!next.forwards()) {
				String reason = name(next) + " got a packet for " + dst + " but isn't a router, so it drops it. "
					+ name(current) + " is using it as a next hop: check that route or gateway.";
				if (ev != null) ev.add(event(next, nextIface, seg, name(next) + " drops it: not a router", List.of(in, "Drop: " + reason), true));
				return new Trip(Result.DROPPED, null, null, routerHops, wire, src, reason);
			}
			if (--ttl <= 0) {
				String reason = "TTL reached 0 at " + name(next) + ": the TTL was set low (traceroute does this) or there's a routing loop";
				if (ev != null) ev.add(event(next, nextIface, seg, name(next) + " drops it: TTL exceeded", List.of(in, "Drop: " + reason), true));
				return new Trip(Result.TTL_EXCEEDED, null, inIp, routerHops, wire, src, reason);
			}
			arrival.addFirst(in + ", TTL now " + ttl);

			routerHops.add(inIp);
			current = next;
			currentInIp = inIp;
			currentInIface = nextIface;
		}
		return new Trip(Result.DROPPED, null, null, routerHops, wire, src, "The packet went round in circles: there's a routing loop");
	}

	public enum EchoStatus { REPLY, TIMEOUT, HOST_UNREACHABLE, NET_UNREACHABLE, TTL_EXCEEDED, NO_ROUTE }

	public record Echo(EchoStatus status, @Nullable String from, int ttl, double timeMs, int routerHops, @Nullable String reason) {
		public Echo(EchoStatus status, @Nullable String from, int ttl, double timeMs, int routerHops) {
			this(status, from, ttl, timeMs, routerHops, null);
		}
	}

	public static @Nullable String sourceAddressFor(IpDevice src, String dst) {
		if (src.ownsIp(dst)) return dst;
		IpDevice.Route route = src.route(dst);
		return route == null ? null : src.ipOn(route.port());
	}

	public static Echo echo(IpDevice src, String dst) {
		return PacketTrace.as(PacketTrace.Protocol.ICMP, () -> echoImpl(src, dst));
	}

	private static Echo echoImpl(IpDevice src, String dst) {
		ThreadLocalRandom random = ThreadLocalRandom.current();
		if (src.ownsIp(dst)) return new Echo(EchoStatus.REPLY, dst, src.initialTtl(), 0.02 + random.nextDouble() * 0.04, 0);

		String srcIp = sourceAddressFor(src, dst);
		if (srcIp == null) return new Echo(EchoStatus.NO_ROUTE, null, 0, 0, 0, noRouteTraced(src, dst));

		Trip there = send(src, dst, src.initialTtl());
		int hops = there.routerHops().size();
		switch (there.result()) {
			case NO_ROUTE_AT_SOURCE: return new Echo(EchoStatus.NO_ROUTE, null, 0, 0, 0, there.reason());
			case HOST_UNREACHABLE: return new Echo(EchoStatus.HOST_UNREACHABLE, there.errorFrom(), 0, 0, hops, there.reason());
			case NET_UNREACHABLE: return new Echo(EchoStatus.NET_UNREACHABLE, there.errorFrom(), 0, 0, hops, there.reason());
			case TTL_EXCEEDED: return new Echo(EchoStatus.TTL_EXCEEDED, there.errorFrom(), 0, 0, hops, there.reason());
			case DROPPED: return new Echo(EchoStatus.TIMEOUT, null, 0, 0, hops, there.reason());
			default: break;
		}

		IpDevice target = there.reached();
		Trip back = reply(() -> send(target, dst, there.srcSeen(), target.initialTtl()));
		if (back.result() != Result.DELIVERED || back.reached() != src) {
			return new Echo(EchoStatus.TIMEOUT, null, 0, 0, hops, replyReason(back, src));
		}
		int wire = there.wireHops() + back.wireHops();
		return new Echo(EchoStatus.REPLY, dst, target.initialTtl() - back.routerHops().size(), roundTrip(wire, there.routerHops().size()),
			there.routerHops().size());
	}

	private static String noRouteTraced(IpDevice src, String dst) {
		String reason = noRoute(src, dst);
		if (PacketTrace.active()) {
			PacketTrace.record(List.of(), true, List.of(event(src, -1, 0, name(src) + " can't send to " + dst, List.of("Drop: " + reason), true)));
		}
		return reason;
	}

	private static String replyReason(Trip back, IpDevice src) {
		if (back.result() == Result.DELIVERED) return "The reply went to " + (back.reached() == null ? "another device" : name(back.reached()))
			+ " instead of " + name(src) + " (duplicate IP address?)";
		return "The request arrived, but the reply didn't make it back: " + back.reason();
	}

	private static double roundTrip(int wireHops, int routerHops) {
		return 0.15 + wireHops * 0.08 + routerHops * 0.4 + ThreadLocalRandom.current().nextDouble() * 0.3;
	}

	public enum ConnectStatus { OK, NO_ROUTE, UNREACHABLE, TIMEOUT }

	public record Connection(ConnectStatus status, @Nullable IpDevice peer, @Nullable String reason) {
		public Connection(ConnectStatus status, @Nullable IpDevice peer) {
			this(status, peer, null);
		}

		public boolean ok() { return status == ConnectStatus.OK; }
	}

	public static Connection connect(IpDevice src, String dst) {
		return PacketTrace.as(PacketTrace.Protocol.TCP, () -> connectImpl(src, dst));
	}

	private static Connection connectImpl(IpDevice src, String dst) {
		if (src.ownsIp(dst)) return new Connection(ConnectStatus.OK, src);
		String srcIp = sourceAddressFor(src, dst);
		if (srcIp == null) return new Connection(ConnectStatus.NO_ROUTE, null, noRouteTraced(src, dst));
		Trip there = send(src, dst, src.initialTtl());
		switch (there.result()) {
			case DELIVERED -> {}
			case NO_ROUTE_AT_SOURCE -> { return new Connection(ConnectStatus.NO_ROUTE, null, there.reason()); }
			case DROPPED -> { return new Connection(ConnectStatus.TIMEOUT, null, there.reason()); }
			default -> { return new Connection(ConnectStatus.UNREACHABLE, null, there.reason()); }
		}
		Trip back = reply(() -> send(there.reached(), dst, there.srcSeen(), there.reached().initialTtl()));
		if (back.result() != Result.DELIVERED || back.reached() != src) return new Connection(ConnectStatus.TIMEOUT, null, replyReason(back, src));
		return new Connection(ConnectStatus.OK, there.reached());
	}

	public record DhcpPath(DhcpServer server, String subnetKey, String from) {}

	public static List<DhcpPath> findDhcpServers(PcBlockEntity client) {
		return PacketTrace.as(PacketTrace.Protocol.DHCP, () -> findDhcpServersImpl(client));
	}

	private static List<DhcpPath> findDhcpServersImpl(PcBlockEntity client) {
		List<DhcpPath> paths = new ArrayList<>();
		Domain domain = flood(client, PcBlockEntity.ETH0, client.vlanTag(PcBlockEntity.ETH0), client.getMac());
		for (Visit v : domain.hosts) {
			if (v.device() instanceof ServerBlockEntity s && v.tag() == 0 && s.isDhcpRunning() && s.interfaceUp(PcBlockEntity.ETH0)
				&& s.hasAddress()) {
				paths.add(new DhcpPath(s, s.getIpAddress(), s.getIpAddress()));
				recordBroadcast(domain, v, client, s, "DHCP server is on, answers from " + s.getIpAddress());
			}
		}
		for (Visit v : domain.hosts) {
			if (!(v.device() instanceof RouterBlockEntity router)) continue;
			int iface = ifaceOf(v);
			if (iface < 0) continue;
			String own = router.ipOn(iface);
			if (own != null && router.interfaceUp(iface) && router.servesDhcp(own)) {
				paths.add(new DhcpPath(router, own, own));
				recordBroadcast(domain, v, client, router, "Router has a DHCP pool for " + own + "'s subnet");
			}
		}
		for (Visit v : domain.hosts) {
			if (!(v.device() instanceof RouterBlockEntity router)) continue;
			int iface = ifaceOf(v);
			if (iface < 0) continue;
			String helper = router.iface(iface).helper;
			String giaddr = router.ipOn(iface);
			if (helper.isEmpty() || giaddr == null || !router.interfaceUp(iface)) continue;
			recordBroadcast(domain, v, client, router, "ip helper-address " + helper + ": relays it to the DHCP server as unicast");
			Trip there = send(router, giaddr, helper, router.initialTtl());
			if (there.result() != Result.DELIVERED) continue;
			DhcpServer server = there.reached() instanceof ServerBlockEntity s && s.isDhcpRunning() ? s
				: there.reached() instanceof RouterBlockEntity r && r.servesDhcp(giaddr) ? r : null;
			if (server == null) continue;
			Trip back = reply(() -> send(there.reached(), giaddr, there.reached().initialTtl()));
			if (back.result() == Result.DELIVERED && back.reached() == router) paths.add(new DhcpPath(server, giaddr, giaddr));
		}
		return paths;
	}

	private static void recordBroadcast(Domain domain, Visit to, PcBlockEntity client, IpDevice receiver, String why) {
		List<PacketTrace.Event> events = new ArrayList<>();
		if (PacketTrace.active()) {
			events.add(event(client, PcBlockEntity.ETH0, 0, name(client) + " broadcasts a DHCP Discover",
				List.of("Ethernet: " + Mac.dotted(client.getMac()) + " -> ffff.ffff.ffff (broadcast)", "IP: 0.0.0.0 -> 255.255.255.255, UDP 67"), false));
			bridgeEvents(domain, to, 0, "", events);
			int iface = ifaceOf(to);
			events.add(event(receiver, iface, pathTo(domain, to).size(), name(receiver) + " receives the DHCP Discover", List.of(why), false));
		}
		PacketTrace.record(pathTo(domain, to), false, events);
	}

	public enum TraceKind { HOP, DESTINATION, HOST_UNREACHABLE, NET_UNREACHABLE, TIMEOUT }

	public record TraceHop(int ttl, TraceKind kind, @Nullable String ip, double timeMs, @Nullable String reason) {
		public TraceHop(int ttl, TraceKind kind, @Nullable String ip, double timeMs) {
			this(ttl, kind, ip, timeMs, null);
		}
	}

	public static @Nullable List<TraceHop> trace(IpDevice src, String dst) {
		return PacketTrace.as(PacketTrace.Protocol.ICMP, () -> traceImpl(src, dst));
	}

	private static @Nullable List<TraceHop> traceImpl(IpDevice src, String dst) {
		String srcIp = sourceAddressFor(src, dst);
		if (srcIp == null) {
			noRouteTraced(src, dst);
			return null;
		}

		List<TraceHop> hops = new ArrayList<>();
		int timeouts = 0;
		for (int ttl = 1; ttl <= 30; ttl++) {
			Trip trip = send(src, dst, ttl);
			double time = roundTrip(trip.wireHops() * 2, ttl - 1);
			switch (trip.result()) {
				case TTL_EXCEEDED -> hops.add(new TraceHop(ttl, TraceKind.HOP, trip.errorFrom(), time));
				case HOST_UNREACHABLE -> {
					hops.add(new TraceHop(ttl, TraceKind.HOST_UNREACHABLE, trip.errorFrom(), time, trip.reason()));
					return hops;
				}
				case NET_UNREACHABLE -> {
					hops.add(new TraceHop(ttl, TraceKind.NET_UNREACHABLE, trip.errorFrom(), time, trip.reason()));
					return hops;
				}
				case DELIVERED -> {
					Trip back = reply(() -> send(trip.reached(), dst, trip.srcSeen(), trip.reached().initialTtl()));
					if (back.result() == Result.DELIVERED && back.reached() == src) {
						hops.add(new TraceHop(ttl, TraceKind.DESTINATION, dst, time));
						return hops;
					}
					hops.add(new TraceHop(ttl, TraceKind.TIMEOUT, null, 0, replyReason(back, src)));
					if (++timeouts >= 3) return hops;
				}
				default -> {
					hops.add(new TraceHop(ttl, TraceKind.TIMEOUT, null, 0, trip.reason()));
					if (++timeouts >= 3) return hops;
				}
			}
		}
		return hops;
	}
}
