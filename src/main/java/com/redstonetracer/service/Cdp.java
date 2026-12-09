package com.redstonetracer.service;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.TreeSet;

public final class Cdp {
	public static final int HOLDTIME = 180;
	public static final int TIMER = 60;

	public record Saved(boolean run, List<Integer> disabled) {
		public static final Codec<Saved> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.optionalFieldOf("Run", true).forGetter(Saved::run),
			Codec.INT.listOf().optionalFieldOf("Disabled", List.of()).forGetter(Saved::disabled)
		).apply(i, Saved::new));
	}

	private boolean run = true;
	private final TreeSet<Integer> disabled = new TreeSet<>();

	public boolean runs() { return run; }

	public void setRun(boolean on) { run = on; }

	public boolean enabledOn(int port) { return run && !disabled.contains(port); }

	public boolean disabledOn(int port) { return disabled.contains(port); }

	public void setEnabled(int port, boolean on) {
		if (on) disabled.remove(port);
		else disabled.add(port);
	}

	public boolean isDefault() { return run && disabled.isEmpty(); }

	public Saved save() { return new Saved(run, List.copyOf(disabled)); }

	public void load(Saved s) {
		run = s.run();
		disabled.clear();
		disabled.addAll(s.disabled());
	}

	public void reset() {
		run = true;
		disabled.clear();
	}
}
