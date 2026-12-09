package com.redstonetracer.lab;

import static org.junit.jupiter.api.Assertions.*;

import com.redstonetracer.CodecTestUtil;
import com.redstonetracer.lab.LabGoal.Type;
import org.junit.jupiter.api.Test;

class LabGoalTest {
	@Test
	void describesGoals() {
		assertEquals("PC1 can ping 192.168.2.10", new LabGoal(Type.PING, "PC1", "192.168.2.10", "", "").describe());
		assertEquals("Guest1 can't ping Server1", new LabGoal(Type.NO_PING, "Guest1", "Server1", "", "").describe());
		assertEquals("Laptop1 gets its address from DHCP", new LabGoal(Type.DHCP, "Laptop1", "", "", "").describe());
		assertEquals("'show ip ospf neighbor' on R1 shows \"FULL\"",
			new LabGoal(Type.OUTPUT, "R1", "show ip ospf neighbor", "FULL", "").describe());
		assertEquals("OSPF is up", new LabGoal(Type.OUTPUT, "R1", "show ip ospf neighbor", "FULL", "OSPF is up").describe(),
			"a custom label replaces the generated text");
	}

	@Test
	void validation() {
		assertEquals("Enter the device's hostname.", new LabGoal(Type.PING, " ", "1.1.1.1", "", "").validate());
		assertEquals("Enter ip or name.", new LabGoal(Type.PING, "PC1", "", "", "").validate());
		assertEquals("Enter url.", new LabGoal(Type.WEB, "PC1", "", "", "").validate());
		assertNull(new LabGoal(Type.DHCP, "PC1", "", "", "").validate(), "DHCP goals have no target");
		assertEquals("The command must be a show command.", new LabGoal(Type.OUTPUT, "R1", "reload", "x", "").validate());
		assertEquals("Enter the text the output should contain.", new LabGoal(Type.OUTPUT, "R1", "sh ip route", "", "").validate());
		assertNull(new LabGoal(Type.OUTPUT, "R1", "SHOW ip route", "O", "").validate());
		assertNull(new LabGoal(Type.PING, "PC1", "Server1", "", "").validate());
	}

	@Test
	void typeParsingFallsBackToPing() {
		assertEquals(Type.NO_PING, Type.parse("no_ping"));
		assertEquals(Type.OUTPUT, Type.parse("OUTPUT"));
		assertEquals(Type.PING, Type.parse("teleport"));
	}

	@Test
	void savesAndLoads() {
		LabGoal goal = new LabGoal(Type.OUTPUT, "R1", "show ip route", "O 10.0.0.0", "OSPF route");
		assertEquals(goal, CodecTestUtil.roundTrip(LabGoal.CODEC, goal));
		assertEquals(new LabGoal(Type.PING, "", "", "", ""), CodecTestUtil.parse(LabGoal.CODEC, "{\"Type\":\"whatever\"}"),
			"labs pasted from a newer version still load");
	}

	@Test
	void describesNewGoals() {
		assertEquals("R1 has a route to 10.0.2.1", new LabGoal(Type.ROUTE, "R1", "10.0.2.1", "", "").describe());
		assertEquals("S1 Gi0/1 is up", new LabGoal(Type.INTERFACE_UP, "S1", "Gi0/1", "", "").describe());
		assertEquals("S1 has VLAN 10 named Sales", new LabGoal(Type.VLAN, "S1", "10", "Sales", "").describe());
		assertEquals("S1 has VLAN 10", new LabGoal(Type.VLAN, "S1", "10", "", "").describe());
		assertEquals("R1's config has \"service password-encryption\"",
			new LabGoal(Type.CONFIG, "R1", "service password-encryption", "", "").describe());
		assertEquals("S1 is the root bridge for VLAN 1", new LabGoal(Type.STP_ROOT, "S1", "", "", "").describe());
		assertEquals("S1 is the root bridge for VLAN 20", new LabGoal(Type.STP_ROOT, "S1", "20", "", "").describe());
	}

	@Test
	void validatesNewGoals() {
		assertEquals("Enter an IP address, e.g. 10.0.2.1.", new LabGoal(Type.ROUTE, "R1", "10.0.2", "", "").validate());
		assertNull(new LabGoal(Type.ROUTE, "R1", "10.0.2.1", "", "").validate());
		assertEquals("Enter a VLAN id from 1 to 4094.", new LabGoal(Type.VLAN, "S1", "5000", "", "").validate());
		assertEquals("Enter a VLAN id from 1 to 4094.", new LabGoal(Type.VLAN, "S1", "ten", "", "").validate());
		assertNull(new LabGoal(Type.VLAN, "S1", "10", "", "").validate());
		assertNull(new LabGoal(Type.STP_ROOT, "S1", "", "", "").validate(), "blank means VLAN 1");
		assertNotNull(new LabGoal(Type.STP_ROOT, "S1", "0", "", "").validate());
		assertEquals("Enter config line.", new LabGoal(Type.CONFIG, "R1", " ", "", "").validate());
		assertEquals(1, new LabGoal(Type.STP_ROOT, "S1", "", "", "").stpVlan());
	}

	@Test
	void pointsAreClampedAndDefaultToOne() {
		assertEquals(1, new LabGoal(Type.PING, "PC1", "1.1.1.1", "", "").points());
		assertEquals(1, new LabGoal(Type.PING, "PC1", "1.1.1.1", "", "", 0).points());
		assertEquals(LabGoal.MAX_POINTS, new LabGoal(Type.PING, "PC1", "1.1.1.1", "", "", 9999).points());
		LabGoal goal = new LabGoal(Type.VLAN, "S1", "10", "Sales", "", 5);
		assertEquals(goal, CodecTestUtil.roundTrip(LabGoal.CODEC, goal));
		assertEquals(1, CodecTestUtil.parse(LabGoal.CODEC, "{\"Type\":\"PING\",\"Device\":\"PC1\"}").points(),
			"labs saved before points existed load with 1 point per goal");
	}
}
