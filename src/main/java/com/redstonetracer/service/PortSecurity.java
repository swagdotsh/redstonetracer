package com.redstonetracer.service;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class PortSecurity {
	public enum Violation { SHUTDOWN, RESTRICT, PROTECT }

	public enum Verdict { ALLOW, LEARNED, DROP, SHUTDOWN }

	public boolean enabled;
	public int maximum = 1;
	public boolean sticky;
	public Violation violation = Violation.SHUTDOWN;
	public final Set<String> staticMacs = new LinkedHashSet<>();
	public final Set<String> stickyMacs = new LinkedHashSet<>();
	public final transient Set<String> dynamicMacs = new LinkedHashSet<>();
	public boolean errDisabled;
	public transient int violations;
	public transient String lastViolator = "";

	public int secureCount() {
		return staticMacs.size() + stickyMacs.size() + dynamicMacs.size();
	}

	public boolean knows(String mac) {
		return staticMacs.contains(mac) || stickyMacs.contains(mac) || dynamicMacs.contains(mac);
	}

	public boolean wouldAdmit(String mac) {
		return !enabled || knows(mac) || secureCount() < maximum;
	}

	public Verdict admit(String mac) {
		if (!enabled || knows(mac)) return Verdict.ALLOW;
		if (secureCount() < maximum) {
			(sticky ? stickyMacs : dynamicMacs).add(mac);
			return Verdict.LEARNED;
		}
		violations++;
		lastViolator = mac;
		if (violation == Violation.SHUTDOWN) {
			errDisabled = true;
			dynamicMacs.clear();
			return Verdict.SHUTDOWN;
		}
		return Verdict.DROP;
	}

	public void setSticky(boolean on) {
		sticky = on;
		if (on) {
			stickyMacs.addAll(dynamicMacs);
			dynamicMacs.clear();
		} else {
			stickyMacs.clear();
		}
	}

	public void disable() {
		enabled = false;
		dynamicMacs.clear();
		errDisabled = false;
	}

	public boolean isDefault() {
		return !enabled && maximum == 1 && !sticky && violation == Violation.SHUTDOWN && staticMacs.isEmpty() && stickyMacs.isEmpty();
	}

	public record Saved(int port, boolean enabled, int maximum, boolean sticky, String violation, List<String> staticMacs,
						List<String> stickyMacs, boolean errDisabled) {
		public static final Codec<Saved> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("Port").forGetter(Saved::port),
			Codec.BOOL.optionalFieldOf("Enabled", false).forGetter(Saved::enabled),
			Codec.INT.optionalFieldOf("Maximum", 1).forGetter(Saved::maximum),
			Codec.BOOL.optionalFieldOf("Sticky", false).forGetter(Saved::sticky),
			Codec.STRING.optionalFieldOf("Violation", "SHUTDOWN").forGetter(Saved::violation),
			Codec.STRING.listOf().optionalFieldOf("StaticMacs", List.of()).forGetter(Saved::staticMacs),
			Codec.STRING.listOf().optionalFieldOf("StickyMacs", List.of()).forGetter(Saved::stickyMacs),
			Codec.BOOL.optionalFieldOf("ErrDisabled", false).forGetter(Saved::errDisabled)
		).apply(i, Saved::new));
	}

	public Saved save(int port) {
		return new Saved(port, enabled, maximum, sticky, violation.name(), List.copyOf(staticMacs), List.copyOf(stickyMacs), errDisabled);
	}

	public void load(Saved s) {
		enabled = s.enabled();
		maximum = Math.max(1, s.maximum());
		sticky = s.sticky();
		try {
			violation = Violation.valueOf(s.violation());
		} catch (IllegalArgumentException e) {
			violation = Violation.SHUTDOWN;
		}
		staticMacs.clear();
		staticMacs.addAll(s.staticMacs());
		stickyMacs.clear();
		stickyMacs.addAll(s.stickyMacs());
		dynamicMacs.clear();
		errDisabled = s.errDisabled();
	}
}
