package com.redstonetracer.net;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

class MacTest {
	@RepeatedTest(20)
	void randomMacsAreLocallyAdministeredUnicast() {
		String mac = Mac.random();
		assertTrue(mac.matches("02[0-9a-f]{10}"), mac);
	}

	@Test
	void formats() {
		assertEquals("02:60:d0:a1:b2:c3", Mac.linux("0260d0a1b2c3"));
		assertEquals("0260.d0a1.b2c3", Mac.dotted("0260d0a1b2c3"));
		assertEquals("", Mac.linux(null));
		assertEquals("", Mac.linux("0260"));
		assertEquals("", Mac.dotted(null));
	}

	@Test
	void parsesEveryCommonNotation() {
		assertEquals("0260d0a1b2c3", Mac.parse("0260.D0A1.B2C3"));
		assertEquals("0260d0a1b2c3", Mac.parse("02:60:d0:a1:b2:c3"));
		assertEquals("0260d0a1b2c3", Mac.parse("02-60-D0-A1-B2-C3"));
		assertEquals("0260d0a1b2c3", Mac.parse("0260d0a1b2c3"));
		assertNull(Mac.parse("0260.d0a1.b2"));
		assertNull(Mac.parse("0260.d0a1.b2c3.44"));
		assertNull(Mac.parse("zz60.d0a1.b2c3"));
	}
}
