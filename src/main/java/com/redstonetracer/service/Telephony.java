package com.redstonetracer.service;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

public final class Telephony {
	public record Ephone(int id, String mac, int dn, BlockPos pos) {
		static final Codec<Ephone> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("Id").forGetter(Ephone::id),
			Codec.STRING.fieldOf("Mac").forGetter(Ephone::mac),
			Codec.INT.fieldOf("Dn").forGetter(Ephone::dn),
			BlockPos.CODEC.fieldOf("Pos").forGetter(Ephone::pos)
		).apply(i, Ephone::new));
	}

	private record Dn(int tag, String number) {
		static final Codec<Dn> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("Tag").forGetter(Dn::tag),
			Codec.STRING.fieldOf("Number").forGetter(Dn::number)
		).apply(i, Dn::new));
	}

	public record Saved(boolean enabled, String source, int port, int maxEphones, int maxDn, int autoFrom, int autoTo,
						List<Dn> dns, List<Ephone> ephones) {
		public static final Codec<Saved> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.fieldOf("Enabled").forGetter(Saved::enabled),
			Codec.STRING.fieldOf("Source").forGetter(Saved::source),
			Codec.INT.fieldOf("Port").forGetter(Saved::port),
			Codec.INT.fieldOf("MaxEphones").forGetter(Saved::maxEphones),
			Codec.INT.fieldOf("MaxDn").forGetter(Saved::maxDn),
			Codec.INT.fieldOf("AutoFrom").forGetter(Saved::autoFrom),
			Codec.INT.fieldOf("AutoTo").forGetter(Saved::autoTo),
			Dn.CODEC.listOf().fieldOf("Dns").forGetter(Saved::dns),
			Ephone.CODEC.listOf().fieldOf("Ephones").forGetter(Saved::ephones)
		).apply(i, Saved::new));
	}

	public static final int MAX_EPHONES = 42;
	public static final int MAX_DNS = 144;

	public boolean enabled = false;
	public String sourceAddress = "";
	public int sourcePort = 2000;
	public int maxEphones = 0;
	public int maxDn = 0;
	public int autoFrom = 0;
	public int autoTo = 0;
	public final TreeMap<Integer, String> dns = new TreeMap<>();
	public final List<Ephone> ephones = new ArrayList<>();
	public int editingDn = 1;

	public boolean listensOn(String ip) {
		return enabled && !sourceAddress.isEmpty() && sourceAddress.equals(ip);
	}

	public record Registration(@Nullable String number, @Nullable String error) {}

	public Registration register(String mac, BlockPos pos) {
		if (!enabled) return new Registration(null, "telephony-service isn't configured on the call server");
		for (int i = 0; i < ephones.size(); i++) {
			Ephone e = ephones.get(i);
			if (!e.mac().equalsIgnoreCase(mac)) continue;
			String number = dns.get(e.dn());
			if (number == null || number.isEmpty()) {
				ephones.remove(i);
				break;
			}
			if (!e.pos().equals(pos)) ephones.set(i, new Ephone(e.id(), e.mac(), e.dn(), pos));
			return new Registration(number, null);
		}
		if (ephones.size() >= maxEphones) {
			return new Registration(null, maxEphones == 0
				? "the call server allows no phones yet (set max-ephones)"
				: "the call server already has max-ephones (" + maxEphones + ") phones");
		}
		if (autoFrom <= 0) return new Registration(null, "the call server has no 'auto assign' range");
		for (Map.Entry<Integer, String> dn : dns.entrySet()) {
			int tag = dn.getKey();
			if (tag < autoFrom || tag > autoTo || dn.getValue().isEmpty()) continue;
			if (ephones.stream().anyMatch(e -> e.dn() == tag)) continue;
			int id = 1;
			while (true) {
				int candidate = id;
				if (ephones.stream().noneMatch(e -> e.id() == candidate)) break;
				id++;
			}
			ephones.add(new Ephone(id, mac, tag, pos));
			return new Registration(dn.getValue(), null);
		}
		return new Registration(null, "no free ephone-dn with a number in the auto assign range " + autoFrom + " to " + autoTo);
	}

	public @Nullable Ephone byNumber(String number) {
		for (Ephone e : ephones) if (number.equals(dns.get(e.dn()))) return e;
		return null;
	}

	public @Nullable Ephone byMac(String mac) {
		for (Ephone e : ephones) if (e.mac().equalsIgnoreCase(mac)) return e;
		return null;
	}

	public @Nullable String numberOf(Ephone e) {
		return dns.get(e.dn());
	}

	public void removeDn(int tag) {
		dns.remove(tag);
		ephones.removeIf(e -> e.dn() == tag);
	}

	public void reset() {
		enabled = false;
		sourceAddress = "";
		sourcePort = 2000;
		maxEphones = 0;
		maxDn = 0;
		autoFrom = 0;
		autoTo = 0;
		ephones.clear();
	}

	public Saved save() {
		List<Dn> list = new ArrayList<>();
		dns.forEach((t, n) -> list.add(new Dn(t, n)));
		return new Saved(enabled, sourceAddress, sourcePort, maxEphones, maxDn, autoFrom, autoTo, list, List.copyOf(ephones));
	}

	public void load(Saved s) {
		enabled = s.enabled();
		sourceAddress = s.source();
		sourcePort = s.port();
		maxEphones = s.maxEphones();
		maxDn = s.maxDn();
		autoFrom = s.autoFrom();
		autoTo = s.autoTo();
		dns.clear();
		s.dns().forEach(d -> dns.put(d.tag(), d.number()));
		ephones.clear();
		ephones.addAll(s.ephones());
	}

	public List<String> runningConfig() {
		List<String> out = new ArrayList<>();
		if (enabled) {
			out.add("telephony-service");
			if (maxEphones > 0) out.add(" max-ephones " + maxEphones);
			if (maxDn > 0) out.add(" max-dn " + maxDn);
			if (!sourceAddress.isEmpty()) out.add(" ip source-address " + sourceAddress + " port " + sourcePort);
			if (autoFrom > 0) out.add(" auto assign " + autoFrom + " to " + autoTo);
			out.add("!");
		}
		dns.forEach((tag, number) -> {
			out.add("ephone-dn " + tag);
			if (!number.isEmpty()) out.add(" number " + number);
			out.add("!");
		});
		for (Ephone e : ephones) {
			out.add("ephone " + e.id());
			out.add(" device-security-mode none");
			out.add(" mac-address " + com.redstonetracer.net.Mac.dotted(e.mac()));
			out.add(" type 7960");
			out.add(" button 1:" + e.dn());
			out.add("!");
		}
		return out;
	}
}
