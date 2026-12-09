package com.redstonetracer.network.app;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.redstonetracer.block.entity.SwitchBlockEntity;
import static com.redstonetracer.network.app.Args.*;

final class SwitchApp {
	private SwitchApp() {}

	static boolean handle(SwitchBlockEntity sw, String action, JsonObject a, Reply r) {
		switch (action) {
			case "switch.port" -> {
				int port = intArg(a, "port", -1);
				if (port < 0 || port >= SwitchBlockEntity.PORTS) return true;
				boolean trunk = bool(a, "trunk");
				int access = intArg(a, "access", sw.getAccessVlan(port));
				int nativeVlan = intArg(a, "native", sw.getNativeVlan(port));
				int voice = intArg(a, "voice", sw.getVoiceVlan(port));
				if (voice < 0 || voice > SwitchBlockEntity.MAX_VLAN) {
					r.fail("Voice VLAN ids go from 1 to " + SwitchBlockEntity.MAX_VLAN + " (0 = none).");
					return true;
				}
				if (voice != sw.getVoiceVlan(port)) sw.setVoiceVlan(port, voice);
				if (access < 1 || access > SwitchBlockEntity.MAX_VLAN || nativeVlan < 1 || nativeVlan > SwitchBlockEntity.MAX_VLAN) {
					r.fail("VLAN ids go from 1 to " + SwitchBlockEntity.MAX_VLAN + ".");
					return true;
				}
				java.util.BitSet allowed = null;
				if (trunk && a.has("allowed")) {
					String text = str(a, "allowed");
					allowed = com.redstonetracer.net.VlanList.parse(text.isEmpty() ? "all" : text);
					if (allowed == null) {
						r.fail("Allowed VLANs look like 1,10,20-30, or all, or none.");
						return true;
					}
				}
				sw.setTrunk(port, trunk);
				if (trunk && a.has("allowed")) sw.setAllowedVlans(port, allowed);
				if (access != sw.getAccessVlan(port)) sw.setAccessVlan(port, access);
				if (nativeVlan != sw.getNativeVlan(port)) sw.setNativeVlan(port, nativeVlan);
				r.done(sw.fullPortName(port) + (trunk ? ": trunk (native VLAN " + nativeVlan + ")" : ": access, VLAN " + access) + ".");
			}
			case "switch.vlan.add" -> {
				int id = intArg(a, "id", -1);
				String name = str(a, "name");
				if (id < 1 || id > SwitchBlockEntity.MAX_VLAN) {
					r.fail("VLAN ids go from 1 to " + SwitchBlockEntity.MAX_VLAN + ".");
					return true;
				}
				if (name.length() > 32 || (!name.isEmpty() && !name.matches("[A-Za-z0-9_.-]+"))) {
					r.fail("VLAN names use letters, digits, '-', '_' and '.', up to 32 characters.");
					return true;
				}
				sw.createVlan(id);
				if (!name.isEmpty()) sw.nameVlan(id, name);
				r.done("VLAN " + id + " (" + sw.getVlans().get(id) + ") saved.");
			}
			case "switch.vlan.del" -> {
				int id = intArg(a, "id", -1);
				if (id == 1) r.fail("VLAN 1 is the default VLAN and can't be deleted.");
				else if (sw.deleteVlan(id)) r.done("VLAN " + id + " deleted. Ports still assigned to it are inactive.");
			}
			default -> { return false; }
		}
		return true;
	}

	static void state(SwitchBlockEntity sw, JsonObject s) {
		JsonArray ports = new JsonArray();
		for (int port = 0; port < SwitchBlockEntity.PORTS; port++) {
			JsonObject o = new JsonObject();
			o.addProperty("port", port);
			o.addProperty("name", sw.fullPortName(port));
			o.addProperty("up", sw.isPortEnabled(port));
			o.addProperty("link", sw.isLinkUp(port));
			o.addProperty("cable", sw.link(port) != null);
			int finalPort = port;
			o.addProperty("macs", sw.getMacTable().values().stream().filter(e -> e.port() == finalPort).count());
			o.addProperty("trunk", sw.isTrunk(port));
			o.addProperty("access", sw.getAccessVlan(port));
			o.addProperty("native", sw.getNativeVlan(port));
			o.addProperty("allowed", sw.allowsAll(port) ? "all" : sw.allowedText(port));
			o.addProperty("nativeMismatch", sw.nativeMismatchWith(port));
			o.addProperty("inactive", sw.isInactive(port));
			o.addProperty("voice", sw.getVoiceVlan(port));
			o.addProperty("speed", sw.linkSpeed(port));
			String cableProblem = sw.cableProblem(port);
			o.addProperty("cableProblem", cableProblem == null ? "" : cableProblem);
			o.addProperty("gig", SwitchBlockEntity.isGigabit(port));
			o.addProperty("short", sw.portName(port));
			ports.add(o);
		}
		s.add("ports", ports);
		JsonArray vlans = new JsonArray();
		sw.getVlans().forEach((id, name) -> {
			JsonObject o = new JsonObject();
			o.addProperty("id", id);
			o.addProperty("name", name);
			int members = 0;
			for (int p = 0; p < SwitchBlockEntity.PORTS; p++) if (!sw.isTrunk(p) && sw.getAccessVlan(p) == id) members++;
			o.addProperty("ports", members);
			vlans.add(o);
		});
		s.add("vlans", vlans);
	}
}
