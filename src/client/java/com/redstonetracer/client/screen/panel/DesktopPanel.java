package com.redstonetracer.client.screen.panel;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

public class DesktopPanel extends Panel {
	private static final int TILE_W = 74;
	private static final int TILE_H = 52;

	private record App(String name, String glyph, int color, Supplier<Panel> factory) {}

	private final List<App> apps = new java.util.ArrayList<>(List.of(
		new App("IP Configuration", "IP", 0xFF3B7DD8, IpConfigApp::new),
		new App("Web Browser", "www", 0xFF2E9E6A, BrowserApp::new),
		new App("Email", "@", 0xFFD88A3B, EmailApp::new),
		new App("Text Editor", "Aa", 0xFF8A5CC9, TextEditorApp::new),
		new App("FTP Client", "FTP", 0xFFC9455C, FtpApp::new),
		new App("Terminal", ">_", 0xFF3A3F47, null)));

	private final Panel[] opened;

	public DesktopPanel(boolean wireless) {
		if (wireless) apps.add(1, new App("Wireless", "((·))", 0xFF2A9FB0, WirelessApp::new));
		opened = new Panel[apps.size()];
	}
	private int current = -1;

	private @Nullable Panel currentApp() {
		return current < 0 ? null : opened[current];
	}

	@Override
	protected void init() {
		Panel app = currentApp();
		if (app == null) return;
		button("< Desktop", x, y, 64, b -> {
			current = -1;
			screen.setStatus("", true);
			relayout();
		});
		app.attach(screen, x, y + ROW + 4, w, h - ROW - 4);
	}

	private void open(int index) {
		App app = apps.get(index);
		if (app.factory() == null) {
			screen.selectTab("Terminal");
			return;
		}
		if (opened[index] == null) opened[index] = app.factory().get();
		current = index;
		screen.setStatus("", true);
		opened[index].bind(screen);
		opened[index].onShown();
		relayout();
	}

	private int columns() {
		return Math.max(1, (w + 8) / (TILE_W + 8));
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		Panel app = currentApp();
		if (app != null) {
			g.text(font, apps.get(current).name(), x + 72, y + 4, 0xFFFFFFFF, false);
			g.fill(x, y + ROW, x + w, y + ROW + 1, BOX_BORDER);
			app.render(g, mouseX, mouseY);
			return;
		}
		int cols = columns();
		int gridW = cols * (TILE_W + 8) - 8;
		int gx = x + (w - gridW) / 2;
		for (int i = 0; i < apps.size(); i++) {
			App a = apps.get(i);
			int tx = gx + (i % cols) * (TILE_W + 8);
			int ty = y + 6 + (i / cols) * (TILE_H + 8);
			boolean hover = mouseX >= tx && mouseX < tx + TILE_W && mouseY >= ty && mouseY < ty + TILE_H;
			if (hover) g.fill(tx, ty, tx + TILE_W, ty + TILE_H, 0xFF2E3540);
			int ix = tx + (TILE_W - 28) / 2;
			g.fill(ix, ty + 4, ix + 28, ty + 32, a.color());
			g.fill(ix, ty + 4, ix + 28, ty + 6, 0x40FFFFFF);
			g.centeredText(font, a.glyph(), ix + 14, ty + 14, 0xFFFFFFFF);
			g.centeredText(font, trim(a.name(), TILE_W), tx + TILE_W / 2, ty + 37, TEXT);
		}
		String host = str(state(), "hostname");
		String ip = str(state(), "ip");
		String info = host + (ip.isEmpty() ? "  -  no IP address" : "  -  " + ip + "  -  " + (bool(state(), "dhcp") ? "DHCP" : "static"));
		g.text(font, info, x, y + h - font.lineHeight, MUTED, false);
	}

	@Override
	public boolean mouseClicked(double mx, double my, boolean doubleClick) {
		Panel app = currentApp();
		if (app != null) return app.mouseClicked(mx, my, doubleClick);
		int cols = columns();
		int gridW = cols * (TILE_W + 8) - 8;
		int gx = x + (w - gridW) / 2;
		for (int i = 0; i < apps.size(); i++) {
			int tx = gx + (i % cols) * (TILE_W + 8);
			int ty = y + 6 + (i / cols) * (TILE_H + 8);
			if (mx >= tx && mx < tx + TILE_W && my >= ty && my < ty + TILE_H) {
				open(i);
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double amount) {
		Panel app = currentApp();
		return app != null && app.mouseScrolled(mx, my, amount);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		Panel app = currentApp();
		return app != null && app.keyPressed(event);
	}

	@Override
	public void reloadFromState() {
		for (Panel p : opened) if (p != null) p.reloadFromState();
	}

	@Override
	public void onResponse(String action, JsonObject reply) {
		for (Panel p : opened) if (p != null) p.onResponse(action, reply);
	}
}
