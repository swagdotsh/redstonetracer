package com.redstonetracer.network.app;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.redstonetracer.block.entity.AccessPointBlockEntity;
import com.redstonetracer.block.entity.LaptopBlockEntity;
import com.redstonetracer.shell.LinuxShell;
import java.util.ArrayList;
import static com.redstonetracer.network.app.Args.*;

final class LaptopApp {
	private LaptopApp() {}

	static boolean handle(LaptopBlockEntity laptop, String action, JsonObject a, Reply r) {
		switch (action) {
			case "wifi.scan" -> {
				JsonArray list = new JsonArray();
				for (LaptopBlockEntity.ScanResult n : laptop.scan()) {
					JsonObject o = new JsonObject();
					o.addProperty("ssid", n.ssid());
					o.addProperty("secured", n.secured());
					o.addProperty("signal", n.signal());
					list.add(o);
				}
				r.json.add("networks", list);
				r.done(list.isEmpty() ? "No wireless networks in range (access points reach " + AccessPointBlockEntity.RANGE + " blocks)."
					: list.size() + " network" + (list.size() == 1 ? "" : "s") + " found.");
			}
			case "wifi.join" -> {
				String error = laptop.joinNetwork(str(a, "ssid"), text(a, "password"));
				if (error != null) {
					r.fail(error);
				} else if (laptop.hasAddress() && !laptop.isDynamic()) {
					r.done("Connected to " + str(a, "ssid") + ". Keeping the static address " + laptop.getIpAddress() + ".");
				} else if (LinuxShell.requestLease(laptop, new ArrayList<>())) {
					r.done("Connected to " + str(a, "ssid") + " and got " + laptop.getIpAddress() + " by DHCP.");
				} else {
					r.done("Connected to " + str(a, "ssid") + ", but no DHCP server answered. Set a static address or try Get IP again.");
				}
			}
			case "wifi.leave" -> {
				laptop.leaveNetwork();
				r.done("Disconnected.");
			}
			default -> { return false; }
		}
		return true;
	}

	static void state(LaptopBlockEntity laptop, JsonObject s) {
		JsonObject wifi = new JsonObject();
		AccessPointBlockEntity ap = laptop.associatedAccessPoint();
		wifi.addProperty("ssid", laptop.getSsid());
		wifi.addProperty("joined", laptop.isJoined());
		wifi.addProperty("connected", ap != null);
		wifi.addProperty("signal", ap == null ? 0 : laptop.signalTo(ap));
		s.add("wifi", wifi);
	}
}
