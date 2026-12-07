package com.redstonetracer.net;

import org.jspecify.annotations.Nullable;

public record Flow(String src, String dst, String proto, int port, boolean reply) {
	public static Flow of(@Nullable String src, String dst) {
		PacketTrace.Protocol p = PacketTrace.current();
		String proto = "tcp";
		int port = -1;
		if (p != null) {
			switch (p) {
				case ICMP -> proto = "icmp";
				case DHCP -> { proto = "udp"; port = 67; }
				case DNS -> { proto = "udp"; port = 53; }
				case HTTP -> port = 80;
				case MAIL -> port = 25;
				case FTP -> port = 21;
				case PRINT -> port = 9100;
				case VOIP -> port = 2000;
				case TELNET -> port = 23;
				case SSH -> port = 22;
				case TCP -> port = -1;
			}
		}
		return new Flow(src == null ? "0.0.0.0" : src, dst, proto, port, NetworkSimulator.isReply());
	}
}
