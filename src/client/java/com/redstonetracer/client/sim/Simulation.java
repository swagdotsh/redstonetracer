package com.redstonetracer.client.sim;

import com.redstonetracer.client.config.ClientConfig;
import com.redstonetracer.client.render.PacketAnimator;
import com.redstonetracer.net.PacketTrace;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class Simulation {
	private static final int MAX_STEPS = 600;
	private static final int MOVE_TICKS_PER_BLOCK = 3;
	private static final int PLAY_HOLD_TICKS = 16;
	private static final int DROP_COLOR = 0xFF2020;

	public record Step(int flight, PacketTrace.Flight packet, PacketTrace.Event event, int number) {}

	private static final List<Step> STEPS = new ArrayList<>();
	private static int current = -1;
	private static int nextFlight = 0;
	private static boolean playing = false;

	private static List<Vec3> moving = List.of();
	private static double movingLength = 0;
	private static int moveTicks = 0;
	private static int moveDuration = 0;
	private static int held = 0;
	private static long tick = 0;

	private Simulation() {}

	public static boolean enabled() {
		return ClientConfig.simulationMode();
	}

	public static void setEnabled(boolean on) {
		if (on == enabled()) return;
		ClientConfig.setSimulationMode(on);
		playing = false;
		if (on) PacketAnimator.clear();
		else clear();
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendOverlayMessage(Component.literal(on
				? "Simulation mode: packets wait at each device. Step with , and .  (J: event list)"
				: "Realtime mode"));
		}
	}

	public static void toggle() {
		setEnabled(!enabled());
	}

	public static void clear() {
		STEPS.clear();
		current = -1;
		nextFlight = 0;
		playing = false;
		moving = List.of();
	}

	public static List<Step> steps() {
		return STEPS;
	}

	public static int current() {
		return current;
	}

	public static @Nullable Step currentStep() {
		return current >= 0 && current < STEPS.size() ? STEPS.get(current) : null;
	}

	public static boolean playing() {
		return playing;
	}

	public static void setPlaying(boolean on) {
		playing = on && !STEPS.isEmpty();
		if (playing && current >= STEPS.size() - 1) select(0);
		held = PLAY_HOLD_TICKS;
	}

	public static void capture(List<PacketTrace.Flight> flights) {
		boolean wasAtEnd = current >= STEPS.size() - 1;
		boolean first = STEPS.isEmpty();
		for (PacketTrace.Flight f : flights) {
			int flight = nextFlight++;
			List<PacketTrace.Event> events = f.events();
			if (events.isEmpty() && !f.segments().isEmpty()) {
				PacketTrace.Segment a = f.segments().getFirst(), b = f.segments().getLast();
				events = List.of(
					new PacketTrace.Event(a.from(), a.fromPort(), 0, "", f.label().isEmpty() ? "Packet sent" : f.label() + " sent", List.of(), false),
					new PacketTrace.Event(b.to(), b.toPort(), f.segments().size(), "", f.failed() ? "Packet dropped" : "Packet arrived", List.of(), f.failed()));
			}
			for (PacketTrace.Event e : events) {
				if (STEPS.size() >= MAX_STEPS) {
					STEPS.removeFirst();
					if (current > 0) current--;
				}
				STEPS.add(new Step(flight, f, e, 0));
			}
		}
		for (int i = 0; i < STEPS.size(); i++) {
			Step s = STEPS.get(i);
			if (s.number() != i + 1) STEPS.set(i, new Step(s.flight(), s.packet(), s.event(), i + 1));
		}
		if (current >= STEPS.size()) current = STEPS.size() - 1;
		if (first && !STEPS.isEmpty()) select(0);
		else if (wasAtEnd && playing) held = PLAY_HOLD_TICKS;
	}

	public static void next() {
		if (current < STEPS.size() - 1) select(current + 1);
		else playing = false;
	}

	public static void previous() {
		if (current > 0) select(current - 1);
	}

	public static void select(int index) {
		if (index < 0 || index >= STEPS.size()) return;
		int from = current;
		current = index;
		held = 0;
		Step step = STEPS.get(index);
		Minecraft mc = Minecraft.getInstance();
		moving = List.of();
		if (mc.level == null) return;
		if (from >= 0 && from == index - 1 && STEPS.get(from).flight() == step.flight()) {
			int a = STEPS.get(from).event().segment(), b = step.event().segment();
			List<PacketTrace.Segment> segs = step.packet().segments();
			if (b > a && b <= segs.size()) {
				List<Vec3> points = new ArrayList<>();
				for (PacketTrace.Segment s : segs.subList(a, b)) {
					Vec3 p = PacketAnimator.anchor(mc.level, s.from(), s.fromPort());
					Vec3 q = PacketAnimator.anchor(mc.level, s.to(), s.toPort());
					if (points.isEmpty() || points.getLast().distanceToSqr(p) > 1e-4) points.add(p);
					points.add(q);
				}
				double length = 0;
				for (int i = 1; i < points.size(); i++) length += points.get(i - 1).distanceTo(points.get(i));
				if (points.size() >= 2) {
					moving = points;
					movingLength = length;
					moveTicks = 0;
					double speed = ClientConfig.animationSpeedFactor();
					moveDuration = Math.max(6, (int) Math.ceil(length * MOVE_TICKS_PER_BLOCK / speed));
				}
			}
		}
	}

	public static Vec3 positionOf(ClientLevel level, PacketTrace.Event e) {
		return PacketAnimator.anchor(level, e.at(), e.port());
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			clear();
			return;
		}
		if (!enabled() || mc.isPaused()) return;
		tick++;
		Step step = currentStep();
		if (step == null) return;
		int color = step.packet().color();
		if (!moving.isEmpty() && moveTicks <= moveDuration) {
			Vec3 p = along(moving, movingLength, moveTicks / (double) moveDuration);
			level.addParticle(new DustParticleOptions(color, 1.2F), p.x, p.y, p.z, 0, 0, 0);
			moveTicks++;
			return;
		}
		moving = List.of();
		Vec3 at = positionOf(level, step.event());
		if (tick % 2 == 0) {
			level.addParticle(new DustParticleOptions(step.event().drop() ? DROP_COLOR : color, 1.4F), at.x, at.y + 0.12, at.z, 0, 0, 0);
		}
		if (step.event().drop() && tick % 8 == 0) {
			for (int i = 0; i < 4; i++) {
				double dx = (level.getRandom().nextDouble() - 0.5) * 0.3, dy = (level.getRandom().nextDouble() - 0.5) * 0.3;
				double dz = (level.getRandom().nextDouble() - 0.5) * 0.3;
				level.addParticle(new DustParticleOptions(DROP_COLOR, 0.9F), at.x + dx, at.y + dy, at.z + dz, 0, 0, 0);
			}
		}
		if (playing && ++held >= PLAY_HOLD_TICKS / ClientConfig.animationSpeedFactor()) {
			if (current < STEPS.size() - 1) next();
			else playing = false;
		}
	}

	private static Vec3 along(List<Vec3> pts, double length, double progress) {
		double target = Math.min(1, progress) * length;
		for (int i = 1; i < pts.size(); i++) {
			Vec3 a = pts.get(i - 1), b = pts.get(i);
			double d = a.distanceTo(b);
			if (target <= d || i == pts.size() - 1) return a.lerp(b, d < 1e-6 ? 1 : Math.min(1, target / d));
			target -= d;
		}
		return pts.getLast();
	}
}
