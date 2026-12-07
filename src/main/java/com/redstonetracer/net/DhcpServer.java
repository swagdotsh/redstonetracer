package com.redstonetracer.net;

import org.jspecify.annotations.Nullable;

public interface DhcpServer {
	record Offer(String ip, int prefix, String router, String dns) {}

	@Nullable Offer offer(String mac, String hostname, String subnetKey);

	boolean hasLease(String mac);

	void releaseLease(String mac);
}
