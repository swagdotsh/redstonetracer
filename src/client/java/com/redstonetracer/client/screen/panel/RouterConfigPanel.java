package com.redstonetracer.client.screen.panel;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.redstonetracer.net.Mac;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public class RouterConfigPanel extends SidebarPanel {
	private static final String SETTINGS = "Settings";
	private static final String STATIC = "Static";
	private static final String NAT = "NAT";
	private static final String[] NAT_SIDES = {"NONE", "INSIDE", "OUTSIDE"};

	private final ListView routes = new ListView();
	private final List<JsonObject> routeRows = new ArrayList<>();
	private final ListView natList = new ListView();
	private final List<JsonObject> natRows = new ArrayList<>();
	private boolean loaded = false;

	public RouterConfigPanel() {
		routes.setEmptyText("No static routes (connected networks are routed automatically)");
		natList.setEmptyText("No NAT configured");
		values.put("route.mask", "255.255.255.0");
		values.put("nat.mask", "255.255.255.0");
	}

	private List<JsonObject> ifaces() {
		List<JsonObject> list = new ArrayList<>();
		for (JsonElement e : arr(state(), "interfaces")) list.add(e.getAsJsonObject());
		if (list.isEmpty()) {
			for (int p = 0; p < 6; p++) {
				JsonObject o = new JsonObject();
				o.addProperty("short", p < 4 ? "Gi0/" + p : "Se0/0/" + (p - 4));
				o.addProperty("port", p);
				list.add(o);
			}
		}
		return list;
	}

	private JsonObject ifaceByName(String name) {
		for (JsonObject i : ifaces()) if (str(i, "short").equals(name)) return i;
		return null;
	}

	@Override
	protected List<Entry> entries() {
		List<Entry> e = new ArrayList<>(List.of(Entry.header("GLOBAL"), Entry.page(SETTINGS), Entry.header("ROUTING"), Entry.page(STATIC),
			Entry.page(NAT), Entry.header("INTERFACE")));
		for (JsonObject i : ifaces()) e.add(Entry.page(str(i, "short")));
		return e;
	}

	@Override
	protected String pageTitle(String page) {
		JsonObject i = ifaceByName(page);
		if (i != null) return str(i, "name").isEmpty() ? page : str(i, "name");
		return switch (page) {
			case STATIC -> "Static Routes";
			case NAT -> "NAT (Network Address Translation)";
			default -> "Global Settings";
		};
	}

	@Override
	public void reloadFromState() {
		loadFromState();
	}

	private void loadFromState() {
		if (state().size() == 0) return;
		loaded = true;
		set("hostname", str(state(), "hostname"));
		for (JsonObject i : ifaces()) {
			String n = str(i, "short");
			set("ip:" + n, str(i, "ip"));
			set("mask:" + n, str(i, "mask"));
			set("helper:" + n, str(i, "helper"));
			set("nat:" + n, str(i, "nat").isEmpty() ? "NONE" : str(i, "nat"));
			set("clock:" + n, i.has("clock") && i.get("clock").getAsInt() > 0 ? String.valueOf(i.get("clock").getAsInt()) : "");
			set("encap:" + n, str(i, "encap").isEmpty() ? "hdlc" : str(i, "encap"));
			set("vlan:" + n, i.has("vlan") && i.get("vlan").getAsInt() > 0 ? String.valueOf(i.get("vlan").getAsInt()) : "");
		}
		if (value("nat.iface").isEmpty() || ifaceByName(value("nat.iface")) == null) set("nat.iface", "Gi0/1");
	}

	@Override
	public void onShown() {
		loadFromState();
	}

	@Override
	public void onResponse(String action, JsonObject reply) {
		boolean ok = bool(reply, "ok");
		if (!loaded || action.equals("state") || (action.startsWith("router.") && ok) || action.equals("port.set")) loadFromState();
		else if (action.equals("hostname.set")) set("hostname", str(state(), "hostname"));
		if (action.equals("router.subif.add") && ok && reply.has("created")) {
			int created = reply.get("created").getAsInt();
			List<JsonObject> list = ifaces();
			if (created < list.size()) page = str(list.get(created), "short");
		}
		if (action.equals("router.subif.del") && ok) page = SETTINGS;
		if (screen != null) relayout();
	}

	private static String natLabel(String side) {
		return switch (side) {
			case "INSIDE" -> "NAT: inside";
			case "OUTSIDE" -> "NAT: outside";
			default -> "NAT: off";
		};
	}

	@Override
	protected void initPage(String page, int px, int py, int pw, int ph) {
		int fx = px + 100;
		int fw = Math.min(170, pw - 100 - 50);
		if (page.equals(SETTINGS)) {
			field("hostname", fx, py, fw, "Router");
			button("Set", fx + fw + 4, py, 40, b -> request("hostname.set", args("name", value("hostname"))));
			startupButtons(px, py, pw, ph);
			return;
		}
		if (page.equals(STATIC)) {
			int ry = py;
			field("route.network", fx, ry, fw, "10.0.2.0");
			field("route.mask", fx, ry + ROW, fw, "255.255.255.0");
			field("route.next", fx, ry + ROW * 2, fw, "10.0.0.2");
			button("Add", fx, ry + ROW * 3 + 2, 50, b -> request("router.route.add",
				args("network", value("route.network"), "mask", value("route.mask"), "nextHop", value("route.next"))));
			button("Remove", px + pw - 60, py + ph - FIELD_H, 60, b -> {
				if (!routes.hasSelection()) return;
				JsonObject r = routeRows.get(routes.selected());
				JsonObject a = args("network", str(r, "network"), "nextHop", str(r, "nextHop"));
				a.addProperty("prefix", r.get("prefix").getAsInt());
				request("router.route.del", a);
			});
			return;
		}
		if (page.equals(NAT)) {
			int nfw = Math.min(110, (pw - 100 - 60) / 2);
			field("nat.network", fx, py, nfw, "192.168.1.0");
			field("nat.mask", fx + nfw + 4, py, nfw, "255.255.255.0");
			button("Outside: " + value("nat.iface"), fx, py + ROW, nfw, b -> {
				List<JsonObject> list = ifaces();
				int at = 0;
				for (int i = 0; i < list.size(); i++) if (str(list.get(i), "short").equals(value("nat.iface"))) at = i;
				set("nat.iface", str(list.get((at + 1) % list.size()), "short"));
				relayout();
			});
			button("Turn on PAT", fx + nfw + 4, py + ROW, nfw, b -> request("router.nat.pat",
				args("network", value("nat.network"), "mask", value("nat.mask"), "iface", value("nat.iface"))));
			field("nat.local", fx, py + ROW * 2 + 6, nfw, "192.168.1.10");
			field("nat.global", fx + nfw + 4, py + ROW * 2 + 6, nfw, "203.0.113.10");
			button("Add", fx + nfw * 2 + 8, py + ROW * 2 + 6, 36, b -> request("router.nat.static.add",
				args("local", value("nat.local"), "global", value("nat.global"))));
			button("Remove", px + pw - 60, py + ph - FIELD_H, 60, b -> {
				if (!natList.hasSelection()) return;
				JsonObject row = natRows.get(natList.selected());
				if (row == null) return;
				if (row.has("acl")) {
					JsonObject a = new JsonObject();
					a.addProperty("acl", row.get("acl").getAsInt());
					request("router.nat.pat.del", a);
				} else {
					request("router.nat.static.del", args("local", str(row, "local"), "global", str(row, "global")));
				}
			});
			return;
		}
		JsonObject i = ifaceByName(page);
		if (i == null) return;
		String n = page;
		int index = i.get("port").getAsInt();
		boolean sub = i.has("sub") && i.get("sub").getAsInt() > 0;
		boolean serial = bool(i, "serial");
		boolean on = bool(i, "up");
		portToggle(px + pw - 44, py, on, () -> {
			JsonObject a = new JsonObject();
			a.addProperty("port", index);
			a.addProperty("up", !on);
			request("port.set", a);
		});
		int ry = py + ROW * 2 + 4;
		if (sub) field("vlan:" + n, fx, ry, 50, "10");
		if (serial && !str(i, "role").equals("DTE")) field("clock:" + n, fx, ry, 70, "64000");
		ry += ROW;
		field("ip:" + n, fx, ry, fw, serial ? "10.0.0.1" : "192.168.1.1");
		field("mask:" + n, fx, ry + ROW, fw, serial ? "255.255.255.252" : "255.255.255.0");
		if (serial) {
			String encap = value("encap:" + n).isEmpty() ? "hdlc" : value("encap:" + n);
			button(encap.equals("ppp") ? "PPP" : "HDLC", fx, ry + ROW * 2, 100, b -> {
				set("encap:" + n, encap.equals("ppp") ? "hdlc" : "ppp");
				relayout();
			});
		} else {
			field("helper:" + n, fx, ry + ROW * 2, fw, "optional");
		}
		String side = value("nat:" + n).isEmpty() ? "NONE" : value("nat:" + n);
		button(natLabel(side), fx, ry + ROW * 3, 100, b -> {
			int at = java.util.Arrays.asList(NAT_SIDES).indexOf(side);
			set("nat:" + n, NAT_SIDES[(at + 1) % NAT_SIDES.length]);
			relayout();
		});
		button("Save", fx, ry + ROW * 4 + 4, 60, b -> {
			JsonObject a = args("ip", value("ip:" + n), "mask", value("mask:" + n), "helper", value("helper:" + n), "nat", value("nat:" + n));
			a.addProperty("port", index);
			a.addProperty("up", bool(i, "up"));
			if (sub) {
				try {
					a.addProperty("vlan", Integer.parseInt(value("vlan:" + n).strip()));
				} catch (NumberFormatException e) {
					a.addProperty("vlan", 0);
				}
			}
			if (serial) {
				a.addProperty("encap", value("encap:" + n));
				if (!str(i, "role").equals("DTE")) a.addProperty("clock", value("clock:" + n).strip());
			}
			request("router.iface", a);
		});
		if (sub) {
			button("Delete", px + pw - 60, py + ph - FIELD_H, 60, b -> {
				JsonObject a = new JsonObject();
				a.addProperty("index", index);
				request("router.subif.del", a);
			});
		} else if (!serial) {
			field("newsub:" + n, px + pw - 110, py + ph - FIELD_H, 40, "VLAN");
			button("Add .VLAN", px + pw - 66, py + ph - FIELD_H, 66, b -> {
				JsonObject a = new JsonObject();
				a.addProperty("port", i.has("physical") ? i.get("physical").getAsInt() : index);
				try {
					a.addProperty("vlan", Integer.parseInt(value("newsub:" + n).strip()));
				} catch (NumberFormatException e) {
					a.addProperty("vlan", -1);
				}
				request("router.subif.add", a);
			});
		}
	}

	@Override
	protected void renderPage(GuiGraphicsExtractor g, String page, int px, int py, int pw, int ph, int mouseX, int mouseY) {
		if (page.equals(SETTINGS)) {
			rowLabel(g, "Display Name", px, py);
			int ry = py + ROW + 10;
			label(g, "Interfaces:", px, ry, 0xFFFFFFFF);
			int ly = ry + 12;
			for (JsonObject i : ifaces()) {
				if (ly > py + ph - FIELD_H - 16) break;
				g.fill(px, ly + 1, px + 6, ly + 7, dot(i));
				String nat = str(i, "nat");
				label(g, String.format("%-9s", str(i, "short")) + "  " + (str(i, "ip").isEmpty() ? "unassigned" : str(i, "ip") + " / " + str(i, "mask"))
					+ "   " + linkText(i) + (nat.equals("INSIDE") ? "   NAT inside" : nat.equals("OUTSIDE") ? "   NAT outside" : ""), px + 10, ly, TEXT);
				ly += 11;
			}
			startupStatus(g, px, py, pw, ph);
			return;
		}
		if (page.equals(STATIC)) {
			rowLabel(g, "Network", px, py);
			rowLabel(g, "Mask", px, py + ROW);
			rowLabel(g, "Next Hop", px, py + ROW * 2);
			int listTop = py + ROW * 4 + 6;
			routeRows.clear();
			List<String> texts = new ArrayList<>();
			for (JsonElement e : arr(state(), "routes")) {
				JsonObject r = e.getAsJsonObject();
				routeRows.add(r);
				texts.add(str(r, "network") + "/" + r.get("prefix").getAsInt() + "  via " + str(r, "nextHop")
					+ (bool(r, "usable") ? "" : "   (next hop not reachable)"));
			}
			routes.setItems(texts);
			routes.render(g, font, px, listTop, pw, py + ph - FIELD_H - 4 - listTop, mouseX, mouseY);
			return;
		}
		if (page.equals(NAT)) {
			rowLabel(g, "PAT: inside net", px, py);
			rowLabel(g, "shares address of", px, py + ROW);
			rowLabel(g, "Static: in -> public", px, py + ROW * 2 + 6);
			int listTop = py + ROW * 3 + 14;
			natRows.clear();
			List<String> texts = new ArrayList<>();
			JsonObject nat = obj(state(), "nat");
			for (JsonElement e : arr(nat, "overload")) {
				JsonObject o = e.getAsJsonObject();
				natRows.add(o);
				texts.add("PAT: " + str(o, "acl_text") + "  ->  " + str(o, "iface") + "'s address");
			}
			for (JsonElement e : arr(nat, "static")) {
				JsonObject o = e.getAsJsonObject();
				natRows.add(o);
				texts.add("Static: " + str(o, "local") + "  <->  " + str(o, "global"));
			}
			List<JsonElement> live = arr(nat, "translations").asList();
			if (!live.isEmpty()) {
				natRows.add(null);
				texts.add("— live translations —");
				for (JsonElement e : live) {
					natRows.add(null);
					texts.add("  " + e.getAsString());
				}
			}
			natList.setItems(texts);
			natList.render(g, font, px, listTop, pw, py + ph - FIELD_H - 4 - listTop, mouseX, mouseY);
			return;
		}
		JsonObject i = ifaceByName(page);
		if (i == null) return;
		boolean sub = i.has("sub") && i.get("sub").getAsInt() > 0;
		boolean serial = bool(i, "serial");
		rowLabel(g, "Port Status", px, py);
		String lt = linkText(i);
		label(g, lt, px + pw - 50 - font.width(lt), py + 4, bool(i, "link") && bool(i, "up") && bool(i, "parentUp") ? GOOD : MUTED);
		rowLabel(g, "MAC Address", px, py + ROW);
		label(g, Mac.dotted(str(i, "mac")).toUpperCase(), px + 100, py + ROW + 4, TEXT);
		int ry = py + ROW * 2 + 4;
		if (sub) {
			rowLabel(g, "802.1Q VLAN", px, ry);
			label(g, "(the switch port must be a trunk)", px + 156, ry + 4, MUTED);
		}
		if (serial) {
			String role = str(i, "role");
			rowLabel(g, "Clock Rate", px, ry);
			if (role.equals("DTE")) label(g, "DTE end: the other router supplies the clock", px + 100, ry + 4, MUTED);
			else label(g, role.equals("DCE") ? "bit/s (DCE end: you supply the clock)" : "bit/s (only used on the DCE end)", px + 174, ry + 4, MUTED);
		}
		ry += ROW;
		rowLabel(g, "IP Address", px, ry);
		rowLabel(g, "Subnet Mask", px, ry + ROW);
		rowLabel(g, serial ? "Encapsulation" : "DHCP Helper", px, ry + ROW * 2);
		rowLabel(g, "NAT", px, ry + ROW * 3);
		if (serial && !str(i, "problem").isEmpty()) {
			label(g, "Protocol down: " + str(i, "problem"), px, py + ph - FIELD_H - 8, 0xFFE0A040);
		}
		if (!sub && !serial) label(g, "VLAN sub-interface:", px + pw - 110 - font.width("VLAN sub-interface:") - 4, py + ph - FIELD_H + 4, MUTED);
	}

	private static String linkText(JsonObject i) {
		if (!bool(i, "cable")) return "no cable";
		if (bool(i, "serial") && bool(i, "up") && !bool(i, "link") && !str(i, "problem").isEmpty()) return str(i, "role") + ": up, protocol down";
		if (bool(i, "serial") && bool(i, "link")) return "link up (" + str(i, "role") + ")";
		if (!bool(i, "up") || (i.has("parentUp") && !bool(i, "parentUp"))) return "port off";
		return bool(i, "link") ? "link up" : "no link at the other end";
	}

	private static int dot(JsonObject i) {
		if (!bool(i, "cable")) return 0xFF555555;
		if (!bool(i, "up") || (i.has("parentUp") && !bool(i, "parentUp"))) return BAD;
		return bool(i, "link") ? GOOD : 0xFFE0A040;
	}

	@Override
	protected boolean pageClicked(double mx, double my, boolean doubleClick) {
		if (page.equals(STATIC)) return routes.click(mx, my) >= 0;
		if (page.equals(NAT)) return natList.click(mx, my) >= 0;
		return false;
	}

	@Override
	protected boolean pageScrolled(double mx, double my, double amount) {
		if (page.equals(STATIC)) return routes.scroll(mx, my, amount);
		return page.equals(NAT) && natList.scroll(mx, my, amount);
	}
}
