package com.redstonetracer.net;

import static org.junit.jupiter.api.Assertions.*;

import java.util.BitSet;
import org.junit.jupiter.api.Test;

class VlanListTest {
	@Test
	void parsesListsAndRanges() {
		BitSet s = VlanList.parse("1,10, 20-22");
		assertNotNull(s);
		assertEquals("1,10,20-22", VlanList.format(s));
		assertTrue(s.get(21));
		assertFalse(s.get(2));
	}

	@Test
	void allAndNone() {
		assertTrue(VlanList.isAll(VlanList.parse("all")));
		assertEquals("1-4094", VlanList.format(VlanList.parse("ALL")));
		assertTrue(VlanList.parse("none").isEmpty());
		assertEquals("none", VlanList.format(new BitSet()));
		assertFalse(VlanList.isAll(VlanList.parse("1-4093")));
	}

	@Test
	void rejectsBadInput() {
		assertNull(VlanList.parse("0"));
		assertNull(VlanList.parse("4095"));
		assertNull(VlanList.parse("10-5"));
		assertNull(VlanList.parse("1,,2"));
		assertNull(VlanList.parse("ten"));
		assertNull(VlanList.parse(""));
	}

	@Test
	void mergesAdjacentRanges() {
		BitSet s = VlanList.parse("5-9,10,11-12,30");
		assertEquals("5-12,30", VlanList.format(s));
	}
}
