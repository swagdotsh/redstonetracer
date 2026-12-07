package com.redstonetracer.client.render;

import com.redstonetracer.block.DeviceBlock;
import com.redstonetracer.client.config.ClientConfig;
import com.redstonetracer.net.PacketTrace;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class PacketAnimator {
	private static final double SPEED = 0.55;
	private static final int GAP_TICKS = 2;
	private static final int MAX_QUEUE_TICKS = 400;
	private static final int FAIL_COLOR = 0xFF2020;

	private record Flight(List<Vec3> points, double length, int color, boolean failed, long start, int duration) {}

	private static final List<Flight> FLIGHTS = new ArrayList<>();
	private static long tick = 0;
	private static long queueEnd = 0;

	private PacketAnimator() {}

	public static void clear() {
		FLIGHTS.clear();
		queueEnd = 0;
	}

	public static void play(List<PacketTrace.Flight> flights) {
		Minecraft mc = Minecraft.getInstance();
		if (!ClientConfig.packetAnimations() || mc.level == null) return;
		long start = Math.max(tick, queueEnd);
		if (start - tick > MAX_QUEUE_TICKS) return;
		double speed = SPEED * ClientConfig.animationSpeedFactor();
		if (flights.size() > 8) speed *= flights.size() / 8.0;
		for (PacketTrace.Flight f : flights) {
			List<Vec3> points = new ArrayList<>();
			for (PacketTrace.Segment s : f.segments()) {
				Vec3 a = anchor(mc.level, s.from(), s.fromPort());
				Vec3 b = anchor(mc.level, s.to(), s.toPort());
				if (points.isEmpty() || points.getLast().distanceToSqr(a) > 1e-4) points.add(a);
				points.add(b);
			}
			if (points.size() < 2) continue;
			double length = 0;
			for (int i = 1; i < points.size(); i++) length += points.get(i - 1).distanceTo(points.get(i));
			int duration = Math.max(6, (int) Math.ceil(length / speed));
			FLIGHTS.add(new Flight(points, length, f.color(), f.failed(), start, duration));
			start += duration + GAP_TICKS;
		}
		queueEnd = start;
	}

	private static Vec3 anchor(ClientLevel level, BlockPos pos, int port) {
		BlockState state = level.getBlockState(pos);
		Vec3 corner = Vec3.atLowerCornerOf(pos);
		if (state.getBlock() instanceof DeviceBlock block) return corner.add(block.cableAnchor(state, port));
		return corner.add(0.5, 0.5, 0.5);
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			clear();
			return;
		}
		if (mc.isPaused()) return;
		tick++;
		Iterator<Flight> it = FLIGHTS.iterator();
		while (it.hasNext()) {
			Flight f = it.next();
			long t = tick - f.start();
			if (t < 0) continue;
			if (t > f.duration()) {
				if (!f.failed()) burst(level, f.points().getLast(), f.color(), 4);
				else if (ClientConfig.failureBursts()) burst(level, f.points().getLast(), FAIL_COLOR, 10);
				it.remove();
				continue;
			}
			int trail = ClientConfig.particleTrails() ? 3 : 1;
			for (int k = 0; k < trail; k++) {
				double progress = Math.max(0, (t - k * 0.33) / f.duration());
				Vec3 p = along(f, progress);
				level.addParticle(new DustParticleOptions(f.color(), k == 0 ? 1.1F : 0.7F), p.x, p.y, p.z, 0, 0, 0);
			}
		}
	}

	private static Vec3 along(Flight f, double progress) {
		double target = Math.min(1, progress) * f.length();
		List<Vec3> pts = f.points();
		for (int i = 1; i < pts.size(); i++) {
			Vec3 a = pts.get(i - 1), b = pts.get(i);
			double d = a.distanceTo(b);
			if (target <= d || i == pts.size() - 1) {
				double r = d < 1e-6 ? 1 : Math.min(1, target / d);
				return a.lerp(b, r);
			}
			target -= d;
		}
		return pts.getLast();
	}

	private static void burst(ClientLevel level, Vec3 at, int color, int count) {
		for (int i = 0; i < count; i++) {
			double dx = (level.getRandom().nextDouble() - 0.5) * 0.25;
			double dy = (level.getRandom().nextDouble() - 0.5) * 0.25;
			double dz = (level.getRandom().nextDouble() - 0.5) * 0.25;
			level.addParticle(new DustParticleOptions(color, 1.0F), at.x + dx, at.y + dy, at.z + dz, 0, 0, 0);
		}
	}
}
