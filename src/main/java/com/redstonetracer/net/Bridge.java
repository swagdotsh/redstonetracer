package com.redstonetracer.net;

public interface Bridge {
	int ingressVlan(int port, int tag);

	int egressTag(int port, int vlan);

	void learn(String mac, int vlan, int port);

	default boolean admit(int port, String mac) { return true; }
}
