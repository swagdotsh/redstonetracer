package com.redstonetracer.service;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class UndoHistoryTest {
	private static CompoundTag tag(String... pairs) {
		CompoundTag t = new CompoundTag();
		for (int i = 0; i < pairs.length; i += 2) t.putString(pairs[i], pairs[i + 1]);
		return t;
	}

	@Test
	void revertOnlyTouchesKeysTheChangeTouched() {
		CompoundTag before = tag("Hostname", "R1", "Inbox", "a");
		CompoundTag after = tag("Hostname", "R2", "Inbox", "a");
		CompoundTag current = tag("Hostname", "R2", "Inbox", "a,b", "Links", "x");
		CompoundTag undone = UndoHistory.revert(current, after, before);
		assertEquals("R1", undone.getStringOr("Hostname", ""));
		assertEquals("a,b", undone.getStringOr("Inbox", ""), "mail that arrived since stays");
		assertEquals("x", undone.getStringOr("Links", ""), "cables are never undone");
	}

	@Test
	void revertRemovesKeysThatDidNotExistBefore() {
		CompoundTag before = tag("Hostname", "R1");
		CompoundTag after = tag("Hostname", "R1", "StaticRoutes", "r");
		CompoundTag undone = UndoHistory.revert(after, after, before);
		assertFalse(undone.contains("StaticRoutes"));
		CompoundTag redone = UndoHistory.revert(undone, before, after);
		assertEquals("r", redone.getStringOr("StaticRoutes", ""));
	}

	@Test
	void trackedIgnoresIdentityAndRuntimeKeys() {
		CompoundTag t = UndoHistory.tracked(tag("Hostname", "PC1", "Mac", "m", "Links", "l", "Inbox", "i", "PrintJobs", "p", "Files", "f"));
		assertEquals(tag("Hostname", "PC1", "Files", "f"), t);
	}

	@Test
	void historyStacks() {
		UndoHistory h = new UndoHistory();
		assertFalse(h.canUndo());
		for (int i = 0; i < UndoHistory.MAX + 5; i++) h.push(new UndoHistory.Entry("change " + i, tag(), tag("K", String.valueOf(i))));
		assertTrue(h.canUndo());
		assertEquals("change " + (UndoHistory.MAX + 4), h.undoLabel());
		assertNull(h.redoLabel());
	}
}
