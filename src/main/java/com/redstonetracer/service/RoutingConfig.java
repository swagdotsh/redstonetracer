package com.redstonetracer.service;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.redstonetracer.net.Ipv4;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public final class RoutingConfig {
	public enum Protocol { RIP, OSPF }

	public record OspfNetwork(String address, String wildcard, int area) {
		static final Codec<OspfNetwork> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("Address").forGetter(OspfNetwork::address),
			Codec.STRING.fieldOf("Wildcard").forGetter(OspfNetwork::wildcard),
			Codec.INT.fieldOf("Area").forGetter(OspfNetwork::area)
		).apply(i, OspfNetwork::new));

		public boolean matches(String ip) {
			Integer a = Ipv4.parse(ip), net = Ipv4.parse(address), wc = Ipv4.parse(wildcard);
			if (a == null || net == null || wc == null) return false;
			return (a & ~wc) == (net & ~wc);
		}
	}

	public boolean rip;
	public int ripVersion;
	public boolean ripAutoSummary = true;
	public boolean ripDefault;
	public final List<String> ripNetworks = new ArrayList<>();
	public final Set<String> ripPassive = new LinkedHashSet<>();

	public int ospfProcess = -1;
	public String ospfRouterId = "";
	public boolean ospfDefault;
	public final List<OspfNetwork> ospfNetworks = new ArrayList<>();
	public final Set<String> ospfPassive = new LinkedHashSet<>();

	public transient Protocol editing = Protocol.RIP;

	public boolean ospf() { return ospfProcess >= 0; }

	public static int classfulPrefix(String ip) {
		Integer a = Ipv4.parse(ip);
		if (a == null) return -1;
		int first = (a >>> 24) & 0xFF;
		return first < 128 ? 8 : first < 192 ? 16 : 24;
	}

	public static @Nullable String classfulNetwork(String ip) {
		Integer a = Ipv4.parse(ip);
		int prefix = classfulPrefix(ip);
		return a == null || prefix < 0 ? null : Ipv4.format(Ipv4.network(a, prefix));
	}

	public boolean ripCovers(String ip) {
		if (!rip) return false;
		for (String n : ripNetworks) {
			if (Ipv4.inSubnet(ip, n, classfulPrefix(n))) return true;
		}
		return false;
	}

	public int ospfArea(String ip) {
		if (!ospf()) return -1;
		for (OspfNetwork n : ospfNetworks) if (n.matches(ip)) return n.area();
		return -1;
	}

	public Set<String> passive(Protocol p) { return p == Protocol.RIP ? ripPassive : ospfPassive; }

	public boolean originatesDefault(Protocol p) { return p == Protocol.RIP ? ripDefault : ospfDefault; }

	public boolean ripAccepts(int otherVersion) {
		if (ripVersion == 0 || otherVersion == 0) return true;
		return ripVersion == otherVersion;
	}

	public void resetRip() {
		rip = false;
		ripVersion = 0;
		ripAutoSummary = true;
		ripDefault = false;
		ripNetworks.clear();
		ripPassive.clear();
	}

	public void resetOspf() {
		ospfProcess = -1;
		ospfRouterId = "";
		ospfDefault = false;
		ospfNetworks.clear();
		ospfPassive.clear();
	}

	public List<String> runningConfig() {
		List<String> out = new ArrayList<>();
		if (rip) {
			out.add("router rip");
			if (ripVersion != 0) out.add(" version " + ripVersion);
			ripPassive.forEach(p -> out.add(" passive-interface " + p));
			ripNetworks.forEach(n -> out.add(" network " + n));
			if (ripDefault) out.add(" default-information originate");
			if (!ripAutoSummary) out.add(" no auto-summary");
			out.add("!");
		}
		if (ospf()) {
			out.add("router ospf " + ospfProcess);
			if (!ospfRouterId.isEmpty()) out.add(" router-id " + ospfRouterId);
			ospfPassive.forEach(p -> out.add(" passive-interface " + p));
			ospfNetworks.forEach(n -> out.add(" network " + n.address() + " " + n.wildcard() + " area " + n.area()));
			if (ospfDefault) out.add(" default-information originate");
			out.add("!");
		}
		return out;
	}

	public record Saved(boolean rip, int ripVersion, boolean ripAutoSummary, boolean ripDefault, List<String> ripNetworks, List<String> ripPassive,
						int ospfProcess, String ospfRouterId, boolean ospfDefault, List<OspfNetwork> ospfNetworks, List<String> ospfPassive) {
		public static final Codec<Saved> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.optionalFieldOf("Rip", false).forGetter(Saved::rip),
			Codec.INT.optionalFieldOf("RipVersion", 0).forGetter(Saved::ripVersion),
			Codec.BOOL.optionalFieldOf("RipAutoSummary", true).forGetter(Saved::ripAutoSummary),
			Codec.BOOL.optionalFieldOf("RipDefault", false).forGetter(Saved::ripDefault),
			Codec.STRING.listOf().optionalFieldOf("RipNetworks", List.of()).forGetter(Saved::ripNetworks),
			Codec.STRING.listOf().optionalFieldOf("RipPassive", List.of()).forGetter(Saved::ripPassive),
			Codec.INT.optionalFieldOf("OspfProcess", -1).forGetter(Saved::ospfProcess),
			Codec.STRING.optionalFieldOf("OspfRouterId", "").forGetter(Saved::ospfRouterId),
			Codec.BOOL.optionalFieldOf("OspfDefault", false).forGetter(Saved::ospfDefault),
			OspfNetwork.CODEC.listOf().optionalFieldOf("OspfNetworks", List.of()).forGetter(Saved::ospfNetworks),
			Codec.STRING.listOf().optionalFieldOf("OspfPassive", List.of()).forGetter(Saved::ospfPassive)
		).apply(i, Saved::new));
	}

	public Saved save() {
		return new Saved(rip, ripVersion, ripAutoSummary, ripDefault, List.copyOf(ripNetworks), List.copyOf(ripPassive),
			ospfProcess, ospfRouterId, ospfDefault, List.copyOf(ospfNetworks), List.copyOf(ospfPassive));
	}

	public void load(Saved s) {
		resetRip();
		resetOspf();
		rip = s.rip();
		ripVersion = s.ripVersion();
		ripAutoSummary = s.ripAutoSummary();
		ripDefault = s.ripDefault();
		ripNetworks.addAll(s.ripNetworks());
		ripPassive.addAll(s.ripPassive());
		ospfProcess = s.ospfProcess();
		ospfRouterId = s.ospfRouterId();
		ospfDefault = s.ospfDefault();
		ospfNetworks.addAll(s.ospfNetworks());
		ospfPassive.addAll(s.ospfPassive());
	}
}
