package com.redstonetracer.net;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public final class SpanningTree<K> {
	public static final int DEFAULT_PRIORITY = 32768;
	public static final int DEFAULT_PORT_PRIORITY = 128;

	public enum Role {
		ROOT("Root", "FWD"),
		DESIGNATED("Desg", "FWD"),
		ALTERNATE("Altn", "BLK");

		public final String label;
		public final String state;

		Role(String label, String state) {
			this.label = label;
			this.state = state;
		}

		public boolean forwards() { return this != ALTERNATE; }
	}

	public record BridgeId(int priority, String mac) implements Comparable<BridgeId> {
		@Override
		public int compareTo(BridgeId o) {
			int c = Integer.compare(priority, o.priority);
			return c != 0 ? c : mac.toLowerCase(Locale.ROOT).compareTo(o.mac.toLowerCase(Locale.ROOT));
		}
	}

	public record PortId(int priority, int number) implements Comparable<PortId> {
		@Override
		public int compareTo(PortId o) {
			int c = Integer.compare(priority, o.priority);
			return c != 0 ? c : Integer.compare(number, o.number);
		}

		@Override
		public String toString() { return priority + "." + number; }
	}

	public record End<K>(K bridge, int port, PortId id, int cost) {}

	public record Link<K>(End<K> a, End<K> b) {}

	private record Vector(int cost, BridgeId bridge, PortId port, PortId own) implements Comparable<Vector> {
		static final Comparator<Vector> ORDER = Comparator.comparingInt(Vector::cost).thenComparing(Vector::bridge)
			.thenComparing(Vector::port).thenComparing(Vector::own);

		@Override
		public int compareTo(Vector o) { return ORDER.compare(this, o); }
	}

	private final Map<K, BridgeId> ids;
	private final Map<K, K> rootOf = new HashMap<>();
	private final Map<K, Integer> rootCost = new HashMap<>();
	private final Map<K, Integer> rootPort = new HashMap<>();
	private final Map<K, Map<Integer, Role>> roles = new HashMap<>();
	private final Map<K, Map<Integer, End<K>>> peers = new HashMap<>();

	private SpanningTree(Map<K, BridgeId> ids) {
		this.ids = ids;
	}

	public static <K> SpanningTree<K> compute(Map<K, BridgeId> bridges, List<Link<K>> links) {
		SpanningTree<K> tree = new SpanningTree<>(Map.copyOf(bridges));
		tree.run(links);
		return tree;
	}

	private void run(List<Link<K>> links) {
		Map<K, List<End<K>[]>> adjacent = new HashMap<>();
		for (Link<K> l : links) {
			if (!ids.containsKey(l.a().bridge()) || !ids.containsKey(l.b().bridge())) continue;
			@SuppressWarnings("unchecked") End<K>[] ab = new End[] {l.a(), l.b()};
			@SuppressWarnings("unchecked") End<K>[] ba = new End[] {l.b(), l.a()};
			adjacent.computeIfAbsent(l.a().bridge(), k -> new ArrayList<>()).add(ab);
			adjacent.computeIfAbsent(l.b().bridge(), k -> new ArrayList<>()).add(ba);
			peers.computeIfAbsent(l.a().bridge(), k -> new HashMap<>()).put(l.a().port(), l.b());
			peers.computeIfAbsent(l.b().bridge(), k -> new HashMap<>()).put(l.b().port(), l.a());
		}

		List<K> order = new ArrayList<>(ids.keySet());
		order.sort(Comparator.comparing(ids::get));
		for (K candidate : order) {
			if (rootOf.containsKey(candidate)) continue;
			shortestPaths(candidate, adjacent);
		}

		for (K bridge : ids.keySet()) {
			if (rootOf.get(bridge).equals(bridge)) continue;
			Vector best = null;
			for (End<K>[] pair : adjacent.getOrDefault(bridge, List.of())) {
				End<K> mine = pair[0], theirs = pair[1];
				if (theirs.bridge().equals(bridge)) continue;
				Vector v = new Vector(rootCost.get(theirs.bridge()) + mine.cost(), ids.get(theirs.bridge()), theirs.id(), mine.id());
				if (best == null || v.compareTo(best) < 0) {
					best = v;
					rootPort.put(bridge, mine.port());
				}
			}
		}

		for (Link<K> l : links) {
			if (!ids.containsKey(l.a().bridge()) || !ids.containsKey(l.b().bridge())) continue;
			boolean aRoot = isRootPort(l.a()), bRoot = isRootPort(l.b());
			if (aRoot || bRoot) {
				setRole(l.a(), aRoot ? Role.ROOT : Role.DESIGNATED);
				setRole(l.b(), bRoot ? Role.ROOT : Role.DESIGNATED);
				continue;
			}
			boolean aWins = advertised(l.a()).compareTo(advertised(l.b())) < 0;
			setRole(l.a(), aWins ? Role.DESIGNATED : Role.ALTERNATE);
			setRole(l.b(), aWins ? Role.ALTERNATE : Role.DESIGNATED);
		}
	}

	private void shortestPaths(K root, Map<K, List<End<K>[]>> adjacent) {
		Map<K, Integer> dist = new HashMap<>();
		dist.put(root, 0);
		PriorityQueue<K> queue = new PriorityQueue<>(Comparator.comparingInt((K k) -> dist.get(k)).thenComparing(ids::get));
		queue.add(root);
		Set<K> done = new HashSet<>();
		while (!queue.isEmpty()) {
			K at = queue.poll();
			if (!done.add(at)) continue;
			rootOf.put(at, root);
			rootCost.put(at, dist.get(at));
			for (End<K>[] pair : adjacent.getOrDefault(at, List.of())) {
				End<K> far = pair[1];
				if (done.contains(far.bridge()) || rootOf.containsKey(far.bridge())) continue;
				int cost = dist.get(at) + far.cost();
				Integer known = dist.get(far.bridge());
				if (known == null || cost < known) {
					dist.put(far.bridge(), cost);
					queue.remove(far.bridge());
					queue.add(far.bridge());
				}
			}
		}
	}

	private boolean isRootPort(End<K> end) {
		Integer p = rootPort.get(end.bridge());
		return p != null && p == end.port();
	}

	private Vector advertised(End<K> end) {
		return new Vector(rootCost.get(end.bridge()), ids.get(end.bridge()), end.id(), end.id());
	}

	private void setRole(End<K> end, Role role) {
		roles.computeIfAbsent(end.bridge(), k -> new HashMap<>()).put(end.port(), role);
	}

	public boolean contains(K bridge) { return ids.containsKey(bridge); }

	public Role role(K bridge, int port) {
		Map<Integer, Role> r = roles.get(bridge);
		Role role = r == null ? null : r.get(port);
		return role == null ? Role.DESIGNATED : role;
	}

	public boolean forwards(K bridge, int port) {
		return role(bridge, port).forwards();
	}

	public boolean isRoot(K bridge) {
		return bridge.equals(rootOf.get(bridge));
	}

	public @Nullable K root(K bridge) { return rootOf.get(bridge); }

	public @Nullable BridgeId rootId(K bridge) {
		K root = rootOf.get(bridge);
		return root == null ? null : ids.get(root);
	}

	public int rootCost(K bridge) { return rootCost.getOrDefault(bridge, 0); }

	public int rootPort(K bridge) { return rootPort.getOrDefault(bridge, -1); }

	public @Nullable End<K> peer(K bridge, int port) {
		Map<Integer, End<K>> p = peers.get(bridge);
		return p == null ? null : p.get(port);
	}

	public Set<K> bridges() { return ids.keySet(); }

	public static int defaultCost(int mbps) {
		if (mbps >= 10000) return 2;
		if (mbps >= 1000) return 4;
		if (mbps >= 100) return 19;
		return 100;
	}
}
