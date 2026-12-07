package com.redstonetracer.net;

import com.redstonetracer.block.entity.RouterBlockEntity;
import com.redstonetracer.service.RoutingConfig;
import com.redstonetracer.service.RoutingConfig.Protocol;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.WeakHashMap;

public final class DynamicRouting {
	private DynamicRouting() {}

	public static final int RIP_INFINITY = 16;

	public record Learned(Protocol protocol, String network, int prefix, String nextHop, int iface, int metric) {
		public int distance() { return protocol == Protocol.RIP ? 120 : 110; }

		public String code() {
			String base = protocol == Protocol.RIP ? "R" : "O";
			return prefix == 0 ? base + "*" : base;
		}
	}

	public record Adjacency(RouterBlockEntity peer, int localIface, int peerIface, String peerIp) {}

	private record Cached(long tick, long epoch, Map<Protocol, List<Adjacency>> adjacencies, List<Learned> routes) {}

	private static long epoch;
	private static final Map<RouterBlockEntity, Cached> CACHE = new WeakHashMap<>();
	private static final Map<RouterBlockEntity, Cached> ADJ_CACHE = new WeakHashMap<>();

	public static void invalidate() { epoch++; }

	private static long tick(RouterBlockEntity r) {
		return r.getLevel() == null ? 0 : r.getLevel().getGameTime();
	}

	public static List<Adjacency> adjacencies(RouterBlockEntity r, Protocol p) {
		Cached c = ADJ_CACHE.get(r);
		if (c == null || c.tick() != tick(r) || c.epoch() != epoch) {
			Map<Protocol, List<Adjacency>> map = new EnumMap<>(Protocol.class);
			for (Protocol each : Protocol.values()) map.put(each, findAdjacencies(r, each));
			c = new Cached(tick(r), epoch, map, List.of());
			ADJ_CACHE.put(r, c);
		}
		return c.adjacencies().get(p);
	}

	private static List<Adjacency> findAdjacencies(RouterBlockEntity r, Protocol p) {
		List<Adjacency> out = new ArrayList<>();
		for (int iface = 0; iface < r.ifaceCount(); iface++) {
			if (!r.speaks(p, iface) || r.passiveOn(p, iface)) continue;
			String ip = r.ipOn(iface);
			int prefix = r.prefixOn(iface);
			for (NetworkSimulator.L2Peer peer : NetworkSimulator.l2Peers(r, iface)) {
				if (!(peer.device() instanceof RouterBlockEntity other) || other == r) continue;
				int pi = peer.iface();
				if (!other.speaks(p, pi) || other.passiveOn(p, pi)) continue;
				String otherIp = other.ipOn(pi);
				if (otherIp == null || other.prefixOn(pi) != prefix || !Ipv4.inSubnet(otherIp, ip, prefix)) continue;
				RoutingConfig mine = r.routing(), theirs = other.routing();
				if (p == Protocol.RIP && !(mine.ripAccepts(theirs.ripVersion) && theirs.ripAccepts(mine.ripVersion))) continue;
				if (p == Protocol.OSPF && mine.ospfArea(ip) != theirs.ospfArea(otherIp)) continue;
				out.add(new Adjacency(other, iface, pi, otherIp));
			}
		}
		return out;
	}

	public static int cost(RouterBlockEntity r, int iface, Protocol p) {
		if (p == Protocol.RIP) return 1;
		int port = r.physicalPort(iface);
		if (RouterBlockEntity.isSerial(port)) return 64;
		int speed = Math.max(1, r.linkSpeed(port));
		return Math.max(1, 100 / speed);
	}

	public static List<Learned> routes(RouterBlockEntity r) {
		Cached c = CACHE.get(r);
		if (c == null || c.tick() != tick(r) || c.epoch() != epoch) {
			List<Learned> routes = new ArrayList<>();
			if (r.routing().rip) routes.addAll(compute(r, Protocol.RIP));
			if (r.routing().ospf()) routes.addAll(compute(r, Protocol.OSPF));
			c = new Cached(tick(r), epoch, Map.of(), routes);
			CACHE.put(r, c);
		}
		return c.routes();
	}

	private record Step(RouterBlockEntity router, int dist) {}

	private static List<Learned> compute(RouterBlockEntity r, Protocol p) {
		Map<RouterBlockEntity, Integer> dist = new HashMap<>();
		Map<RouterBlockEntity, Adjacency> first = new HashMap<>();
		PriorityQueue<Step> queue = new PriorityQueue<>((a, b) -> Integer.compare(a.dist(), b.dist()));
		dist.put(r, 0);
		queue.add(new Step(r, 0));
		while (!queue.isEmpty()) {
			Step step = queue.poll();
			if (step.dist() > dist.getOrDefault(step.router(), Integer.MAX_VALUE)) continue;
			for (Adjacency a : adjacencies(step.router(), p)) {
				int nd = step.dist() + cost(step.router(), a.localIface(), p);
				if (p == Protocol.RIP && nd >= RIP_INFINITY) continue;
				if (nd >= dist.getOrDefault(a.peer(), Integer.MAX_VALUE)) continue;
				dist.put(a.peer(), nd);
				first.put(a.peer(), step.router() == r ? a : first.get(step.router()));
				queue.add(new Step(a.peer(), nd));
			}
		}

		Map<String, Learned> best = new LinkedHashMap<>();
		for (Map.Entry<RouterBlockEntity, Integer> e : dist.entrySet()) {
			RouterBlockEntity v = e.getKey();
			if (v == r) continue;
			Adjacency hop = first.get(v);
			if (hop == null) continue;
			for (int j = 0; j < v.ifaceCount(); j++) {
				if (!v.speaks(p, j)) continue;
				int prefix = v.prefixOn(j);
				String network = Ipv4.format(Ipv4.network(Ipv4.parse(v.ipOn(j)), prefix));
				if (r.connectedTo(network, prefix)) continue;
				int metric = p == Protocol.RIP ? e.getValue() : e.getValue() + cost(v, j, p);
				offer(best, new Learned(p, network, prefix, hop.peerIp(), hop.localIface(), metric));
			}
			if (v.routing().originatesDefault(p) && v.hasUsableDefault()) {
				offer(best, new Learned(p, "0.0.0.0", 0, hop.peerIp(), hop.localIface(), Math.max(1, e.getValue())));
			}
		}
		return new ArrayList<>(best.values());
	}

	private static void offer(Map<String, Learned> best, Learned route) {
		String key = route.network() + "/" + route.prefix();
		Learned old = best.get(key);
		if (old == null || route.metric() < old.metric()) best.put(key, route);
	}
}
