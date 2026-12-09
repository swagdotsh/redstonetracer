package com.redstonetracer.client.screen.panel;

import com.google.gson.JsonObject;
import com.redstonetracer.net.Mac;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;

public class PcConfigPanel extends SidebarPanel {
	private static final String SETTINGS = "Settings";
	private static final String ETH0 = "eth0";

	private boolean loaded;
	private boolean dhcp;

	private boolean laptop() {
		return screen != null && screen.kind().equals("laptop");
	}

	private String nic() {
		return laptop() ? "wlan0" : ETH0;
	}

	@Override
	protected List<Entry> entries() {
		return List.of(Entry.header("GLOBAL"), Entry.page(SETTINGS), Entry.header("INTERFACE"), Entry.page(nic()));
	}

	@Override
	protected String pageTitle(String page) {
		return page.equals(SETTINGS) ? "Global Settings" : laptop() ? "wlan0 (Wireless)" : "eth0 (" + (state().has("maxSpeed") && state().get("maxSpeed").getAsInt() >= 1000 ? "GigabitEthernet)" : "FastEthernet)");
	}

	@Override
	public void reloadFromState() {
		loadFromState();
	}

	private void loadFromState() {
		JsonObject s = state();
		if (s.size() == 0) return;
		loaded = true;
		dhcp = bool(s, "dhcp");
		for (String key : new String[] {"hostname", "ip", "mask", "gateway", "dns"}) set(key, str(s, key));
	}

	@Override
	public void onResponse(String action, JsonObject reply) {
		if (!loaded || action.startsWith("ipconfig") || action.startsWith("wifi") || action.equals("hostname.set") || action.equals("port.set")) {
			loadFromState();
			if (action.equals("ipconfig.dhcp")) dhcp = true;
			if (screen != null) relayout();
		}
	}

	private void saveStatic() {
		request("ipconfig.static", args("ip", value("ip"), "mask", value("mask"), "gateway", value("gateway"), "dns", value("dns")));
	}

	@Override
	protected void initPage(String page, int px, int py, int pw, int ph) {
		int fx = px + 110;
		int fw = Math.min(170, pw - 110 - 50);
		if (page.equals(SETTINGS)) {
			field("hostname", fx, py, fw, "pc1");
			button("Set", fx + fw + 4, py, 40, b -> request("hostname.set", args("name", value("hostname"))));
			int ry = py + ROW * 2 + 4;
			EditBox gw = field("gateway", fx, ry, fw, "192.168.1.1");
			EditBox dns = field("dns", fx, ry + ROW, fw, "192.168.1.2");
			gw.setEditable(!dhcp);
			dns.setEditable(!dhcp);
			if (!dhcp) button("Save", fx, ry + ROW * 2 + 4, 60, b -> saveStatic());
			return;
		}
		JsonObject s = state();
		boolean on = !s.has("portUp") || bool(s, "portUp");
		portToggle(px + pw - 44, py, on, () -> {
			JsonObject a = new JsonObject();
			a.addProperty("port", 0);
			a.addProperty("up", !on);
			request("port.set", a);
		});
		int ry = py + ROW * 3;
		Button dhcpBtn = button("DHCP", fx, ry, 56, b -> {
			dhcp = true;
			request("ipconfig.dhcp");
			relayout();
		});
		Button staticBtn = button("Static", fx + 60, ry, 56, b -> {
			dhcp = false;
			relayout();
		});
		dhcpBtn.active = !dhcp;
		staticBtn.active = dhcp;
		ry += ROW;
		EditBox ip = field("ip", fx, ry, fw, "192.168.1.10");
		EditBox mask = field("mask", fx, ry + ROW, fw, "255.255.255.0");
		ip.setEditable(!dhcp);
		mask.setEditable(!dhcp);
		if (dhcp) button("Renew", fx, ry + ROW * 2 + 4, 60, b -> request("ipconfig.dhcp"));
		else button("Save", fx, ry + ROW * 2 + 4, 60, b -> saveStatic());
	}

	@Override
	protected void renderPage(GuiGraphicsExtractor g, String page, int px, int py, int pw, int ph, int mouseX, int mouseY) {
		JsonObject s = state();
		if (page.equals(SETTINGS)) {
			rowLabel(g, "Display Name", px, py);
			label(g, "Gateway / DNS IPv4" + (dhcp ? "  (set by DHCP)" : ""), px, py + ROW + 8, 0xFFFFFFFF);
			int ry = py + ROW * 2 + 4;
			rowLabel(g, "Default Gateway", px, ry);
			rowLabel(g, "DNS Server", px, ry + ROW);
			return;
		}
		rowLabel(g, "Port Status", px, py);
		boolean link = bool(s, "link");
		String linkText;
		if (laptop()) {
			JsonObject wifi = obj(s, "wifi");
			linkText = !bool(s, "portUp") ? "port off" : bool(wifi, "connected") ? "joined " + str(wifi, "ssid") + " (" + wifi.get("signal").getAsInt() + "%)"
				: bool(wifi, "joined") ? str(wifi, "ssid") + " out of range" : "no wireless network (Desktop -> Wireless)";
		} else {
			linkText = !bool(s, "cable") ? "no cable" : link ? "link up" : !bool(s, "portUp") ? "port off"
				: !str(s, "cableProblem").isEmpty() ? "wrong cable type" : "no link at the other end";
		}
		label(g, linkText, px + pw - 50 - font.width(linkText), py + 4, link ? GOOD : MUTED);
		rowLabel(g, "MAC Address", px, py + ROW);
		label(g, Mac.dotted(str(s, "mac")).toUpperCase(), px + 110, py + ROW + 4, TEXT);
		rowLabel(g, "Speed", px, py + ROW * 2);
		int speed = s.has("speed") ? s.get("speed").getAsInt() : 0;
		int max = s.has("maxSpeed") ? s.get("maxSpeed").getAsInt() : 100;
		String speedLine = (speed > 0 ? SwitchConfigPanel.speedText(speed) + ", full duplex" : "auto")
			+ (laptop() ? "  -  802.11n" : max >= 1000 ? "  -  GigabitEthernet" : "  -  FastEthernet");
		if (s.has("phone")) {
			int voice = obj(s, "phone").get("voiceVlan").getAsInt();
			if (voice > 0) speedLine += "  -  voice VLAN " + voice;
		}
		label(g, speedLine, px + 110, py + ROW * 2 + 4, TEXT);
		rowLabel(g, "IP Configuration", px, py + ROW * 3);
		int ry = py + ROW * 4;
		rowLabel(g, "IPv4 Address", px, ry);
		rowLabel(g, "Subnet Mask", px, ry + ROW);
		if (dhcp && str(s, "ip").isEmpty()) label(g, "No lease yet. Is a DHCP server reachable?", px, ry + ROW * 3 + 8, MUTED);
	}
}
