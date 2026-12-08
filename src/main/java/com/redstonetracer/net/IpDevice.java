package com.redstonetracer.net;

import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import org.jspecify.annotations.Nullable;

public interface IpDevice {
	record Route(int port, String nextHop) {}

	NetworkDeviceBlockEntity asBlockEntity();

	@Nullable String ipOn(int port);

	int prefixOn(int port);

	String macOn(int port);

	default boolean interfaceUp(int port) {
		return ipOn(port) != null && asBlockEntity().isLinkUp(physicalPort(port));
	}

	default int physicalPort(int iface) { return iface; }

	default String ifaceLabel(int iface) {
		return iface < 0 ? "?" : asBlockEntity().portName(physicalPort(iface));
	}

	default int vlanTag(int iface) { return 0; }

	default int ifaceFor(int port, int tag) { return tag == 0 ? port : -1; }

	default boolean answersArp(int iface, String ip) { return ip.equals(ipOn(iface)); }

	boolean ownsIp(String ip);

	@Nullable Route route(String destination);

	boolean forwards();

	int initialTtl();

	void learnArp(int port, String ip, String mac);

	@Nullable String arpLookup(String ip);

	default boolean dropsPrivateSources() { return false; }
}
