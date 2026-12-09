package com.redstonetracer.shell;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class InterfacesCliTest {
	@Test
	void lineStates() {
		assertEquals("administratively down, line protocol is down", InterfacesCli.lineState(true, false, false, true));
		assertEquals("down, line protocol is down (err-disabled)", InterfacesCli.lineState(false, true, false, true));
		assertEquals("up, line protocol is up", InterfacesCli.lineState(false, false, true, true));
		assertEquals("up, line protocol is down", InterfacesCli.lineState(false, false, false, true));
		assertEquals("down, line protocol is down", InterfacesCli.lineState(false, false, false, false));
	}

	@Test
	void speeds() {
		assertEquals("1Gb/s", InterfacesCli.speedText(1000));
		assertEquals("100Mb/s", InterfacesCli.speedText(100));
	}
}
