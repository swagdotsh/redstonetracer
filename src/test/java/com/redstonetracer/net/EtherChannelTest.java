package com.redstonetracer.net;

import static com.redstonetracer.net.EtherChannel.Mode.*;
import static org.junit.jupiter.api.Assertions.*;

import com.redstonetracer.shell.EtherChannelCli;
import org.junit.jupiter.api.Test;

class EtherChannelTest {
	@Test
	void modesNegotiateLikeIos() {
		assertTrue(EtherChannel.compatible(ON, ON));
		assertFalse(EtherChannel.compatible(ON, ACTIVE));
		assertTrue(EtherChannel.compatible(ACTIVE, ACTIVE));
		assertTrue(EtherChannel.compatible(ACTIVE, PASSIVE));
		assertFalse(EtherChannel.compatible(PASSIVE, PASSIVE));
		assertTrue(EtherChannel.compatible(DESIRABLE, AUTO));
		assertFalse(EtherChannel.compatible(AUTO, AUTO));
		assertFalse(EtherChannel.compatible(ACTIVE, DESIRABLE));
	}

	@Test
	void parsesModes() {
		assertEquals(ACTIVE, EtherChannel.Mode.parse("act"));
		assertEquals(DESIRABLE, EtherChannel.Mode.parse("d"));
		assertEquals(ON, EtherChannel.Mode.parse("on"));
		assertNull(EtherChannel.Mode.parse("a"));
		assertNull(EtherChannel.Mode.parse("x"));
	}

	@Test
	void parsesPortChannelNames() {
		assertEquals(1, EtherChannelCli.portChannel("port-channel 1"));
		assertEquals(2, EtherChannelCli.portChannel("Port-channel2"));
		assertEquals(3, EtherChannelCli.portChannel("po3"));
		assertEquals(0, EtherChannelCli.portChannel("po9"));
		assertEquals(-1, EtherChannelCli.portChannel("fa0/1"));
	}
}
