package com.redstonetracer.net;

import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import com.redstonetracer.block.entity.SwitchBlockEntity;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Stp {
	private Stp() {}

	public static final SpanningTree<SwitchBlockEntity> EMPTY = SpanningTree.compute(Map.of(), List.of());

	public static SpanningTree<SwitchBlockEntity> tree(SwitchBlockEntity start, int vlan) {
		if (!start.stpEnabled(vlan)) return EMPTY;
		Map<SwitchBlockEntity, SpanningTree.BridgeId> bridges = new IdentityHashMap<>();
		List<SpanningTree.Link<SwitchBlockEntity>> links = new ArrayList<>();
		Set<String> seenEnds = new HashSet<>();
		ArrayDeque<SwitchBlockEntity> queue = new ArrayDeque<>();
		bridges.put(start, start.bridgeId(vlan));
		queue.add(start);
		while (!queue.isEmpty()) {
			SwitchBlockEntity sw = queue.poll();
			for (int port = 0; port < SwitchBlockEntity.PORTS; port++) {
				int tag = sw.egressTag(port, vlan);
				if (tag < 0 || !sw.isLinkUp(port) || EtherChannel.skips(sw, port)) continue;
				for (NetworkDeviceBlockEntity.Neighbor n : sw.neighbors(port)) {
					if (!(n.device() instanceof SwitchBlockEntity peer) || !peer.stpEnabled(vlan)) continue;
					if (n.port() >= SwitchBlockEntity.PORTS || peer.ingressVlan(n.port(), tag) != vlan) continue;
					if (peer.isBpduGuardTripped(n.port())) continue;
					String mine = sw.getBlockPos().asLong() + ":" + port, theirs = peer.getBlockPos().asLong() + ":" + n.port();
					if (!seenEnds.add(mine) | !seenEnds.add(theirs)) continue;
					links.add(new SpanningTree.Link<>(
						new SpanningTree.End<>(sw, port, sw.stpPortId(port), sw.stpCost(port)),
						new SpanningTree.End<>(peer, n.port(), peer.stpPortId(n.port()), peer.stpCost(n.port()))));
					if (!bridges.containsKey(peer)) {
						bridges.put(peer, peer.bridgeId(vlan));
						queue.add(peer);
					}
				}
			}
		}
		return SpanningTree.compute(bridges, links);
	}

	public static final class Cache {
		private final Map<Integer, List<SpanningTree<SwitchBlockEntity>>> trees = new HashMap<>();

		public SpanningTree<SwitchBlockEntity> treeFor(SwitchBlockEntity sw, int vlan) {
			if (!sw.stpEnabled(vlan)) return EMPTY;
			List<SpanningTree<SwitchBlockEntity>> list = trees.computeIfAbsent(vlan, v -> new ArrayList<>());
			for (SpanningTree<SwitchBlockEntity> t : list) if (t.contains(sw)) return t;
			SpanningTree<SwitchBlockEntity> t = tree(sw, vlan);
			list.add(t);
			return t;
		}

		public boolean blocks(NetworkDeviceBlockEntity device, int port, int vlan) {
			if (!(device instanceof SwitchBlockEntity sw) || port >= SwitchBlockEntity.PORTS || vlan < 0) return false;
			if (EtherChannel.skips(sw, port)) return true;
			return !treeFor(sw, vlan).forwards(sw, port);
		}
	}
}
