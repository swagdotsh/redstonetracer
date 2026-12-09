package com.redstonetracer.sim;

import static com.redstonetracer.net.NetworkSimulator.EchoStatus.REPLY;
import static com.redstonetracer.sim.TestWorld.cli;
import static com.redstonetracer.sim.TestWorld.ping;
import static org.junit.jupiter.api.Assertions.*;

import com.redstonetracer.block.entity.PcBlockEntity;
import com.redstonetracer.block.entity.RouterBlockEntity;
import com.redstonetracer.block.entity.SwitchBlockEntity;
import com.redstonetracer.net.Cables.CableType;
import com.redstonetracer.net.EtherChannel;
import com.redstonetracer.net.NetworkSimulator.Echo;
import com.redstonetracer.net.SpanningTree;
import com.redstonetracer.net.Stp;
import java.util.List;
import org.junit.jupiter.api.Test;

class NetworkTest {
	private static final CableType STRAIGHT = CableType.STRAIGHT;
	private static final CableType CROSS = CableType.CROSSOVER;
	private static final int G1 = SwitchBlockEntity.FAST_PORTS;
	private static final int G2 = SwitchBlockEntity.FAST_PORTS + 1;

	private static String why(Echo e) {
		return e.status() + ": " + e.reason();
	}

	@Test
	void pingAcrossOneSwitch() {
		TestWorld w = new TestWorld();
		PcBlockEntity a = w.pc("192.168.1.10", 24, ""), b = w.pc("192.168.1.11", 24, "");
		SwitchBlockEntity sw = w.sw("S1");
		w.cable(a, 0, sw, 0, STRAIGHT);
		w.cable(b, 0, sw, 1, STRAIGHT);
		w.boot();
		assertEquals(REPLY, ping(a, "192.168.1.11").status());

		cli(sw, "enable", "configure terminal", "interface fa0/2", "shutdown", "end");
		Echo e = ping(a, "192.168.1.11");
		assertNotEquals(REPLY, e.status());
		cli(sw, "enable", "configure terminal", "interface fa0/2", "no shutdown", "end");
		assertEquals(REPLY, ping(a, "192.168.1.11").status());
	}

	@Test
	void wrongCableBreaksTheLink() {
		TestWorld w = new TestWorld();
		PcBlockEntity a = w.pc("10.0.0.1", 24, ""), b = w.pc("10.0.0.2", 24, "");
		SwitchBlockEntity sw = w.sw("S1");
		w.cable(a, 0, sw, 0, CROSS);
		w.cable(b, 0, sw, 1, STRAIGHT);
		w.boot();
		assertNotNull(sw.cableProblem(0));
		assertNotEquals(REPLY, ping(a, "10.0.0.2").status());
	}

	@Test
	void vlansSeparateHosts() {
		TestWorld w = new TestWorld();
		PcBlockEntity a = w.pc("192.168.1.10", 24, ""), b = w.pc("192.168.1.11", 24, "");
		SwitchBlockEntity sw = w.sw("S1");
		w.cable(a, 0, sw, 0, STRAIGHT);
		w.cable(b, 0, sw, 1, STRAIGHT);
		w.boot();
		cli(sw, "enable", "configure terminal", "vlan 10", "exit", "interface fa0/2", "switchport access vlan 10", "end");
		assertNotEquals(REPLY, ping(a, "192.168.1.11").status());
		cli(sw, "enable", "configure terminal", "interface fa0/1", "switchport access vlan 10", "end");
		assertEquals(REPLY, ping(a, "192.168.1.11").status());
	}

