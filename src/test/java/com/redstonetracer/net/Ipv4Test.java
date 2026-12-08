package com.redstonetracer.net;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class Ipv4Test {
	private static int ip(String s) {
		return Ipv4.parse(s);
	}

	@Test
	void parsesAndFormatsAddresses() {
		assertEquals(0xC0A8010A, ip("192.168.1.10"));
		assertEquals(0, ip("0.0.0.0"));
		assertEquals(-1, ip("255.255.255.255"));
		assertEquals("192.168.1.10", Ipv4.format(ip("192.168.1.10")));
		assertEquals("255.255.255.255", Ipv4.format(-1));
		assertEquals("10.0.0.1", Ipv4.format(ip("010.000.000.001")));
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "1.2.3", "1.2.3.4.5", "256.1.1.1", "a.b.c.d", "1..2.3", "1.2.3.", "0001.1.1.1", " 1.2.3.4", "-1.2.3.4", "1.2.3.4/24"})
	void rejectsInvalidAddresses(String s) {
		assertNull(Ipv4.parse(s));
		assertFalse(Ipv4.isValid(s));
	}

	@Test
	void masksAndPrefixes() {
		assertEquals(0, Ipv4.maskOf(0));
		assertEquals(ip("255.0.0.0"), Ipv4.maskOf(8));
		assertEquals(ip("255.255.255.0"), Ipv4.maskOf(24));
		assertEquals(ip("255.255.255.252"), Ipv4.maskOf(30));
		assertEquals(-1, Ipv4.maskOf(32));

		assertEquals(0, Ipv4.prefixOf("0.0.0.0"));
		assertEquals(24, Ipv4.prefixOf("255.255.255.0"));
		assertEquals(26, Ipv4.prefixOf("255.255.255.192"));
		assertEquals(32, Ipv4.prefixOf("255.255.255.255"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"255.255.0.255", "0.255.255.255", "255.255.255.1", "nope"})
	void rejectsNonContiguousMasks(String mask) {
		assertEquals(-1, Ipv4.prefixOf(mask));
	}

	@Test
	void everyPrefixRoundTripsThroughItsMask() {
		for (int p = 0; p <= 32; p++) {
			assertEquals(p, Ipv4.prefixOf(Ipv4.format(Ipv4.maskOf(p))), "prefix /" + p);
		}
	}

	@Test
	void parsesCidr() {
		assertArrayEquals(new int[] {ip("10.0.0.0"), 8}, Ipv4.parseCidr("10.0.0.0/8"));
		assertArrayEquals(new int[] {ip("192.168.1.1"), 32}, Ipv4.parseCidr("192.168.1.1/32"));
		assertNull(Ipv4.parseCidr("10.0.0.0"));
		assertNull(Ipv4.parseCidr("10.0.0.0/"));
		assertNull(Ipv4.parseCidr("10.0.0.0/33"));
		assertNull(Ipv4.parseCidr("10.0.0.0/abc"));
		assertNull(Ipv4.parseCidr("10.0.0/8"));
	}

	@Test
	void networkAndBroadcast() {
		int a = ip("192.168.1.77");
		assertEquals("192.168.1.64", Ipv4.format(Ipv4.network(a, 26)));
		assertEquals("192.168.1.127", Ipv4.format(Ipv4.broadcast(a, 26)));
		assertEquals("0.0.0.0", Ipv4.format(Ipv4.network(a, 0)));
		assertEquals("255.255.255.255", Ipv4.format(Ipv4.broadcast(a, 0)));
		assertEquals("192.168.1.77", Ipv4.format(Ipv4.network(a, 32)));
	}

	@Test
	void hostAddresses() {
		assertFalse(Ipv4.isHostAddress(ip("192.168.1.64"), 26), "network address");
		assertFalse(Ipv4.isHostAddress(ip("192.168.1.127"), 26), "broadcast address");
		assertTrue(Ipv4.isHostAddress(ip("192.168.1.65"), 26));
		assertTrue(Ipv4.isHostAddress(ip("10.0.0.0"), 31), "/31 point-to-point links use both addresses");
		assertTrue(Ipv4.isHostAddress(ip("10.0.0.1"), 31));
		assertTrue(Ipv4.isHostAddress(ip("10.0.0.5"), 32));
	}

	@Test
	void subnetsLoopbackAndPrivateRanges() {
		assertTrue(Ipv4.inSubnet("192.168.1.200", "192.168.1.0", 24));
		assertFalse(Ipv4.inSubnet("192.168.2.1", "192.168.1.0", 24));
		assertTrue(Ipv4.inSubnet("192.168.2.1", "192.168.1.0", 16));
		assertFalse(Ipv4.inSubnet("garbage", "192.168.1.0", 24));

		assertTrue(Ipv4.isLoopback("127.0.0.1"));
		assertTrue(Ipv4.isLoopback("127.255.0.9"));
		assertFalse(Ipv4.isLoopback("128.0.0.1"));

		assertTrue(Ipv4.isPrivate("10.1.2.3"));
		assertTrue(Ipv4.isPrivate("172.16.0.1"));
		assertTrue(Ipv4.isPrivate("172.31.255.254"));
		assertFalse(Ipv4.isPrivate("172.32.0.1"));
		assertTrue(Ipv4.isPrivate("192.168.0.1"));
		assertFalse(Ipv4.isPrivate("192.169.0.1"));
		assertTrue(Ipv4.isPrivate("100.64.0.1"), "carrier-grade NAT range");
		assertFalse(Ipv4.isPrivate("8.8.8.8"));
	}
}
