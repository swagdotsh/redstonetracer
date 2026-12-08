package com.redstonetracer.lab;

import static org.junit.jupiter.api.Assertions.*;

import com.redstonetracer.Codecs;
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
		assertEquals(goal, Codecs.roundTrip(LabGoal.CODEC, goal));
		assertEquals(new LabGoal(Type.PING, "", "", "", ""), Codecs.parse(LabGoal.CODEC, "{\"Type\":\"whatever\"}"),
			"labs pasted from a newer version still load");
	}
}
