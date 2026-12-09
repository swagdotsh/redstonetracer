package com.redstonetracer.shell;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class CdpCliTest {
	@Test
	void abbreviatesInterfaceNames() {
		assertEquals("Gig 0/1", CdpCli.shortName("GigabitEthernet0/1"));
		assertEquals("Fas 0/24", CdpCli.shortName("FastEthernet0/24"));
		assertEquals("Ser 0/0/0", CdpCli.shortName("Serial0/0/0"));
		assertEquals("Port 0", CdpCli.shortName("Port 0"));
	}
}
