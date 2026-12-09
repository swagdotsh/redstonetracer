package com.redstonetracer.client.screen.panel;

import com.google.gson.JsonObject;
import com.redstonetracer.net.Mac;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;

public class IpConfigApp extends Panel {
	private boolean dhcp;
	private boolean loaded;

	@Override
	public void onShown() {
		loadFromState();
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
		for (String key : new String[] {"ip", "mask", "gateway", "dns", "hostname"}) set(key, str(s, key));
	}

	@Override
	public void onResponse(String action, JsonObject reply) {
		if (!loaded || action.startsWith("ipconfig") || action.equals("hostname.set")) {
			loadFromState();
			if (action.equals("ipconfig.dhcp")) dhcp = true;
			if (screen != null) relayout();
		}
	}

	@Override
	protected void init() {
		int labelW = 100;
		int fx = x + labelW;
		int fw = Math.min(160, w - labelW - 70);
		int ry = y;

		field("hostname", fx, ry, fw, "pc1");
		button("Set", fx + fw + 4, ry, 40, b -> request("hostname.set", args("name", value("hostname"))));
		ry += ROW + 6;

		Button dhcpBtn = button("DHCP", fx, ry, 60, b -> {
			dhcp = true;
			request("ipconfig.dhcp");
			relayout();
		});
		Button staticBtn = button("Static", fx + 64, ry, 60, b -> {
			dhcp = false;
			relayout();
		});
		dhcpBtn.active = !dhcp;
		staticBtn.active = dhcp;
		ry += ROW + 4;

		String[][] rows = {{"ip", "192.168.1.10"}, {"mask", "255.255.255.0"}, {"gateway", "192.168.1.1"}, {"dns", "192.168.1.2"}};
		for (String[] row : rows) {
			EditBox box = field(row[0], fx, ry, fw, row[1]);
			box.setEditable(!dhcp);
			ry += ROW;
		}
		ry += 4;
		if (dhcp) {
			button("Renew lease", fx, ry, 90, b -> request("ipconfig.dhcp"));
		} else {
			button("Save", fx, ry, 60, b -> request("ipconfig.static",
				args("ip", value("ip"), "mask", value("mask"), "gateway", value("gateway"), "dns", value("dns"))));
			button("Clear", fx + 64, ry, 60, b -> {
				set("ip", "");
				set("mask", "");
				set("gateway", "");
				request("ipconfig.static", args("ip", "", "mask", "", "gateway", "", "dns", value("dns")));
			});
		}
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int ry = y;
		rowLabel(g, "Hostname", x, ry);
		ry += ROW + 6;
		rowLabel(g, "IP configuration", x, ry);
		ry += ROW + 4;
		for (String label : new String[] {"IPv4 Address", "Subnet Mask", "Default Gateway", "DNS Server"}) {
			rowLabel(g, label, x, ry);
			ry += ROW;
		}
		ry += ROW + 10;
		JsonObject s = state();
		boolean link = bool(s, "link");
		label(g, "Interface eth0   MAC " + Mac.linux(str(s, "mac")), x, ry, MUTED);
		label(g, link ? "Link: up" : "Link: down (no cable, or the port at the other end is off)", x, ry + 11, link ? GOOD : BAD);
		if (dhcp && str(s, "ip").isEmpty()) label(g, "No lease yet. Is a DHCP server reachable?", x, ry + 22, MUTED);
	}
}
