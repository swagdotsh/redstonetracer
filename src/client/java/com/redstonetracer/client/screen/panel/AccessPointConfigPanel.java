package com.redstonetracer.client.screen.panel;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.redstonetracer.net.Mac;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public class AccessPointConfigPanel extends SidebarPanel {
	private static final String SETTINGS = "Settings";
	private static final String PORT0 = "Port 0";
	private static final String WIRELESS = "Wireless";

	private final ListView clients = new ListView();
	private boolean loaded = false;

	public AccessPointConfigPanel() {
		clients.setEmptyText("No laptops connected");
	}

	@Override
	protected List<Entry> entries() {
		return List.of(Entry.header("GLOBAL"), Entry.page(SETTINGS), Entry.header("INTERFACE"), Entry.page(PORT0), Entry.page(WIRELESS));
	}

	@Override
	protected String pageTitle(String page) {
		return switch (page) {
			case PORT0 -> "Port 0 (Ethernet)";
			case WIRELESS -> "Port 1 (Wireless)";
			default -> "Global Settings";
		};
	}

	private JsonObject ap() {
		return obj(state(), "ap");
	}

	@Override
	public void reloadFromState() {
		loadFromState();
	}

	private void loadFromState() {
		if (state().size() == 0) return;
		loaded = true;
		set("hostname", str(state(), "hostname"));
		set("ssid", str(ap(), "ssid"));
		set("password", str(ap(), "password"));
	}

	@Override
	public void onResponse(String action, JsonObject reply) {
		if (!loaded || action.equals("hostname.set") || (action.equals("ap.wifi") && bool(reply, "ok"))) loadFromState();
		if (screen != null) relayout();
	}

	@Override
	protected void initPage(String page, int px, int py, int pw, int ph) {
		int fx = px + 100;
		int fw = Math.min(170, pw - 100 - 50);
		switch (page) {
			case SETTINGS -> {
				field("hostname", fx, py, fw, "AccessPoint");
				button("Set", fx + fw + 4, py, 40, b -> request("hostname.set", args("name", value("hostname"))));
			}
			case PORT0 -> {
				boolean on = bool(ap(), "ethernetUp");
				portToggle(px + pw - 44, py, on, () -> {
					JsonObject a = new JsonObject();
					a.addProperty("port", 0);
					a.addProperty("up", !on);
					request("port.set", a);
				});
			}
			case WIRELESS -> {
				boolean radio = bool(ap(), "radio");
				portToggle(px + pw - 44, py, radio, () -> save(!radio));
				field("ssid", fx, py + ROW * 2, fw, "OfficeWiFi");
				passwordField("password", fx, py + ROW * 3, fw, "empty = open network");
				button("Save", fx, py + ROW * 4 + 4, 60, b -> save(radio));
			}
			default -> {}
		}
	}

	private void save(boolean radio) {
		JsonObject a = args("ssid", value("ssid"), "password", value("password"));
		a.addProperty("radio", radio);
		request("ap.wifi", a);
	}

	@Override
	protected void renderPage(GuiGraphicsExtractor g, String page, int px, int py, int pw, int ph, int mouseX, int mouseY) {
		JsonObject ap = ap();
		switch (page) {
			case SETTINGS -> {
				rowLabel(g, "Display Name", px, py);
				int ly = py + ROW + 10;
				label(g, "An access point bridges its Ethernet port and the laptops that join its network.", px, ly, MUTED);
				label(g, "Plug Port 0 into a switch, then join from a laptop's Desktop -> Wireless.", px, ly + 12, MUTED);
				label(g, "Signal range: " + (ap.has("range") ? ap.get("range").getAsInt() : 20) + " blocks.", px, ly + 24, MUTED);
				label(g, "MAC " + Mac.dotted(str(state(), "mac")).toUpperCase(), px, ly + 42, MUTED);
			}
			case PORT0 -> {
				rowLabel(g, "Port Status", px, py);
				String text = !bool(ap, "cable") ? "no cable" : !bool(ap, "ethernetUp") ? "port off"
					: bool(ap, "link") ? "link up" : "no link at the other end";
				label(g, text, px + pw - 50 - font.width(text), py + 4, bool(ap, "link") ? GOOD : MUTED);
				label(g, "Connect this port to a switch (an access port in the VLAN the laptops should be in).", px, py + ROW * 2, MUTED);
			}
			case WIRELESS -> {
				rowLabel(g, "Port Status", px, py);
				String radio = bool(ap, "radio") ? "radio on" : "radio off";
				label(g, radio, px + pw - 50 - font.width(radio), py + 4, bool(ap, "radio") ? GOOD : MUTED);
				rowLabel(g, "SSID", px, py + ROW * 2);
				rowLabel(g, "WPA2 Password", px, py + ROW * 3);
				int listTop = py + ROW * 5 + 10;
				label(g, "Connected laptops:", px, listTop - 11, 0xFFFFFFFF);
				List<String> rows = new ArrayList<>();
				for (JsonElement e : arr(ap, "clients")) rows.add(e.getAsString());
				clients.setItems(rows);
				clients.render(g, font, px, listTop, pw, py + ph - listTop, mouseX, mouseY);
			}
			default -> {}
		}
	}

	@Override
	protected boolean pageScrolled(double mx, double my, double amount) {
		return page.equals(WIRELESS) && clients.scroll(mx, my, amount);
	}
}
