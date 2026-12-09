package com.redstonetracer.block.entity;

import static org.junit.jupiter.api.Assertions.*;

import com.redstonetracer.CodecTestUtil;
import com.redstonetracer.block.entity.RouterBlockEntity.AclEntry;
import com.redstonetracer.net.Flow;
import org.junit.jupiter.api.Test;

class AclEntryTest {
	private static Flow request(String src, String dst, String proto, int port) {
		return new Flow(src, dst, proto, port, false);
	}

	private static Flow reply(String src, String dst, String proto, int port) {
		return new Flow(src, dst, proto, port, true);
	}

	/** access-list 101 deny tcp 192.168.2.0 0.0.0.255 host 192.168.1.2 eq www */
	private static final AclEntry DENY_WEB = new AclEntry(false, "192.168.2.0", "0.0.0.255", "tcp", -1, "192.168.1.2", "0.0.0.0", 80, false);

	@Test
	void standardListsOnlyLookAtTheSource() {
		AclEntry e = new AclEntry(false, "192.168.2.0", "0.0.0.255");
		assertFalse(e.extended());
		assertTrue(e.matches("192.168.2.77"));
		assertFalse(e.matches("192.168.3.77"));
		assertTrue(e.matches(request("192.168.2.5", "8.8.8.8", "udp", 53)));
		assertFalse(e.matches(request("192.168.3.5", "192.168.2.5", "icmp", -1)));
	}

	@Test
	void hostAndAnyWildcards() {
		assertTrue(new AclEntry(true, "0.0.0.0", "255.255.255.255").matches("203.0.113.9"));
		AclEntry host = new AclEntry(true, "10.0.0.5", "0.0.0.0");
		assertTrue(host.matches("10.0.0.5"));
		assertFalse(host.matches("10.0.0.6"));
		assertFalse(host.matches("not an ip"));
	}

	@Test
	void extendedMatchesProtocolSourceDestinationAndPort() {
		assertTrue(DENY_WEB.matches(request("192.168.2.10", "192.168.1.2", "tcp", 80)));
		assertFalse(DENY_WEB.matches(request("192.168.3.10", "192.168.1.2", "tcp", 80)), "wrong source");
		assertFalse(DENY_WEB.matches(request("192.168.2.10", "192.168.1.3", "tcp", 80)), "wrong destination");
		assertFalse(DENY_WEB.matches(request("192.168.2.10", "192.168.1.2", "tcp", 21)), "wrong port");
		assertFalse(DENY_WEB.matches(request("192.168.2.10", "192.168.1.2", "udp", 80)), "wrong protocol");
		assertFalse(DENY_WEB.matches(reply("192.168.2.10", "192.168.1.2", "tcp", 80)), "eq on the destination only matches requests");
	}

	@Test
	void ipMatchesEveryProtocol() {
		AclEntry any = new AclEntry(true, "0.0.0.0", "255.255.255.255", "ip", -1, "0.0.0.0", "255.255.255.255", -1, false);
		assertTrue(any.matches(request("1.2.3.4", "5.6.7.8", "icmp", -1)));
		assertTrue(any.matches(request("1.2.3.4", "5.6.7.8", "udp", 53)));
		assertTrue(any.matches(reply("1.2.3.4", "5.6.7.8", "tcp", 80)));
	}

	@Test
	void sourcePortMatchesReplies() {
		// permit tcp host 192.168.1.2 eq www any: lets the web server's answers out
		AclEntry e = new AclEntry(true, "192.168.1.2", "0.0.0.0", "tcp", 80, "0.0.0.0", "255.255.255.255", -1, false);
		assertTrue(e.matches(reply("192.168.1.2", "192.168.2.10", "tcp", 80)));
		assertFalse(e.matches(request("192.168.1.2", "192.168.2.10", "tcp", 80)));
	}

	@Test
	void establishedOnlyMatchesTcpReplies() {
		AclEntry e = new AclEntry(true, "0.0.0.0", "255.255.255.255", "tcp", -1, "0.0.0.0", "255.255.255.255", -1, true);
		assertTrue(e.matches(reply("8.8.4.4", "10.0.0.2", "tcp", 80)));
		assertFalse(e.matches(request("8.8.4.4", "10.0.0.2", "tcp", 80)));
		assertFalse(e.matches(reply("8.8.4.4", "10.0.0.2", "udp", 53)), "proto must also be tcp");
	}

	@Test
	void describesLikeIos() {
		assertEquals("tcp 192.168.2.0 0.0.0.255 host 192.168.1.2 eq www", DENY_WEB.describe());
		assertEquals("any", new AclEntry(true, "0.0.0.0", "255.255.255.255").describe());
		assertEquals("host 10.0.0.5", new AclEntry(true, "10.0.0.5", "0.0.0.0").describe());
		assertEquals("tcp any any established",
			new AclEntry(true, "0.0.0.0", "255.255.255.255", "tcp", -1, "0.0.0.0", "255.255.255.255", -1, true).describe());
		assertEquals("domain", AclEntry.portName(53));
		assertEquals("22", AclEntry.portName(22));
		assertEquals("8080", AclEntry.portName(8080));
	}

	@Test
	void savesAndLoads() {
		assertEquals(DENY_WEB, CodecTestUtil.roundTrip(AclEntry.CODEC, DENY_WEB));
	}

	@Test
	void oldStandardEntriesStillLoad() {
		AclEntry e = CodecTestUtil.parse(AclEntry.CODEC, "{\"Permit\":true,\"Address\":\"10.0.0.0\",\"Wildcard\":\"0.255.255.255\"}");
		assertEquals(new AclEntry(true, "10.0.0.0", "0.255.255.255"), e);
	}
}