	@Test
	void routerConnectsTwoSubnets() {
		TestWorld w = new TestWorld();
		PcBlockEntity a = w.pc("10.0.1.10", 24, "10.0.1.1"), b = w.pc("10.0.2.10", 24, "10.0.2.1");
		SwitchBlockEntity s1 = w.sw("S1"), s2 = w.sw("S2");
		RouterBlockEntity r = w.router("R1");
		w.cable(a, 0, s1, 0, STRAIGHT);
		w.cable(b, 0, s2, 0, STRAIGHT);
		w.cable(s1, G1, r, 0, STRAIGHT);
		w.cable(s2, G1, r, 1, STRAIGHT);
		w.boot();
		assertNotEquals(REPLY, ping(a, "10.0.2.10").status());
		List<String> out = cli(r, "enable", "configure terminal",
			"interface g0/0", "ip address 10.0.1.1 255.255.255.0", "no shutdown", "exit",
			"interface g0/1", "ip address 10.0.2.1 255.255.255.0", "no shutdown", "end");
		assertTrue(out.stream().noneMatch(l -> l.startsWith("%") && l.contains("Invalid")), out.toString());
		Echo e = ping(a, "10.0.2.10");
		assertEquals(REPLY, e.status(), why(e));
		assertEquals(1, e.routerHops());
		assertTrue(cli(r, "show ip interface g0/0").stream().anyMatch(l -> l.contains("Internet address is 10.0.1.1/24")));
	}

	@Test
	void routerOnAStick() {
		TestWorld w = new TestWorld();
		PcBlockEntity a = w.pc("10.0.10.10", 24, "10.0.10.1"), b = w.pc("10.0.20.10", 24, "10.0.20.1");
		SwitchBlockEntity sw = w.sw("S1");
		RouterBlockEntity r = w.router("R1");
		w.cable(a, 0, sw, 0, STRAIGHT);
		w.cable(b, 0, sw, 1, STRAIGHT);
		w.cable(sw, G1, r, 0, STRAIGHT);
		w.boot();
		cli(sw, "enable", "configure terminal", "vlan 10", "vlan 20", "exit",
			"interface fa0/1", "switchport access vlan 10", "interface fa0/2", "switchport access vlan 20",
			"interface g0/1", "switchport mode trunk", "end");
		List<String> out = cli(r, "enable", "configure terminal", "interface g0/0", "no shutdown", "exit",
			"interface g0/0.10", "encapsulation dot1Q 10", "ip address 10.0.10.1 255.255.255.0", "exit",
			"interface g0/0.20", "encapsulation dot1Q 20", "ip address 10.0.20.1 255.255.255.0", "end");
		Echo e = ping(a, "10.0.20.10");
		assertTrue(out.stream().noneMatch(l -> l.contains("Invalid input")), out.toString());
		assertEquals(REPLY, e.status(), why(e));

		cli(sw, "enable", "configure terminal", "interface g0/1", "switchport trunk allowed vlan remove 20", "end");
		e = ping(a, "10.0.20.10");
		assertNotEquals(REPLY, e.status());
		assertTrue(String.valueOf(e.reason()).contains("VLAN 20"), why(e));
	}

	private static SwitchBlockEntity[] trunkedPair(TestWorld w, PcBlockEntity a, PcBlockEntity b) {
		SwitchBlockEntity s1 = w.sw("S1"), s2 = w.sw("S2");
		w.cable(a, 0, s1, 0, STRAIGHT);
		w.cable(b, 0, s2, 0, STRAIGHT);
		w.cable(s1, G1, s2, G1, CROSS);
		w.boot();
		for (SwitchBlockEntity s : new SwitchBlockEntity[] {s1, s2}) {
			cli(s, "enable", "configure terminal", "vlan 10", "exit", "interface fa0/1", "switchport access vlan 10",
				"interface g0/1", "switchport mode trunk", "end");
		}
		return new SwitchBlockEntity[] {s1, s2};
	}

