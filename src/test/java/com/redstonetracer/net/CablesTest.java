package com.redstonetracer.net;

import static org.junit.jupiter.api.Assertions.*;

import com.redstonetracer.net.Cables.CableType;
import org.junit.jupiter.api.Test;

class CablesTest {
	@Test
	void idsRoundTrip() {
		for (CableType t : CableType.values()) assertEquals(t, CableType.byId(t.id()));
		assertEquals("serial_dce", CableType.SERIAL_DCE.id());
		assertNull(CableType.byId("cat9"));
	}

	@Test
	void serialEndsSwap() {
		assertEquals(CableType.SERIAL_DTE, CableType.SERIAL_DCE.otherEnd());
		assertEquals(CableType.SERIAL_DCE, CableType.SERIAL_DTE.otherEnd());
		assertEquals(CableType.STRAIGHT, CableType.STRAIGHT.otherEnd());
		assertEquals(CableType.FIBER, CableType.FIBER.otherEnd());
	}

	@Test
	void categories() {
		assertTrue(CableType.STRAIGHT.isCopper());
		assertTrue(CableType.CROSSOVER.isCopper());
		assertFalse(CableType.FIBER.isCopper());
		assertFalse(CableType.CONSOLE.isCopper());
		assertTrue(CableType.SERIAL_DCE.isSerial());
		assertTrue(CableType.SERIAL_DTE.isSerial());
		assertFalse(CableType.FIBER.isSerial());
		assertTrue(CableType.FIBER.maxLength > CableType.STRAIGHT.maxLength, "fiber should reach further than copper");
	}
}
