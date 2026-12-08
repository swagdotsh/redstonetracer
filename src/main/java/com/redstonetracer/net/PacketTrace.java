package com.redstonetracer.net;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

public final class PacketTrace {
	public enum Protocol {
		ICMP(0xFFE14D), DHCP(0x55E07A), DNS(0xC07CFF), HTTP(0x4DA6FF), MAIL(0xFF9A3D), FTP(0x3DE0D8), PRINT(0xB8C4D6), VOIP(0xFF6FB5), TELNET(0x9CE65C), SSH(0x2FBF71), TCP(0xFFFFFF);

		public final int color;

		Protocol(int color) { this.color = color; }
	}

	public record Segment(BlockPos from, int fromPort, BlockPos to, int toPort) {}

	public record Flight(int color, List<Segment> segments, boolean failed, String label, List<Event> events) {
		public Flight(int color, List<Segment> segments, boolean failed) {
			this(color, segments, failed, "", List.of());
		}
	}

	public record Event(BlockPos at, int port, int segment, String device, String title, List<String> details, boolean drop) {}

	private static final int MAX_FLIGHTS = 24;
	private static final int MAX_EVENTS = 48;
	private static final int MAX_DETAILS = 12;

	private static @Nullable List<Flight> flights;
	private static @Nullable Protocol protocol;

	private PacketTrace() {}

	public static void start() {
		flights = new ArrayList<>();
		protocol = null;
	}

	public static List<Flight> finish() {
		List<Flight> result = flights == null ? List.of() : flights;
		flights = null;
		protocol = null;
		return result;
	}

	public static @Nullable Protocol current() {
		return protocol;
	}

	public static <T> T as(Protocol p, Supplier<T> body) {
		Protocol previous = protocol;
		if (previous == null) protocol = p;
		try {
			return body.get();
		} finally {
			protocol = previous;
		}
	}

	public static <T> T force(Protocol p, Supplier<T> body) {
		Protocol previous = protocol;
		protocol = p;
		try {
			return body.get();
		} finally {
			protocol = previous;
		}
	}

	public static boolean active() {
		return flights != null && flights.size() < MAX_FLIGHTS;
	}

	public static String label() {
		Protocol p = protocol == null ? Protocol.ICMP : protocol;
		boolean reply = NetworkSimulator.isReply();
		return switch (p) {
			case ICMP -> reply ? "ICMP Echo Reply" : "ICMP Echo Request";
			case DHCP -> reply ? "DHCP Offer" : "DHCP Discover";
			case DNS -> reply ? "DNS Response" : "DNS Query";
			case TCP -> reply ? "TCP Reply" : "TCP Connect";
			default -> p.name() + (reply ? " Reply" : " Request");
		};
	}

	static void record(List<Segment> segments, boolean failed) {
		record(segments, failed, List.of());
	}

	static void record(List<Segment> segments, boolean failed, List<Event> events) {
		if (flights == null || flights.size() >= MAX_FLIGHTS) return;
		if (segments.isEmpty() && !failed) return;
		Protocol p = protocol == null ? Protocol.ICMP : protocol;
		List<Event> kept = new ArrayList<>();
		for (Event e : events) {
			if (kept.size() >= MAX_EVENTS) break;
			List<String> details = new ArrayList<>();
			for (String d : e.details()) if (details.size() < MAX_DETAILS) details.add(clip(d, 250));
			kept.add(new Event(e.at(), e.port(), e.segment(), clip(e.device(), 60), clip(e.title(), 250), details, e.drop()));
		}
		flights.add(new Flight(p.color, List.copyOf(segments), failed, label(), List.copyOf(kept)));
	}

	private static String clip(String s, int max) {
		return s.length() <= max ? s : s.substring(0, max - 3) + "...";
	}
}
