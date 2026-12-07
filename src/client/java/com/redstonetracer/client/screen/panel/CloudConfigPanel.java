package com.redstonetracer.client.screen.panel;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public class CloudConfigPanel extends SidebarPanel {
	private static final String LINKS = "ISP Links";
	private static final String DNS = "Public DNS";
	private static final String SITES = "Websites";

	private final ListView records = new ListView();
	private final List<String> recordNames = new ArrayList<>();
	private final ListView sites = new ListView();

	public CloudConfigPanel() {
		records.setEmptyText("No extra names yet");
		sites.setEmptyText("");
	}

	@Override
	protected List<Entry> entries() {
		return List.of(Entry.header("INTERNET"), Entry.page(LINKS), Entry.page(DNS), Entry.page(SITES));
	}

	@Override
	protected String pageTitle(String page) {
		return switch (page) {
			case DNS -> "Public DNS (8.8.8.8 and 1.1.1.1)";
			case SITES -> "Websites on the Internet";
			default -> "ISP Links";
		};
	}

	@Override
	public void onResponse(String action, JsonObject reply) {
		if (screen != null) relayout();
	}

	@Override
	protected void initPage(String page, int px, int py, int pw, int ph) {
		if (page.equals(DNS)) {
			field("dns.name", px + 60, py, 130, "www.myoffice.com");
			field("dns.ip", px + 196, py, 100, "203.0.113.10");
			button("Add", px + 302, py, 40, b -> request("cloud.dns.add", args("name", value("dns.name"), "ip", value("dns.ip"))));
			button("Remove", px + pw - 60, py + ph - FIELD_H, 60, b -> {
				if (records.hasSelection()) request("cloud.dns.del", args("name", recordNames.get(records.selected())));
			});
		}
	}

	@Override
	protected void renderPage(GuiGraphicsExtractor g, String page, int px, int py, int pw, int ph, int mouseX, int mouseY) {
		switch (page) {
			case LINKS -> {
				label(g, "Plug a router into a port, then on that router interface:", px, py, TEXT);
				int ly = py + 16;
				for (JsonElement e : arr(state(), "cloudPorts")) {
					JsonObject o = e.getAsJsonObject();
					int dot = !bool(o, "cable") ? 0xFF555555 : bool(o, "link") ? GOOD : 0xFFE0A040;
					g.fill(px, ly + 2, px + 6, ly + 8, dot);
					String peer = str(o, "peer");
					label(g, "Eth" + o.get("port").getAsInt() + "   " + (peer.isEmpty() ? "(free)" : peer), px + 10, ly, 0xFFFFFFFF);
					label(g, "ip address " + str(o, "customer") + " 255.255.255.0   ip route 0.0.0.0 0.0.0.0 " + str(o, "gateway"),
						px + 10, ly + 11, MUTED);
					ly += 26;
				}
				label(g, "The Internet drops packets from private addresses (192.168.x.x, 10.x.x.x,", px, ly + 4, MUTED);
				label(g, "172.16-31.x.x): set up NAT on your router so the office can get online.", px, ly + 16, MUTED);
			}
			case DNS -> {
				rowLabel(g, "Add name", px, py);
				int listTop = py + ROW + 14;
				label(g, "Extra names (e.g. your office web server's public NAT address):", px, listTop - 11, MUTED);
				recordNames.clear();
				List<String> rows = new ArrayList<>();
				for (Map.Entry<String, JsonElement> e : obj(state(), "records").entrySet()) {
					recordNames.add(e.getKey());
					rows.add(e.getKey() + "  ->  " + e.getValue().getAsString());
				}
				records.setItems(rows);
				records.render(g, font, px, listTop, pw, py + ph - FIELD_H - 6 - listTop, mouseX, mouseY);
			}
			case SITES -> {
				label(g, "Built in. Browse to one from an office PC once NAT works:", px, py, MUTED);
				List<String> rows = new ArrayList<>();
				for (Map.Entry<String, JsonElement> e : obj(state(), "builtIn").entrySet()) {
					rows.add(e.getKey() + "  ->  " + e.getValue().getAsString());
				}
				sites.setItems(rows);
				sites.render(g, font, px, py + 14, pw, ph - 14, mouseX, mouseY);
			}
			default -> {}
		}
	}

	@Override
	protected boolean pageClicked(double mx, double my, boolean doubleClick) {
		return page.equals(DNS) && records.click(mx, my) >= 0;
	}

	@Override
	protected boolean pageScrolled(double mx, double my, double amount) {
		if (page.equals(DNS)) return records.scroll(mx, my, amount);
		return page.equals(SITES) && sites.scroll(mx, my, amount);
	}
}