	@Test
	void trunkCarriesVlansBetweenSwitches() {
		TestWorld w = new TestWorld();
		PcBlockEntity a = w.pc("10.0.0.1", 24, ""), b = w.pc("10.0.0.2", 24, "");
		SwitchBlockEntity[] s = trunkedPair(w, a, b);
		assertEquals(REPLY, ping(a, "10.0.0.2").status());

		cli(s[0], "enable", "configure terminal", "interface g0/1", "switchport trunk allowed vlan 1,20", "end");
		Echo e = ping(a, "10.0.0.2");
		assertNotEquals(REPLY, e.status());
		assertTrue(String.valueOf(e.reason()).contains("VLAN 10"), why(e));
		assertTrue(cli(s[0], "show interfaces trunk").stream().anyMatch(l -> l.contains("1,20")));
	}

	@Test
	void nativeVlanMismatchIsExplained() {
		TestWorld w = new TestWorld();
		PcBlockEntity a = w.pc("10.0.0.1", 24, ""), b = w.pc("10.0.0.2", 24, "");
		SwitchBlockEntity s1 = w.sw("S1"), s2 = w.sw("S2");
		w.cable(a, 0, s1, 0, STRAIGHT);
		w.cable(b, 0, s2, 0, STRAIGHT);
		w.cable(s1, G1, s2, G1, CROSS);
		w.boot();
		cli(s1, "enable", "configure terminal", "vlan 99", "exit", "interface g0/1", "switchport mode trunk", "switchport trunk native vlan 99", "end");
		cli(s2, "enable", "configure terminal", "interface g0/1", "switchport mode trunk", "end");
		assertEquals(99, s2.nativeMismatchWith(G1));
		Echo e = ping(a, "10.0.0.2");
		assertNotEquals(REPLY, e.status());
		assertTrue(String.valueOf(e.reason()).contains("native VLAN mismatch"), why(e));
	}

	private static SwitchBlockEntity[] triangle(TestWorld w, PcBlockEntity a, PcBlockEntity b) {
		SwitchBlockEntity s1 = w.sw("S1"), s2 = w.sw("S2"), s3 = w.sw("S3");
		w.cable(a, 0, s1, 0, STRAIGHT);
		w.cable(b, 0, s3, 0, STRAIGHT);
		w.cable(s1, G1, s2, G1, CROSS);
		w.cable(s2, G2, s3, G1, CROSS);
		w.cable(s3, G2, s1, G2, CROSS);
		w.boot();
		return new SwitchBlockEntity[] {s1, s2, s3};
	}

	private static int blockedPorts(SwitchBlockEntity... switches) {
		int n = 0;
		for (SwitchBlockEntity s : switches) {
			SpanningTree<SwitchBlockEntity> tree = Stp.tree(s, 1);
			for (int p = 0; p < SwitchBlockEntity.PORTS; p++) if (s.isLinkUp(p) && !tree.forwards(s, p)) n++;
		}
		return n;
	}

	@Test
	void spanningTreeBreaksALoop() {
		TestWorld w = new TestWorld();
		PcBlockEntity a = w.pc("10.0.0.1", 24, ""), b = w.pc("10.0.0.2", 24, "");
		SwitchBlockEntity[] s = triangle(w, a, b);
		assertEquals(1, blockedPorts(s));
		Echo e = ping(a, "10.0.0.2");
		assertEquals(REPLY, e.status(), why(e));
	}

	@Test
	void loopWithoutSpanningTreeIsAStorm() {
		TestWorld w = new TestWorld();
		PcBlockEntity a = w.pc("10.0.0.1", 24, ""), b = w.pc("10.0.0.2", 24, "");
		SwitchBlockEntity[] s = triangle(w, a, b);
		for (SwitchBlockEntity sw : s) cli(sw, "enable", "configure terminal", "no spanning-tree vlan 1", "end");
		Echo e = ping(a, "10.0.0.2");
		assertNotEquals(REPLY, e.status());
		assertTrue(String.valueOf(e.reason()).toLowerCase().contains("storm"), why(e));
	}

