package com.redstonetracer.client.screen.panel;

import com.google.gson.JsonObject;
import com.redstonetracer.net.Mac;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public class SwitchConfigPanel extends SidebarPanel {
	private static final int FAST_PORTS = 24;
	private static final int PORTS = FAST_PORTS + 2;
	private static final String SETTINGS = "Settings";
	private static final String VLANS = "VLAN Database";

	private final ListView vlanList = new ListView();
	private final List<Integer> vlanIds = new ArrayList<>();
	private int vlanFieldsFor = -1;
	private static final int CELL = 18;

	private boolean loaded = false;

	private static String shortName(int port) {
		return port >= FAST_PORTS ? "Gi0/" + (port - FAST_PORTS + 1) : "Fa0/" + (port + 1);
	}

	private static String fullName(int port) {
		return port >= FAST_PORTS ? "GigabitEthernet0/" + (port - FAST_PORTS + 1) : "FastEthernet0/" + (port + 1);
	}

	@Override
	protected List<Entry> entries() {
		List<Entry> e = new ArrayList<>(List.of(Entry.header("GLOBAL"), Entry.page(SETTINGS), Entry.header("SWITCHING"), Entry.page(VLANS),
			Entry.header("INTERFACE")));
		for (int p = 0; p < PORTS; p++) e.add(Entry.page(shortName(p)));
		return e;
	}

	private int portOf(String page) {
		for (int p = 0; p < PORTS; p++) if (shortName(p).equals(page)) return p;
		return -1;
	}

	@Override
	protected String pageTitle(String page) {
		int port = portOf(page);
		if (page.equals(VLANS)) return "VLAN Database";
		return port >= 0 ? fullName(port) : "Global Settings";
	}

	private JsonObject port(int p) {
		var list = arr(state(), "ports");
		return p < list.size() ? list.get(p).getAsJsonObject() : new JsonObject();
	}

	@Override
	public void onResponse(String action, JsonObject reply) {
		if (!loaded || action.equals("hostname.set")) {
			if (state().size() > 0) {
				loaded = true;
				set("hostname", str(state(), "hostname"));
			}
		}
		if (action.equals("switch.port") && bool(reply, "ok")) vlanFieldsFor = -1;
		if (screen != null && (action.equals("port.set") || action.equals("state") || action.startsWith("switch."))) relayout();
	}

	@Override
	public void reloadFromState() {
		set("hostname", str(state(), "hostname"));
		vlanFieldsFor = -1;
	}

	private void toggle(int p) {
		JsonObject a = new JsonObject();
		a.addProperty("port", p);
		a.addProperty("up", !bool(port(p), "up"));
		request("port.set", a);
	}

	@Override
	protected void initPage(String page, int px, int py, int pw, int ph) {
		if (page.equals(SETTINGS)) {
			int fw = Math.min(150, pw - 100 - 50);
			field("hostname", px + 100, py, fw, "Switch");
			button("Set", px + 104 + fw, py, 40, b -> request("hostname.set", args("name", value("hostname"))));
			startupButtons(px, py, pw, ph);
			return;
		}
		if (page.equals(VLANS)) {
			field("vlan.id", px + 60, py, 50, "10");
			field("vlan.name", px + 116, py, 120, "Sales");
			button("Add", px + 242, py, 40, b -> request("switch.vlan.add", args("id", value("vlan.id"), "name", value("vlan.name"))));
			button("Remove", px + pw - 60, py + ph - FIELD_H, 60, b -> {
				if (vlanList.hasSelection()) request("switch.vlan.del", args("id", String.valueOf(vlanIds.get(vlanList.selected()))));
			});
			return;
		}
		int p = portOf(page);
		if (p < 0) return;
		JsonObject o = port(p);
		portToggle(px + pw - 44, py, bool(o, "up"), () -> toggle(p));
		if (vlanFieldsFor != p) {
			vlanFieldsFor = p;
			set("mode", bool(o, "trunk") ? "trunk" : "access");
			set("access", o.has("access") ? String.valueOf(o.get("access").getAsInt()) : "1");
			set("native", o.has("native") ? String.valueOf(o.get("native").getAsInt()) : "1");
			set("allowed", o.has("allowed") ? str(o, "allowed") : "all");
			int voice = o.has("voice") ? o.get("voice").getAsInt() : 0;
			set("voice", voice > 0 ? String.valueOf(voice) : "");
		}
		int fx = px + 100;
		int ry = py + ROW * 4;
		boolean trunk = value("mode").equals("trunk");
		button("Access", fx, ry, 56, b -> {
			set("mode", "access");
			relayout();
		}).active = trunk;
		button("Trunk", fx + 60, ry, 56, b -> {
			set("mode", "trunk");
			relayout();
		}).active = !trunk;
		field(trunk ? "native" : "access", fx, ry + ROW, 56, "1");
		if (!trunk) field("voice", fx, ry + ROW * 2, 56, "none");
		else field("allowed", fx, ry + ROW * 2, 120, "all");
		button("Save", fx, ry + ROW * 3 + 4, 60, b -> {
			JsonObject a = args("access", value("access"), "native", value("native"),
				"voice", value("voice").isBlank() ? "0" : value("voice").strip(), "allowed", value("allowed"));
			a.addProperty("port", p);
			a.addProperty("trunk", value("mode").equals("trunk"));
			request("switch.port", a);
		});
	}

	private int[] cell(int p, int px, int py) {
		if (p >= FAST_PORTS) return new int[] {px + (FAST_PORTS / 2) * (CELL + 3) + 8, py + (p - FAST_PORTS) * (CELL + 3)};
		return new int[] {px + (p / 2) * (CELL + 3), py + (p % 2) * (CELL + 3)};
	}

	private int gridTop(int py) {
		return py + ROW + 22;
	}

	private static int color(JsonObject o) {
		if (!bool(o, "up")) return BAD;
		if (!bool(o, "cable")) return 0xFF3A3F47;
		return bool(o, "link") ? GOOD : 0xFFE0A040;
	}

	@Override
	protected void renderPage(GuiGraphicsExtractor g, String page, int px, int py, int pw, int ph, int mouseX, int mouseY) {
		if (page.equals(SETTINGS)) {
			rowLabel(g, "Display Name", px, py);
			label(g, "Ports — click one to turn it on or off", px, py + ROW + 8, 0xFFFFFFFF);
			int gy = gridTop(py);
			int hovered = -1;
			for (int p = 0; p < PORTS; p++) {
				int[] c = cell(p, px, gy);
				boolean hover = mouseX >= c[0] && mouseX < c[0] + CELL && mouseY >= c[1] && mouseY < c[1] + CELL;
				if (hover) hovered = p;
				g.fill(c[0], c[1], c[0] + CELL, c[1] + CELL, hover ? 0xFFFFFFFF : 0xFF0E1014);
				g.fill(c[0] + 1, c[1] + 1, c[0] + CELL - 1, c[1] + CELL - 1, 0xFF20252C);
				g.fill(c[0] + 4, c[1] + 4, c[0] + CELL - 4, c[1] + CELL - 4, color(port(p)));
				if (p >= FAST_PORTS) g.outline(c[0] - 1, c[1] - 1, CELL + 2, CELL + 2, ACCENT);
				g.centeredText(font, p >= FAST_PORTS ? "G" + (p - FAST_PORTS + 1) : String.valueOf(p + 1), c[0] + CELL / 2, c[1] + 5, 0xFF000000);
				if (bool(port(p), "trunk")) g.fill(c[0] + 1, c[1] + CELL - 3, c[0] + CELL - 1, c[1] + CELL - 1, ACCENT);
			}
			int ly = gy + CELL * 2 + 12;
			if (hovered >= 0) {
				JsonObject o = port(hovered);
				String vlan = bool(o, "trunk") ? "trunk" : "VLAN " + (o.has("access") ? o.get("access").getAsInt() : 1);
				int speed = o.has("speed") ? o.get("speed").getAsInt() : 0;
				label(g, fullName(hovered) + ": " + describe(o) + (speed > 0 ? " " + speedText(speed) : "") + "  -  " + vlan, px, ly, TEXT);
			} else {
				label(g, "green: link up   orange: no link at the other end   red: port off   grey: no cable", px, ly, MUTED);
				label(g, "blue bar: trunk   G1/G2: Gigabit uplinks (switches and routers plug in there first)", px, ly + 11, MUTED);
			}
			label(g, "MAC " + Mac.dotted(str(state(), "mac")).toUpperCase(), px, ly + 25, MUTED);
			startupStatus(g, px, py, pw, ph);
			return;
		}
		if (page.equals(VLANS)) {
			rowLabel(g, "New VLAN", px, py);
			int listTop = py + ROW + 4;
			vlanIds.clear();
			List<String> rows = new ArrayList<>();
			for (var e : arr(state(), "vlans")) {
				JsonObject v = e.getAsJsonObject();
				vlanIds.add(v.get("id").getAsInt());
				int n = v.get("ports").getAsInt();
				rows.add(String.format("%-5d %-20s %d access port%s", v.get("id").getAsInt(), str(v, "name"), n, n == 1 ? "" : "s"));
			}
			vlanList.setItems(rows);
			vlanList.render(g, font, px, listTop, pw, py + ph - FIELD_H - 6 - listTop, mouseX, mouseY);
			return;
		}
		int p = portOf(page);
		if (p < 0) return;
		JsonObject o = port(p);
		boolean trunk = value("mode").equals("trunk");
		rowLabel(g, "VLAN Mode", px, py + ROW * 4);
		rowLabel(g, trunk ? "Native VLAN" : "Access VLAN", px, py + ROW * 5);
		if (!trunk) {
			rowLabel(g, "Voice VLAN", px, py + ROW * 6);
			label(g, "for IP phones (empty = none)", px + 164, py + ROW * 6 + 4, MUTED);
		} else {
			rowLabel(g, "Allowed VLANs", px, py + ROW * 6);
			label(g, "e.g. 1,10,20-30, all or none", px + 224, py + ROW * 6 + 4, MUTED);
		}
		int mismatch = o.has("nativeMismatch") ? o.get("nativeMismatch").getAsInt() : 0;
		String vlanNote = trunk ? (mismatch > 0 ? "native VLAN mismatch: the other end uses " + mismatch : "untagged frames use this VLAN")
			: bool(o, "inactive") ? "VLAN deleted: port inactive" : "carries one VLAN, untagged";
		label(g, vlanNote, px + 164, py + ROW * 5 + 4, (bool(o, "inactive") && !trunk) || (trunk && mismatch > 0) ? BAD : MUTED);
		rowLabel(g, "Port Status", px, py);
		String text = describe(o);
		label(g, text, px + pw - 50 - font.width(text), py + 4, bool(o, "link") ? GOOD : MUTED);
		rowLabel(g, "Speed / Duplex", px, py + ROW);
		int speed = o.has("speed") ? o.get("speed").getAsInt() : 0;
		label(g, (bool(o, "link") ? speedText(speed) + ", full duplex (auto)" : "auto")
			+ (p >= FAST_PORTS ? "  -  10/100/1000BaseTX" : "  -  10/100BaseTX"), px + 100, py + ROW + 4, TEXT);
		rowLabel(g, "MAC addresses", px, py + ROW * 2);
		long macs = o.has("macs") ? o.get("macs").getAsLong() : 0;
		label(g, macs + " learned on this port", px + 100, py + ROW * 2 + 4, TEXT);
		label(g, "VLAN", px, py + ROW * 3 + 6, 0xFFFFFFFF);
	}

	static String speedText(int mbps) {
		return mbps >= 1000 ? (mbps / 1000) + " Gbps" : mbps + " Mbps";
	}

	private static String describe(JsonObject o) {
		if (!bool(o, "up")) return "port off (administratively down)";
		if (!bool(o, "cable")) return "no cable";
		if (!str(o, "cableProblem").isEmpty()) return "wrong cable type";
		return bool(o, "link") ? "link up" : "no link at the other end";
	}

	@Override
	protected boolean pageScrolled(double mx, double my, double amount) {
		return page.equals(VLANS) && vlanList.scroll(mx, my, amount);
	}

	@Override
	protected boolean pageClicked(double mx, double my, boolean doubleClick) {
		if (page.equals(VLANS)) return vlanList.click(mx, my) >= 0;
		if (!page.equals(SETTINGS)) return false;
		int px = x + SIDE_W + 6;
		int gy = gridTop(y + 18);
		for (int p = 0; p < PORTS; p++) {
			int[] c = cell(p, px, gy);
			if (mx >= c[0] && mx < c[0] + CELL && my >= c[1] && my < c[1] + CELL) {
				toggle(p);
				return true;
			}
		}
		return false;
	}
}
