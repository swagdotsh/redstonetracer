package com.redstonetracer.network.app;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.redstonetracer.block.entity.AccessPointBlockEntity;
import com.redstonetracer.block.entity.LaptopBlockEntity;
import static com.redstonetracer.network.app.Args.*;

final class AccessPointApp {
	private AccessPointApp() {}

	static boolean handle(AccessPointBlockEntity ap, String action, JsonObject a, Reply r) {
		if (!action.equals("ap.wifi")) return false;
		String ssid = str(a, "ssid"), password = text(a, "password");
		if (ssid.isEmpty() || ssid.length() > 32) {
			r.fail("The SSID (network name) must be 1 to 32 characters.");
			return true;
		}
		if (!password.isEmpty() && (password.length() < 8 || password.length() > 63)) {
			r.fail("WPA2 passphrases are 8 to 63 characters (or leave it empty for an open network).");
			return true;
		}
		ap.setWireless(ssid, password);
		ap.setRadioEnabled(!a.has("radio") || bool(a, "radio"));
		r.done("Wireless settings saved. Laptops on the old settings have to join again.");
		return true;
	}

	static void state(AccessPointBlockEntity ap, JsonObject s) {
		JsonObject o = new JsonObject();
		o.addProperty("ssid", ap.getSsid());
		o.addProperty("password", ap.getPassword());
		o.addProperty("radio", ap.isRadioEnabled());
		o.addProperty("ethernetUp", ap.isPortEnabled(AccessPointBlockEntity.ETHERNET));
		o.addProperty("cable", ap.link(AccessPointBlockEntity.ETHERNET) != null);
		o.addProperty("link", ap.isLinkUp(AccessPointBlockEntity.ETHERNET));
		o.addProperty("range", AccessPointBlockEntity.RANGE);
		JsonArray clients = new JsonArray();
		for (LaptopBlockEntity laptop : ap.connectedClients()) {
			clients.add(laptop.getHostname() + (laptop.hasAddress() ? "  " + laptop.getIpAddress() : "  (no IP address)")
				+ "  signal " + laptop.signalTo(ap) + "%");
		}
		o.add("clients", clients);
		s.add("ap", o);
	}
}
