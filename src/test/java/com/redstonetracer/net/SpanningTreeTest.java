package com.redstonetracer.net;

import static org.junit.jupiter.api.Assertions.*;

import com.redstonetracer.net.SpanningTree.BridgeId;
import com.redstonetracer.net.SpanningTree.End;
import com.redstonetracer.net.SpanningTree.Link;
import com.redstonetracer.net.SpanningTree.PortId;
import com.redstonetracer.net.SpanningTree.Role;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SpanningTreeTest {
	private final Map<String, BridgeId> bridges = new LinkedHashMap<>();
	private final List<Link<String>> links = new ArrayList<>();

	private void bridge(String name, int priority, String mac) {
		bridges.put(name, new BridgeId(priority + 1, mac));
	}

	private void link(String a, int aPort, String b, int bPort, int cost) {
		links.add(new Link<>(new End<>(a, aPort, new PortId(128, aPort + 1), cost), new End<>(b, bPort, new PortId(128, bPort + 1), cost)));
	}

	private SpanningTree<String> tree() {
		return SpanningTree.compute(bridges, links);
	}

	@Test
	void triangleBlocksOnePortOnTheWorstBridge() {
		bridge("S1", 32768, "0200.0000.0001");
		bridge("S2", 32768, "0200.0000.0002");
		bridge("S3", 32768, "0200.0000.0003");
		link("S1", 24, "S2", 24, 4);
		link("S1", 25, "S3", 24, 4);
		link("S2", 25, "S3", 25, 4);
		SpanningTree<String> t = tree();

		assertTrue(t.isRoot("S1"), "lowest MAC wins with equal priorities");
		assertEquals(Role.DESIGNATED, t.role("S1", 24));
		assertEquals(Role.DESIGNATED, t.role("S1", 25));
		assertEquals(Role.ROOT, t.role("S2", 24));
		assertEquals(Role.ROOT, t.role("S3", 24));
		assertEquals(Role.DESIGNATED, t.role("S2", 25), "S2 has the lower bridge ID on the S2-S3 link");
		assertEquals(Role.ALTERNATE, t.role("S3", 25));
		assertFalse(t.forwards("S3", 25));
		assertEquals(4, t.rootCost("S3"));
		assertEquals(-1, t.rootPort("S1"));
	}

	@Test
	void priorityBeatsMac() {
		bridge("S1", 32768, "0200.0000.0001");
		bridge("S2", 24576, "0200.0000.0009");
		link("S1", 0, "S2", 0, 19);
		SpanningTree<String> t = tree();
		assertTrue(t.isRoot("S2"));
		assertEquals(new BridgeId(24577, "0200.0000.0009"), t.rootId("S1"));
		assertEquals(Role.ROOT, t.role("S1", 0));
	}

	@Test
	void squarePicksCheapestPathAndBlocksFarSide() {
		bridge("A", 4096, "0200.0000.000a");
		bridge("B", 32768, "0200.0000.000b");
		bridge("C", 32768, "0200.0000.000c");
		bridge("D", 32768, "0200.0000.000d");
		link("A", 0, "B", 0, 19);
		link("A", 1, "C", 0, 19);
		link("B", 1, "D", 0, 19);
		link("C", 1, "D", 1, 19);
		SpanningTree<String> t = tree();
		assertTrue(t.isRoot("A"));
		assertEquals(38, t.rootCost("D"));
		assertEquals(0, t.rootPort("D"), "equal cost: the neighbor with the lower bridge ID (B) wins");
		assertEquals(Role.ALTERNATE, t.role("D", 1));
		assertEquals(Role.DESIGNATED, t.role("C", 1));
		int blocked = 0;
		for (String b : bridges.keySet()) for (int p = 0; p < 2; p++) if (!t.forwards(b, p)) blocked++;
		assertEquals(1, blocked, "a loop of four needs exactly one blocked port");
	}

	@Test
	void parallelLinksUseLowestSenderPort() {
		bridge("S1", 0, "0200.0000.0001");
		bridge("S2", 32768, "0200.0000.0002");
		link("S1", 24, "S2", 24, 4);
		link("S1", 25, "S2", 25, 4);
		SpanningTree<String> t = tree();
		assertEquals(Role.ROOT, t.role("S2", 24));
		assertEquals(Role.ALTERNATE, t.role("S2", 25));
		assertEquals(Role.DESIGNATED, t.role("S1", 25));
	}

	@Test
	void costOverrideMovesTheRootPort() {
		bridge("R", 0, "0200.0000.0001");
		bridge("X", 32768, "0200.0000.0002");
		bridge("Y", 32768, "0200.0000.0003");
		links.add(new Link<>(new End<>("R", 0, new PortId(128, 1), 4), new End<>("X", 0, new PortId(128, 1), 100)));
		link("R", 1, "Y", 0, 4);
		link("Y", 1, "X", 1, 4);
		SpanningTree<String> t = tree();
		assertEquals(1, t.rootPort("X"), "8 through Y beats 100 direct");
		assertEquals(Role.ALTERNATE, t.role("X", 0));
		assertEquals(Role.DESIGNATED, t.role("R", 0));
	}

	@Test
	void separateNetworksElectSeparateRoots() {
		bridge("A", 32768, "0200.0000.0001");
		bridge("B", 32768, "0200.0000.0002");
		bridge("C", 32768, "0200.0000.0003");
		bridge("D", 32768, "0200.0000.0004");
		link("A", 0, "B", 0, 19);
		link("C", 0, "D", 0, 19);
		SpanningTree<String> t = tree();
		assertTrue(t.isRoot("A"));
		assertTrue(t.isRoot("C"));
		assertEquals("C", t.root("D"));
	}

	@Test
	void portsWithoutBridgesForward() {
		bridge("S1", 32768, "0200.0000.0001");
		SpanningTree<String> t = tree();
		assertEquals(Role.DESIGNATED, t.role("S1", 3));
		assertTrue(t.isRoot("S1"));
	}

	@Test
	void defaultCosts() {
		assertEquals(100, SpanningTree.defaultCost(10));
		assertEquals(19, SpanningTree.defaultCost(100));
		assertEquals(4, SpanningTree.defaultCost(1000));
		assertEquals(2, SpanningTree.defaultCost(10000));
	}

	@Test
	void portIdText() {
		assertEquals("128.25", new PortId(128, 25).toString());
		assertTrue(new PortId(64, 30).compareTo(new PortId(128, 1)) < 0);
	}
}