	private static SwitchBlockEntity[] doubleLinked(TestWorld w, PcBlockEntity a, PcBlockEntity b) {
		SwitchBlockEntity s1 = w.sw("S1"), s2 = w.sw("S2");
		w.cable(a, 0, s1, 0, STRAIGHT);
		w.cable(b, 0, s2, 0, STRAIGHT);
		w.cable(s1, G1, s2, G1, CROSS);
		w.cable(s1, G2, s2, G2, CROSS);
		w.boot();
		return new SwitchBlockEntity[] {s1, s2};
	}

	@Test
	void etherChannelBundlesParallelLinks() {
		TestWorld w = new TestWorld();
		PcBlockEntity a = w.pc("10.0.0.1", 24, ""), b = w.pc("10.0.0.2", 24, "");
		SwitchBlockEntity[] s = doubleLinked(w, a, b);
		assertEquals(1, blockedPorts(s));

		cli(s[0], "enable", "configure terminal", "interface range g0/1 - 2", "channel-group 1 mode active", "end");
		cli(s[1], "enable", "configure terminal", "interface range g0/1 - 2", "channel-group 1 mode passive", "end");
		for (SwitchBlockEntity sw : s) {
			assertEquals(EtherChannel.Status.BUNDLED, EtherChannel.status(sw, G1));
			assertEquals(EtherChannel.Status.BUNDLED, EtherChannel.status(sw, G2));
		}
		assertEquals(0, blockedPorts(s));
		assertEquals(2000, EtherChannel.speed(s[0], G1));
		Echo e = ping(a, "10.0.0.2");
		assertEquals(REPLY, e.status(), why(e));
		assertTrue(cli(s[0], "show etherchannel summary").stream().anyMatch(l -> l.contains("Po1(SU)") && l.contains("Gi0/1(P)")));

		cli(s[0], "enable", "configure terminal", "interface port-channel 1", "switchport mode trunk", "end");
		assertTrue(s[0].isTrunk(G1) && s[0].isTrunk(G2));
	}

	@Test
	void passiveOnBothEndsNeverBundles() {
		TestWorld w = new TestWorld();
		PcBlockEntity a = w.pc("10.0.0.1", 24, ""), b = w.pc("10.0.0.2", 24, "");
		SwitchBlockEntity[] s = doubleLinked(w, a, b);
		for (SwitchBlockEntity sw : s) cli(sw, "enable", "configure terminal", "interface range g0/1 - 2", "channel-group 1 mode passive", "end");
		assertEquals(EtherChannel.Status.STANDALONE, EtherChannel.status(s[0], G1));
		assertEquals(1, blockedPorts(s));
		assertEquals(REPLY, ping(a, "10.0.0.2").status());
	}

	@Test
	void mismatchedMemberIsSuspended() {
		TestWorld w = new TestWorld();
		PcBlockEntity a = w.pc("10.0.0.1", 24, ""), b = w.pc("10.0.0.2", 24, "");
		SwitchBlockEntity[] s = doubleLinked(w, a, b);
		for (SwitchBlockEntity sw : s) cli(sw, "enable", "configure terminal", "interface range g0/1 - 2", "channel-group 1 mode on", "end");
		cli(s[0], "enable", "configure terminal", "interface g0/2", "switchport mode trunk", "end");
		assertEquals(EtherChannel.Status.BUNDLED, EtherChannel.status(s[0], G1));
		assertEquals(EtherChannel.Status.SUSPENDED, EtherChannel.status(s[0], G2));
		assertEquals(REPLY, ping(a, "10.0.0.2").status());
	}

	@Test
	void showInterfacesExplainsDownLinks() {
		TestWorld w = new TestWorld();
		RouterBlockEntity r = w.router("R1");
		w.boot();
		List<String> out = cli(r, "enable", "configure terminal", "interface g0/1", "no shutdown", "end", "show interfaces g0/1");
		assertTrue(out.stream().anyMatch(l -> l.contains("Down because no cable is plugged in")), out.toString());
	}
}
