package com.redstonetracer.client.screen.panel;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public class WirelessApp extends Panel {
	private final ListView networks = new ListView();
	private final List<JsonObject> found = new ArrayList<>();

	public WirelessApp() {
		networks.setEmptyText("Press Scan to look for networks in range");
	}

	@Override
	public void onShown() {
		request("wifi.scan");
	}

	@Override
	public void onResponse(String action, JsonObject reply) {
		if (action.equals("wifi.scan")) {
			found.clear();
			List<String> rows = new ArrayList<>();
			for (JsonElement e : arr(reply, "networks")) {
				JsonObject n = e.getAsJsonObject();
				found.add(n);
				rows.add(String.format("%-24s  %3d%%   %s", str(n, "ssid"), n.get("signal").getAsInt(), bool(n, "secured") ? "WPA2" : "open"));
			}
			networks.setItems(rows);
			if (found.isEmpty()) networks.setEmptyText("No wireless networks in range");
			if (!found.isEmpty() && !networks.hasSelection()) {
				networks.select(0);
				set("ssid", str(found.getFirst(), "ssid"));
			}
			if (screen != null) relayout();
		}
		if (action.equals("wifi.join") || action.equals("wifi.leave")) {
			if (screen != null) relayout();
		}
	}

	@Override
	protected void init() {
		int listBottom = y + h - ROW * 3 - 8;
		button("Scan", x + w - 60, y, 60, b -> request("wifi.scan"));
		int fy = listBottom + 6;
		field("ssid", x + 70, fy, 150, "network name");
		passwordField("password", x + 70, fy + ROW, 150, "empty if open");
		button("Connect", x + 230, fy + ROW, 70, b -> request("wifi.join", args("ssid", value("ssid"), "password", value("password"))));
		button("Disconnect", x + 304, fy + ROW, 80, b -> request("wifi.leave")).active = bool(obj(state(), "wifi"), "joined");
		button("Get IP (DHCP)", x + 70, fy + ROW * 2 + 2, 110, b -> request("ipconfig.dhcp"));
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		JsonObject wifi = obj(state(), "wifi");
		String current;
		int color;
		if (bool(wifi, "connected")) {
			current = "Connected to " + str(wifi, "ssid") + "  -  signal " + wifi.get("signal").getAsInt() + "%"
				+ (str(state(), "ip").isEmpty() ? "  -  no IP address yet" : "  -  " + str(state(), "ip"));
			color = GOOD;
		} else if (bool(wifi, "joined")) {
			current = str(wifi, "ssid") + " is out of range or changed its settings";
			color = 0xFFE0A040;
		} else {
			current = "Not connected";
			color = MUTED;
		}
		label(g, current, x, y + 4, color);
		int listTop = y + ROW + 2;
		int listBottom = y + h - ROW * 3 - 8;
		networks.render(g, font, x, listTop, w, listBottom - listTop, mouseX, mouseY);
		int fy = listBottom + 6;
		rowLabel(g, "Network", x, fy);
		rowLabel(g, "Password", x, fy + ROW);
	}

	@Override
	public boolean mouseClicked(double mx, double my, boolean doubleClick) {
		int i = networks.click(mx, my);
		if (i < 0 || i >= found.size()) return false;
		set("ssid", str(found.get(i), "ssid"));
		if (!bool(found.get(i), "secured")) set("password", "");
		if (doubleClick && !bool(found.get(i), "secured")) request("wifi.join", args("ssid", value("ssid"), "password", ""));
		relayout();
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double amount) {
		return networks.scroll(mx, my, amount);
	}
}
