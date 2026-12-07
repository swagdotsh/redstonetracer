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
	}

	private static Domain flood(NetworkDeviceBlockEntity src, int srcPort, int srcTag, String srcMac) {
		Domain domain = new Domain();
		domain.visits.put(src.getBlockPos(), new Visit(src, srcPort, srcTag, -1, null, -1, 0));
		ArrayDeque<Visit> queue = new ArrayDeque<>();
		for (NetworkDeviceBlockEntity.Neighbor n : src.neighbors(srcPort)) {
			enqueue(domain, queue, new Visit(n.device(), n.port(), srcTag, -1, src.getBlockPos(), srcPort, 1));
		}

		while (!queue.isEmpty()) {
			Visit visit = queue.poll();
			if (!(visit.device() instanceof Bridge bridge)) {
				domain.hosts.add(visit);
				continue;
			}
			int vlan = bridge.ingressVlan(visit.inPort(), visit.tag());
			if (vlan < 0 || !bridge.admit(visit.inPort(), srcMac)) continue;
			visit = visit.withVlan(vlan);
			domain.visits.put(visit.device().getBlockPos(), visit);
			bridge.learn(srcMac, vlan, visit.inPort());
			NetworkDeviceBlockEntity device = visit.device();
			for (int port = 0; port < device.portCount(); port++) {
				var kind = device.portKind(port);
				if (kind == com.redstonetracer.net.Cables.PortKind.CONSOLE || kind == com.redstonetracer.net.Cables.PortKind.RS232) continue;
				int tag = bridge.egressTag(port, vlan);
				if (tag < 0) continue;
				for (NetworkDeviceBlockEntity.Neighbor n : device.neighbors(port)) {
					enqueue(domain, queue, new Visit(n.device(), n.port(), tag, -1, device.getBlockPos(), port, visit.hops() + 1));
				}
			}
		}
		return domain;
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
					   @Nullable String srcSeen) {}

	public static Trip send(IpDevice from, String dst, int ttl) {
		return send(from, sourceAddressFor(from, dst), dst, ttl);
	}

	public static Trip send(IpDevice from, @Nullable String src, String dst, int ttl) {
		List<PacketTrace.Segment> path = new ArrayList<>();
		Trip trip = follow(from, src, dst, ttl, path);
		PacketTrace.record(path, trip.result() != Result.DELIVERED);
		return trip;
	}

	private static Trip follow(IpDevice from, @Nullable String src, String dst, int ttl, List<PacketTrace.Segment> path) {
		List<String> routerHops = new ArrayList<>();
		if (from.ownsIp(dst)) return new Trip(Result.DELIVERED, from, null, routerHops, 0, src);

		IpDevice current = from;
		String currentInIp = null;
		int currentInIface = -1;
		int wire = 0;
		for (int guard = 0; guard < 256; guard++) {
			IpDevice.Route route = current.route(dst);
			if (route == null) {
				return current == from
					? new Trip(Result.NO_ROUTE_AT_SOURCE, null, null, routerHops, wire, src)
					: new Trip(Result.NET_UNREACHABLE, null, currentInIp, routerHops, wire, src);
			}
			if (current instanceof RouterBlockEntity router && currentInIface >= 0) {
				src = router.translateOutbound(src, dst, currentInIface, route.port());
				if (!router.aclAllows(route.port(), false, Flow.of(src, dst))) {
					return new Trip(Result.HOST_UNREACHABLE, null, currentInIp, routerHops, wire, src);
				}
			}

			String outMac = current.macOn(route.port());
			String outIp = current.ipOn(route.port());
			Domain domain = flood(current.asBlockEntity(), current.physicalPort(route.port()), current.vlanTag(route.port()), outMac);
			Visit hop = arp(domain, route.nextHop());
			if (hop == null) {
				String reporter = current == from ? outIp : currentInIp;
				return new Trip(Result.HOST_UNREACHABLE, null, reporter, routerHops, wire, src);
			}
			IpDevice next = (IpDevice) hop.device();
			int nextIface = ifaceOf(hop);
			String nextMac = next.macOn(nextIface);
			learnAlongPath(domain, hop.device().getBlockPos(), nextMac);
			current.learnArp(route.port(), route.nextHop(), nextMac);
			if (outIp != null) next.learnArp(nextIface, outIp, outMac);
			wire += hop.hops();
			path.addAll(pathTo(domain, hop));

			if (next.dropsPrivateSources() && src != null && Ipv4.isPrivate(src)) {
				return new Trip(Result.DROPPED, null, null, routerHops, wire, src);
			}
			if (next instanceof RouterBlockEntity router) {
				if (!router.aclAllows(nextIface, true, Flow.of(src, dst))) {
					return new Trip(Result.HOST_UNREACHABLE, null, next.ipOn(nextIface), routerHops, wire, src);
				}
				String inside = router.translateInbound(dst, src, nextIface);
				if (inside != null) dst = inside;
			}

			String inIp = next.ipOn(nextIface);
			if (next.ownsIp(dst)) return new Trip(Result.DELIVERED, next, null, routerHops, wire, src);
			if (!next.forwards()) return new Trip(Result.DROPPED, null, null, routerHops, wire, src);
			if (--ttl <= 0) return new Trip(Result.TTL_EXCEEDED, null, inIp, routerHops, wire, src);

			routerHops.add(inIp);
			current = next;
			currentInIp = inIp;
			currentInIface = nextIface;
		}
		return new Trip(Result.DROPPED, null, null, routerHops, wire, src);
	}

	public enum EchoStatus { REPLY, TIMEOUT, HOST_UNREACHABLE, NET_UNREACHABLE, TTL_EXCEEDED, NO_ROUTE }

	public record Echo(EchoStatus status, @Nullable String from, int ttl, double timeMs, int routerHops) {}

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
		if (srcIp == null) return new Echo(EchoStatus.NO_ROUTE, null, 0, 0, 0);

		Trip there = send(src, dst, src.initialTtl());
		switch (there.result()) {
			case NO_ROUTE_AT_SOURCE: return new Echo(EchoStatus.NO_ROUTE, null, 0, 0, 0);
			case HOST_UNREACHABLE: return new Echo(EchoStatus.HOST_UNREACHABLE, there.errorFrom(), 0, 0, there.routerHops().size());
			case NET_UNREACHABLE: return new Echo(EchoStatus.NET_UNREACHABLE, there.errorFrom(), 0, 0, there.routerHops().size());
			case TTL_EXCEEDED: return new Echo(EchoStatus.TTL_EXCEEDED, there.errorFrom(), 0, 0, there.routerHops().size());
			case DROPPED: return new Echo(EchoStatus.TIMEOUT, null, 0, 0, there.routerHops().size());
			default: break;
		}

		IpDevice target = there.reached();
		Trip back = reply(() -> send(target, dst, there.srcSeen(), target.initialTtl()));
		if (back.result() != Result.DELIVERED || back.reached() != src) {
			return new Echo(EchoStatus.TIMEOUT, null, 0, 0, there.routerHops().size());
		}
		int wire = there.wireHops() + back.wireHops();
		return new Echo(EchoStatus.REPLY, dst, target.initialTtl() - back.routerHops().size(), roundTrip(wire, there.routerHops().size()),
			there.routerHops().size());
	}

	private static double roundTrip(int wireHops, int routerHops) {
		return 0.15 + wireHops * 0.08 + routerHops * 0.4 + ThreadLocalRandom.current().nextDouble() * 0.3;
	}

	public enum ConnectStatus { OK, NO_ROUTE, UNREACHABLE, TIMEOUT }

	public record Connection(ConnectStatus status, @Nullable IpDevice peer) {
		public boolean ok() { return status == ConnectStatus.OK; }
	}

	public static Connection connect(IpDevice src, String dst) {
		return PacketTrace.as(PacketTrace.Protocol.TCP, () -> connectImpl(src, dst));
	}

	private static Connection connectImpl(IpDevice src, String dst) {
		if (src.ownsIp(dst)) return new Connection(ConnectStatus.OK, src);
		String srcIp = sourceAddressFor(src, dst);
		if (srcIp == null) return new Connection(ConnectStatus.NO_ROUTE, null);
		Trip there = send(src, dst, src.initialTtl());
		switch (there.result()) {
			case DELIVERED -> {}
			case NO_ROUTE_AT_SOURCE -> { return new Connection(ConnectStatus.NO_ROUTE, null); }
			case DROPPED -> { return new Connection(ConnectStatus.TIMEOUT, null); }
			default -> { return new Connection(ConnectStatus.UNREACHABLE, null); }
		}
		Trip back = reply(() -> send(there.reached(), dst, there.srcSeen(), there.reached().initialTtl()));
		if (back.result() != Result.DELIVERED || back.reached() != src) return new Connection(ConnectStatus.TIMEOUT, null);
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
				PacketTrace.record(pathTo(domain, v), false);
			}
		}
		for (Visit v : domain.hosts) {
			if (!(v.device() instanceof RouterBlockEntity router)) continue;
			int iface = ifaceOf(v);
			if (iface < 0) continue;
			String own = router.ipOn(iface);
			if (own != null && router.interfaceUp(iface) && router.servesDhcp(own)) {
				paths.add(new DhcpPath(router, own, own));
				PacketTrace.record(pathTo(domain, v), false);
			}
		}
		for (Visit v : domain.hosts) {
			if (!(v.device() instanceof RouterBlockEntity router)) continue;
			int iface = ifaceOf(v);
			if (iface < 0) continue;
			String helper = router.iface(iface).helper;
			String giaddr = router.ipOn(iface);
			if (helper.isEmpty() || giaddr == null || !router.interfaceUp(iface)) continue;
			PacketTrace.record(pathTo(domain, v), false);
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

	public enum TraceKind { HOP, DESTINATION, HOST_UNREACHABLE, NET_UNREACHABLE, TIMEOUT }

	public record TraceHop(int ttl, TraceKind kind, @Nullable String ip, double timeMs) {}

	public static @Nullable List<TraceHop> trace(IpDevice src, String dst) {
		return PacketTrace.as(PacketTrace.Protocol.ICMP, () -> traceImpl(src, dst));
	}

	private static @Nullable List<TraceHop> traceImpl(IpDevice src, String dst) {
		String srcIp = sourceAddressFor(src, dst);
		if (srcIp == null) return null;

		List<TraceHop> hops = new ArrayList<>();
		int timeouts = 0;
		for (int ttl = 1; ttl <= 30; ttl++) {
			Trip trip = send(src, dst, ttl);
			double time = roundTrip(trip.wireHops() * 2, ttl - 1);
			switch (trip.result()) {
				case TTL_EXCEEDED -> hops.add(new TraceHop(ttl, TraceKind.HOP, trip.errorFrom(), time));
				case HOST_UNREACHABLE -> {
					hops.add(new TraceHop(ttl, TraceKind.HOST_UNREACHABLE, trip.errorFrom(), time));
					return hops;
				}
				case NET_UNREACHABLE -> {
					hops.add(new TraceHop(ttl, TraceKind.NET_UNREACHABLE, trip.errorFrom(), time));
					return hops;
				}
				case DELIVERED -> {
					Trip back = reply(() -> send(trip.reached(), dst, trip.srcSeen(), trip.reached().initialTtl()));
					if (back.result() == Result.DELIVERED && back.reached() == src) {
						hops.add(new TraceHop(ttl, TraceKind.DESTINATION, dst, time));
						return hops;
					}
					hops.add(new TraceHop(ttl, TraceKind.TIMEOUT, null, 0));
					if (++timeouts >= 3) return hops;
				}
				default -> {
					hops.add(new TraceHop(ttl, TraceKind.TIMEOUT, null, 0));
					if (++timeouts >= 3) return hops;
				}
			}
		}
		return hops;
	}
}
