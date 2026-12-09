package com.redstonetracer.shell;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class StpCliTest {
	@Test
	void parsesVlanLists() {
		assertEquals(new TreeSet<>(List.of(1)), StpCli.parseVlans("1"));
		assertEquals(new TreeSet<>(List.of(1, 10, 20)), StpCli.parseVlans("1,10,20"));
		assertEquals(new TreeSet<>(List.of(10, 11, 12, 30)), StpCli.parseVlans("10-12, 30"));
		assertNull(StpCli.parseVlans("0"));
		assertNull(StpCli.parseVlans("4095"));
		assertNull(StpCli.parseVlans("12-10"));
		assertNull(StpCli.parseVlans("1,,2"));
		assertNull(StpCli.parseVlans("ten"));
	}

	@Test
	void prioritiesComeInStepsOf4096() {
		assertEquals(0, StpCli.parsePriority("0"));
		assertEquals(4096, StpCli.parsePriority("4096"));
		assertEquals(61440, StpCli.parsePriority("61440"));
		assertEquals(-1, StpCli.parsePriority("4000"));
		assertEquals(-1, StpCli.parsePriority("65536"));
		assertEquals(-1, StpCli.parsePriority("-4096"));
		assertEquals(-1, StpCli.parsePriority("high"));
	}
}
