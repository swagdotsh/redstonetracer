package com.redstonetracer.client.screen.panel;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public class ServicesPanel extends Panel {
	private static final String[] SERVICES = {"DHCP", "DNS", "HTTP", "EMAIL", "FTP"};
	private static final String[] KEYS = {"dhcp", "dns", "http", "mail", "ftp"};
	private static final int SIDE_W = 64;

	private int service = 0;
	private final ListView list = new ListView();
	private final ListView list2 = new ListView();
	private final List<JsonObject> rows = new ArrayList<>();
	private final List<String> rows2 = new ArrayList<>();
	private String editingPage = null;

	public ServicesPanel() {
		values.put("dhcp.mask", "255.255.255.0");
	}

	private JsonObject svc() {
		return obj(obj(state(), "services"), KEYS[service]);
	}

	private void pick(int index) {
		service = index;
		editingPage = null;
		list.select(-1);
		list2.select(-1);
		relayout();
	}

	@Override
	protected void init() {
		for (int i = 0; i < SERVICES.length; i++) {
			int index = i;
			var b = button(SERVICES[i], x, y + i * (ROW + 2), SIDE_W - 6, btn -> pick(index));
			b.active = i != service;
		}
		int cx = x + SIDE_W;
		int cw = w - SIDE_W;
		boolean running = bool(svc(), "running");
		button(running ? "On" : "Off", cx + cw - 50, y, 50, b -> {
			JsonObject a = args("service", KEYS[service]);
			a.addProperty("running", !running);
			request("service.set", a);
		});

		int bottom = y + h - FIELD_H;
		switch (service) {
			case 0 -> {
				int fw = (cw - 120) / 2;
				int r1 = bottom - ROW * 2, r2 = bottom - ROW;
				field("dhcp.network", cx + 52, r1 - ROW, fw, "192.168.1.0");
				field("dhcp.mask", cx + 52 + fw + 60, r1 - ROW, fw, "255.255.255.0");
				field("dhcp.start", cx + 52, r1, fw, "192.168.1.100");
				field("dhcp.end", cx + 52 + fw + 60, r1, fw, "192.168.1.199");
				field("dhcp.gateway", cx + 52, r2, fw, "192.168.1.1");
				field("dhcp.dns", cx + 52 + fw + 60, r2, fw, "optional");
				button("Add pool", cx, bottom, 70, b -> request("dhcp.pool.add", args("network", value("dhcp.network"),
					"mask", value("dhcp.mask"), "start", value("dhcp.start"), "end", value("dhcp.end"),
					"gateway", value("dhcp.gateway"), "dns", value("dhcp.dns"))));
				button("Remove", cx + 74, bottom, 60, b -> {
					if (!list.hasSelection()) return;
					JsonObject p = rows.get(list.selected());
					JsonObject a = args("network", str(p, "network"));
					a.addProperty("prefix", p.get("prefix").getAsInt());
					request("dhcp.pool.del", a);
				});
			}
			case 1 -> {
				int fw = (cw - 100) / 2;
				field("dns.name", cx + 40, bottom - ROW, fw, "www.office.mc");
				field("dns.ip", cx + 40 + fw + 56, bottom - ROW, fw - 56 + 60, "192.168.1.10");
				button("Add", cx, bottom, 60, b -> request("dns.add", args("name", value("dns.name"), "ip", value("dns.ip"))));
				button("Remove", cx + 64, bottom, 60, b -> {
					if (list.hasSelection()) request("dns.del", args("name", str(rows.get(list.selected()), "key")));
				});
			}
			case 2 -> {
				if (editingPage == null) {
					button("New page", cx, bottom, 70, b -> {
						editingPage = "";
						set("http.name", "");
						set("http.html", "<html><head><title>New page</title></head><body>\n<h1>Hello</h1>\n<p>Text here.</p>\n</body></html>");
						relayout();
					});
					button("Edit", cx + 74, bottom, 50, b -> {
						if (!list.hasSelection()) return;
						editingPage = str(rows.get(list.selected()), "key");
						set("http.name", editingPage);
						set("http.html", str(obj(svc(), "pages"), editingPage));
						relayout();
					});
					button("Delete", cx + 128, bottom, 50, b -> {
						if (list.hasSelection()) request("http.delete", args("name", str(rows.get(list.selected()), "key")));
					});
				} else {
					field("http.name", cx + 36, y + ROW + 2, cw - 36 - 112, "page.html");
					button("Save", cx + cw - 108, y + ROW + 2, 50, b -> request("http.save", args("name", value("http.name"), "html", value("http.html"))));
					button("Back", cx + cw - 54, y + ROW + 2, 54, b -> {
						editingPage = null;
						relayout();
					});
					textArea("http.html", cx, y + ROW * 2 + 6, cw, h - ROW * 2 - 6, 32000, "<html>...");
				}
			}
			case 3 -> {
				int fw = (cw - 110) / 2;
				field("mail.domain", cx + 44, y + ROW + 2, cw - 44 - 54, "office.mc");
				button("Set", cx + cw - 50, y + ROW + 2, 50, b -> request("mail.domain", args("domain", value("mail.domain"))));
				field("mail.user", cx + 30, bottom - ROW, fw, "alice");
				passwordField("mail.password", cx + 30 + fw + 54, bottom - ROW, fw, "");
				button("Add user", cx, bottom, 70, b -> request("mail.user.add", args("user", value("mail.user"), "password", value("mail.password"))));
				button("Remove", cx + 74, bottom, 60, b -> {
					if (list.hasSelection()) request("mail.user.del", args("user", str(rows.get(list.selected()), "key")));
				});
			}
			case 4 -> {
				int fw = (cw - 110) / 2;
				field("ftp.user", cx + 30, bottom - ROW, fw, "user");
				passwordField("ftp.password", cx + 30 + fw + 54, bottom - ROW, fw, "");
				button("Add user", cx, bottom, 70, b -> request("ftp.user.add", args("user", value("ftp.user"), "password", value("ftp.password"))));
				button("Remove user", cx + 74, bottom, 80, b -> {
					if (list.hasSelection()) request("ftp.user.del", args("user", str(rows.get(list.selected()), "key")));
				});
				button("Delete file", cx + cw - 80, bottom, 80, b -> {
					if (list2.hasSelection()) request("ftp.file.del", args("name", rows2.get(list2.selected())));
				});
			}
			default -> {}
		}
	}

	@Override
	public void reloadFromState() {
		onShown();
		set("mail.domain", str(svc(), "domain"));
	}

	@Override
	public void onResponse(String action, JsonObject reply) {
		if (action.equals("service.set") || action.equals("state")) {
			if (action.equals("state")) onShown();
			relayout();
		} else if (action.equals("http.save") && bool(reply, "ok")) {
			editingPage = null;
			relayout();
		} else if (action.equals("mail.domain") && bool(reply, "ok")) {
			set("mail.domain", str(svc(), "domain"));
		}
	}

	@Override
	public void onShown() {
		set("mail.domain", str(obj(obj(state(), "services"), "mail"), "domain"));
	}

	private static JsonObject keyed(String key, String text) {
		JsonObject o = new JsonObject();
		o.addProperty("key", key);
		o.addProperty("text", text);
		return o;
	}

	private void setRows(List<JsonObject> newRows) {
		rows.clear();
		rows.addAll(newRows);
		List<String> texts = new ArrayList<>();
		for (JsonObject r : rows) texts.add(str(r, "text"));
		list.setItems(texts);
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int cx = x + SIDE_W;
		int cw = w - SIDE_W;
		g.fill(cx - 4, y, cx - 3, y + h, BOX_BORDER);
		JsonObject s = svc();
		boolean running = bool(s, "running");
		g.text(font, SERVICES[service], cx, y + 4, 0xFFFFFFFF, false);
		g.text(font, running ? "running" : "stopped", cx + cw - 54 - font.width(running ? "running" : "stopped"), y + 4, running ? GOOD : MUTED, false);

		int bottom = y + h - FIELD_H;
		List<JsonObject> newRows = new ArrayList<>();
		switch (service) {
			case 0 -> {
				for (JsonElement e : arr(s, "pools")) {
					JsonObject p = e.getAsJsonObject().deepCopy();
					p.addProperty("text", str(p, "network") + "/" + p.get("prefix").getAsInt() + "   " + str(p, "start") + " - " + str(p, "end")
						+ "   gw " + (str(p, "gateway").isEmpty() ? "-" : str(p, "gateway")) + "   dns " + (str(p, "dns").isEmpty() ? "-" : str(p, "dns"))
						+ "   (" + p.get("leased").getAsInt() + " leased)");
					newRows.add(p);
				}
				setRows(newRows);
				list.setEmptyText("No pools. Fill in the fields below and press Add pool.");
				int listBottom = bottom - ROW * 3 - 4;
				list.render(g, font, cx, y + ROW + 2, cw, listBottom - (y + ROW + 2), mouseX, mouseY);
				int fw = (cw - 120) / 2;
				int r0 = bottom - ROW * 3, r1 = bottom - ROW * 2, r2 = bottom - ROW;
				rowLabel(g, "Network", cx, r0);
				rowLabel(g, "Mask", cx + 52 + fw + 6, r0);
				rowLabel(g, "Start IP", cx, r1);
				rowLabel(g, "End IP", cx + 52 + fw + 6, r1);
				rowLabel(g, "Gateway", cx, r2);
				rowLabel(g, "DNS", cx + 52 + fw + 6, r2);
			}
			case 1 -> {
				for (Map.Entry<String, JsonElement> e : obj(s, "records").entrySet()) {
					newRows.add(keyed(e.getKey(), e.getKey() + "   A   " + e.getValue().getAsString()));
				}
				setRows(newRows);
				list.setEmptyText("No records. Add a name and the address it stands for.");
				list.render(g, font, cx, y + ROW + 2, cw, bottom - ROW - 4 - (y + ROW + 2), mouseX, mouseY);
				int fw = (cw - 100) / 2;
				rowLabel(g, "Name", cx, bottom - ROW);
				rowLabel(g, "Address", cx + 40 + fw + 6, bottom - ROW);
			}
			case 2 -> {
				if (editingPage == null) {
					for (Map.Entry<String, JsonElement> e : obj(s, "pages").entrySet()) {
						newRows.add(keyed(e.getKey(), e.getKey() + "   (" + e.getValue().getAsString().length() + " chars)"));
					}
					setRows(newRows);
					list.setEmptyText("No pages.");
					list.render(g, font, cx, y + ROW + 2, cw, bottom - 4 - (y + ROW + 2), mouseX, mouseY);
				} else {
					rowLabel(g, "File", cx, y + ROW + 2);
				}
			}
			case 3 -> {
				JsonObject waiting = obj(s, "waiting");
				for (Map.Entry<String, JsonElement> e : obj(s, "users").entrySet()) {
					int n = waiting.has(e.getKey()) ? waiting.get(e.getKey()).getAsInt() : 0;
					String domain = str(s, "domain");
					newRows.add(keyed(e.getKey(), e.getKey() + (domain.isEmpty() ? "" : "@" + domain) + "   (" + n + " waiting)"));
				}
				setRows(newRows);
				list.setEmptyText("No users. Set a domain, then add users.");
				rowLabel(g, "Domain", cx, y + ROW + 2);
				int top = y + ROW * 2 + 6;
				list.render(g, font, cx, top, cw, bottom - ROW - 4 - top, mouseX, mouseY);
				int fw = (cw - 110) / 2;
				rowLabel(g, "User", cx, bottom - ROW);
				rowLabel(g, "Password", cx + 30 + fw + 6, bottom - ROW);
			}
			case 4 -> {
				for (Map.Entry<String, JsonElement> e : obj(s, "users").entrySet()) newRows.add(keyed(e.getKey(), e.getKey()));
				setRows(newRows);
				rows2.clear();
				arr(s, "files").forEach(e -> rows2.add(e.getAsString()));
				list2.setItems(new ArrayList<>(rows2));
				list.setEmptyText("No users");
				list2.setEmptyText("No files");
				int half = (cw - 8) / 2;
				int top = y + ROW + 14;
				label(g, "Users", cx, y + ROW + 3, MUTED);
				label(g, "Files", cx + half + 8, y + ROW + 3, MUTED);
				list.render(g, font, cx, top, half, bottom - ROW - 4 - top, mouseX, mouseY);
				list2.render(g, font, cx + half + 8, top, cw - half - 8, bottom - ROW - 4 - top, mouseX, mouseY);
				int fw = (cw - 110) / 2;
				rowLabel(g, "User", cx, bottom - ROW);
				rowLabel(g, "Password", cx + 30 + fw + 6, bottom - ROW);
			}
			default -> {}
		}
	}

	@Override
	public boolean mouseClicked(double mx, double my, boolean doubleClick) {
		int i = list.click(mx, my);
		if (i >= 0) {
			if (service == 0) {
				JsonObject p = rows.get(i);
				for (String k : new String[] {"network", "start", "end", "gateway", "dns"}) set("dhcp." + k, str(p, k));
				relayout();
			} else if (service == 2 && doubleClick) {
				editingPage = str(rows.get(i), "key");
				set("http.name", editingPage);
				set("http.html", str(obj(svc(), "pages"), editingPage));
				relayout();
			}
			return true;
		}
		return list2.click(mx, my) >= 0;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double amount) {
		return list.scroll(mx, my, amount) || list2.scroll(mx, my, amount);
	}
}
