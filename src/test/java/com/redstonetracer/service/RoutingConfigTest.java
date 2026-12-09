package com.redstonetracer.service;

import static org.junit.jupiter.api.Assertions.*;

import com.redstonetracer.CodecTestUtil;
import com.redstonetracer.service.RoutingConfig.OspfNetwork;
import com.redstonetracer.service.RoutingConfig.Protocol;
import java.util.List;
import org.junit.jupiter.api.Test;

class RoutingConfigTest {
	@Test
	void classfulNetworks() {
		assertEquals(8, RoutingConfig.classfulPrefix("10.1.2.3"));
		assertEquals(8, RoutingConfig.classfulPrefix("127.0.0.1"));
		assertEquals(16, RoutingConfig.classfulPrefix("128.0.0.1"));
		assertEquals(16, RoutingConfig.classfulPrefix("172.16.5.4"));
		assertEquals(24, RoutingConfig.classfulPrefix("192.168.1.1"));
		assertEquals(-1, RoutingConfig.classfulPrefix("bad"));
		assertEquals("10.0.0.0", RoutingConfig.classfulNetwork("10.1.2.3"));
		assertEquals("172.16.0.0", RoutingConfig.classfulNetwork("172.16.5.4"));
		assertEquals("192.168.1.0", RoutingConfig.classfulNetwork("192.168.1.77"));
		assertNull(RoutingConfig.classfulNetwork("bad"));
	}

	@Test
	void ripNetworkCommandsAreClassful() {
		RoutingConfig c = new RoutingConfig();
		c.ripNetworks.add("10.0.0.0");
		assertFalse(c.ripCovers("10.1.1.1"), "RIP isn't running yet");
		c.rip = true;
		assertTrue(c.ripCovers("10.200.1.1"), "network 10.0.0.0 covers all of 10.x.x.x");
		assertFalse(c.ripCovers("192.168.1.1"));
	}

	@Test
	void ripVersions() {
		RoutingConfig c = new RoutingConfig();
		assertTrue(c.ripAccepts(1));
		assertTrue(c.ripAccepts(2));
		c.ripVersion = 2;
		assertTrue(c.ripAccepts(2));
		assertTrue(c.ripAccepts(0));
		assertFalse(c.ripAccepts(1));
	}

	@Test
	void ospfWildcardsAndAreas() {
		OspfNetwork lan = new OspfNetwork("192.168.1.0", "0.0.0.255", 0);
		assertTrue(lan.matches("192.168.1.200"));
		assertFalse(lan.matches("192.168.2.1"));
		assertFalse(lan.matches("junk"));
		assertTrue(new OspfNetwork("0.0.0.0", "255.255.255.255", 0).matches("8.8.8.8"));

		RoutingConfig c = new RoutingConfig();
		c.ospfNetworks.add(lan);
		c.ospfNetworks.add(new OspfNetwork("10.0.0.0", "0.0.0.3", 1));
		assertEquals(-1, c.ospfArea("192.168.1.5"), "OSPF isn't running yet");
		c.ospfProcess = 1;
		assertEquals(0, c.ospfArea("192.168.1.5"));
		assertEquals(1, c.ospfArea("10.0.0.2"));
		assertEquals(-1, c.ospfArea("10.0.0.5"), "outside the /30");
	}

	@Test
	void firstMatchingOspfNetworkWins() {
		RoutingConfig c = new RoutingConfig();
		c.ospfProcess = 1;
		c.ospfNetworks.add(new OspfNetwork("10.0.0.1", "0.0.0.0", 5));
		c.ospfNetworks.add(new OspfNetwork("10.0.0.0", "0.255.255.255", 0));
		assertEquals(5, c.ospfArea("10.0.0.1"));
		assertEquals(0, c.ospfArea("10.0.0.2"));
	}

	@Test
	void runningConfig() {
		RoutingConfig c = new RoutingConfig();
		assertEquals(List.of(), c.runningConfig());

		c.rip = true;
		c.ripVersion = 2;
		c.ripAutoSummary = false;
		c.ripPassive.add("GigabitEthernet0/0");
		c.ripNetworks.add("192.168.1.0");
		c.ospfProcess = 10;
		c.ospfRouterId = "1.1.1.1";
		c.ospfDefault = true;
		c.ospfNetworks.add(new OspfNetwork("10.0.0.0", "0.0.0.3", 0));

		assertEquals(List.of(
			"router rip",
			" version 2",
			" passive-interface GigabitEthernet0/0",
			" network 192.168.1.0",
			" no auto-summary",
			"!",
			"router ospf 10",
			" router-id 1.1.1.1",
			" network 10.0.0.0 0.0.0.3 area 0",
			" default-information originate",
			"!"), c.runningConfig());
		assertTrue(c.originatesDefault(Protocol.OSPF));
		assertFalse(c.originatesDefault(Protocol.RIP));
	}

	@Test
	void resetClearsOnlyThatProtocol() {
		RoutingConfig c = new RoutingConfig();
		c.rip = true;
		c.ripNetworks.add("10.0.0.0");
		c.ospfProcess = 1;
		c.resetRip();
		assertFalse(c.rip);
		assertTrue(c.ripNetworks.isEmpty());
		assertTrue(c.ospf());
		c.resetOspf();
		assertFalse(c.ospf());
	}

	@Test
	void savesAndLoads() {
		RoutingConfig c = new RoutingConfig();
		c.rip = true;
		c.ripVersion = 2;
		c.ripDefault = true;
		c.ripNetworks.add("172.16.0.0");
		c.ripPassive.add("g0/1");
		c.ospfProcess = 7;
		c.ospfRouterId = "2.2.2.2";
		c.ospfNetworks.add(new OspfNetwork("10.0.0.0", "0.0.0.255", 2));
		c.ospfPassive.add("g0/0");

		RoutingConfig loaded = new RoutingConfig();
		loaded.ospfNetworks.add(new OspfNetwork("1.1.1.1", "0.0.0.0", 9));
		loaded.load(CodecTestUtil.roundTrip(RoutingConfig.Saved.CODEC, c.save()));
		assertEquals(c.save(), loaded.save());
		assertEquals(c.runningConfig(), loaded.runningConfig());
	}

	@Test
	void emptySaveLoadsAsDefaults() {
		RoutingConfig loaded = new RoutingConfig();
		loaded.load(CodecTestUtil.parse(RoutingConfig.Saved.CODEC, "{}"));
		assertEquals(new RoutingConfig().save(), loaded.save());
	}
}
