package com.redstonetracer.net;

public interface Bridge {
	int ingressVlan(int port, int tag);

	int egressTag(int port, int vlan);

	void learn(String mac, int vlan, int port);

	default boolean admit(int port, String mac) { return true; }

	default @org.jspecify.annotations.Nullable String egressProblem(int port, int vlan) { return null; }

	default String ingressProblem(int port, int tag) {
		return tag == 0 ? "untagged frames aren't accepted here" : "frames tagged VLAN " + tag + " aren't accepted here";
	}
}
