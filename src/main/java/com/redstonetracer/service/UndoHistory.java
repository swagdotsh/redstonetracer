package com.redstonetracer.service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.TagValueInput;
import org.jspecify.annotations.Nullable;

public final class UndoHistory {
	public static final int MAX = 50;

	static final Set<String> IGNORED = Set.of("Links", "Mac", "Owner", "OwnerName", "Locked", "PortLayout", "StpBlocked", "Startup",
		"StartupText", "StartupTracked", "Clients", "Registrar", "CallLog", "Number", "PrintJobs", "NextJobId", "PagesPrinted", "DhcpLeases",
		"DhcpBindings", "Inbox", "Mailboxes", "AccessPoint", "ServicesInitialized");

	public record Entry(String label, CompoundTag before, CompoundTag after) {}

	private final Deque<Entry> undo = new ArrayDeque<>();
	private final Deque<Entry> redo = new ArrayDeque<>();
	private int version;

	public int version() { return version; }

	public static CompoundTag tracked(CompoundTag full) {
		CompoundTag tag = full.copy();
		for (String key : List.copyOf(tag.keySet())) if (IGNORED.contains(key)) tag.remove(key);
		return tag;
	}

	private static HolderLookup.@Nullable Provider registries(BlockEntity be) {
		return be.getLevel() == null ? null : be.getLevel().registryAccess();
	}

	public static @Nullable CompoundTag snapshot(BlockEntity be) {
		HolderLookup.Provider reg = registries(be);
		return reg == null ? null : tracked(be.saveCustomOnly(reg));
	}

	public <T> T record(BlockEntity be, Supplier<String> label, Supplier<T> change) {
		CompoundTag before = snapshot(be);
		T result = change.get();
		CompoundTag after = snapshot(be);
		if (before != null && after != null && !before.equals(after)) push(new Entry(label.get(), before, after));
		return result;
	}

	public void push(Entry entry) {
		undo.push(entry);
		while (undo.size() > MAX) undo.removeLast();
		redo.clear();
		version++;
	}

	public boolean canUndo() { return !undo.isEmpty(); }

	public boolean canRedo() { return !redo.isEmpty(); }

	public @Nullable String undoLabel() { return undo.isEmpty() ? null : undo.peek().label(); }

	public @Nullable String redoLabel() { return redo.isEmpty() ? null : redo.peek().label(); }

	public void clear() {
		undo.clear();
		redo.clear();
	}

	public @Nullable String undo(BlockEntity be) {
		if (undo.isEmpty()) return null;
		Entry e = undo.pop();
		if (!apply(be, e.after(), e.before())) {
			undo.push(e);
			return null;
		}
		redo.push(e);
		version++;
		return e.label();
	}

	public @Nullable String redo(BlockEntity be) {
		if (redo.isEmpty()) return null;
		Entry e = redo.pop();
		if (!apply(be, e.before(), e.after())) {
			redo.push(e);
			return null;
		}
		undo.push(e);
		version++;
		return e.label();
	}

	public static CompoundTag revert(CompoundTag current, CompoundTag from, CompoundTag to) {
		CompoundTag tag = current.copy();
		Set<String> keys = new HashSet<>(from.keySet());
		keys.addAll(to.keySet());
		for (String key : keys) {
			if (Objects.equals(from.get(key), to.get(key))) continue;
			if (to.contains(key)) tag.put(key, to.get(key).copy());
			else tag.remove(key);
		}
		return tag;
	}

	private static boolean apply(BlockEntity be, CompoundTag from, CompoundTag to) {
		HolderLookup.Provider reg = registries(be);
		if (reg == null) return false;
		CompoundTag next = revert(be.saveCustomOnly(reg), from, to);
		be.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING, reg, next));
		be.setChanged();
		return true;
	}
}
