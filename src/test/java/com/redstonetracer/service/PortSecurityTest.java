package com.redstonetracer.service;

import static org.junit.jupiter.api.Assertions.*;

import com.redstonetracer.CodecTestUtil;
import com.redstonetracer.service.PortSecurity.Verdict;
import com.redstonetracer.service.PortSecurity.Violation;
import java.util.List;
import org.junit.jupiter.api.Test;

class PortSecurityTest {
	private static final String PC1 = "0260aaaaaaa1", PC2 = "0260aaaaaaa2", PC3 = "0260aaaaaaa3";

	private static PortSecurity enabled(int max, Violation v) {
		PortSecurity ps = new PortSecurity();
		ps.enabled = true;
		ps.maximum = max;
		ps.violation = v;
		return ps;
	}

	@Test
	void disabledPortsAdmitAnyone() {
		PortSecurity ps = new PortSecurity();
		assertEquals(Verdict.ALLOW, ps.admit(PC1));
		assertEquals(Verdict.ALLOW, ps.admit(PC2));
		assertEquals(0, ps.secureCount());
		assertTrue(ps.isDefault());
	}

	@Test
	void shutdownViolationErrDisablesThePort() {
		PortSecurity ps = enabled(1, Violation.SHUTDOWN);
		assertEquals(Verdict.LEARNED, ps.admit(PC1));
		assertEquals(Verdict.ALLOW, ps.admit(PC1));
		assertEquals(Verdict.SHUTDOWN, ps.admit(PC2));
		assertTrue(ps.errDisabled);
		assertEquals(1, ps.violations);
		assertEquals(PC2, ps.lastViolator);
		assertTrue(ps.dynamicMacs.isEmpty(), "dynamic MACs are forgotten on shutdown");
	}

	@Test
	void restrictAndProtectDropWithoutShuttingDown() {
		for (Violation v : List.of(Violation.RESTRICT, Violation.PROTECT)) {
			PortSecurity ps = enabled(2, v);
			assertEquals(Verdict.LEARNED, ps.admit(PC1));
			assertEquals(Verdict.LEARNED, ps.admit(PC2));
			assertEquals(Verdict.DROP, ps.admit(PC3));
			assertFalse(ps.errDisabled);
			assertEquals(Verdict.ALLOW, ps.admit(PC1), "known MACs still pass");
		}
	}

	@Test
	void staticMacsCountTowardsTheMaximum() {
		PortSecurity ps = enabled(1, Violation.RESTRICT);
		ps.staticMacs.add(PC1);
		assertEquals(Verdict.ALLOW, ps.admit(PC1));
		assertEquals(Verdict.DROP, ps.admit(PC2));
	}

	@Test
	void wouldAdmitDoesNotLearn() {
		PortSecurity ps = enabled(1, Violation.SHUTDOWN);
		assertTrue(ps.wouldAdmit(PC1));
		assertTrue(ps.wouldAdmit(PC2));
		assertEquals(0, ps.secureCount());
		ps.admit(PC1);
		assertFalse(ps.wouldAdmit(PC2));
		assertFalse(ps.errDisabled);
	}

	@Test
	void stickyMacs() {
		PortSecurity ps = enabled(2, Violation.SHUTDOWN);
		ps.admit(PC1);
		ps.setSticky(true);
		assertEquals(List.of(PC1), List.copyOf(ps.stickyMacs), "already learned MACs become sticky");
		assertTrue(ps.dynamicMacs.isEmpty());
		ps.admit(PC2);
		assertTrue(ps.stickyMacs.contains(PC2), "new MACs are learned as sticky");
		ps.setSticky(false);
		assertTrue(ps.stickyMacs.isEmpty());
	}

	@Test
	void disableClearsErrDisabled() {
		PortSecurity ps = enabled(1, Violation.SHUTDOWN);
		ps.admit(PC1);
		ps.admit(PC2);
		ps.disable();
		assertFalse(ps.enabled);
		assertFalse(ps.errDisabled);
		assertEquals(Verdict.ALLOW, ps.admit(PC3));
	}

	@Test
	void stickyMacsSurviveASaveButDynamicOnesDont() {
		PortSecurity ps = enabled(3, Violation.RESTRICT);
		ps.staticMacs.add(PC1);
		ps.sticky = true;
		ps.admit(PC2);
		ps.sticky = false;
		ps.admit(PC3);

		PortSecurity loaded = new PortSecurity();
		loaded.load(CodecTestUtil.roundTrip(PortSecurity.Saved.CODEC, ps.save(4)));
		assertTrue(loaded.enabled);
		assertEquals(3, loaded.maximum);
		assertEquals(Violation.RESTRICT, loaded.violation);
		assertTrue(loaded.knows(PC1));
		assertTrue(loaded.knows(PC2));
		assertFalse(loaded.knows(PC3));
		assertEquals(4, ps.save(4).port());
	}

	@Test
	void badSavedValuesFallBackToSafeDefaults() {
		PortSecurity ps = new PortSecurity();
		ps.load(new PortSecurity.Saved(0, true, 0, false, "EXPLODE", List.of(), List.of(), false));
		assertEquals(1, ps.maximum);
		assertEquals(Violation.SHUTDOWN, ps.violation);
	}
}
