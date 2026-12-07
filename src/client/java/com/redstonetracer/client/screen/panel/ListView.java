package com.redstonetracer.client.screen.panel;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class ListView {
	public static final int ROW_H = 11;

	private List<String> items = new ArrayList<>();
	private int selected = -1;
	private int scroll = 0;
	private int x, y, w, h;
	private String empty = "";

	public void setItems(List<String> items) {
		this.items = items;
		if (selected >= items.size()) selected = items.size() - 1;
	}

	public void setEmptyText(String text) { empty = text; }

	public int selected() { return selected; }

	public void select(int index) { selected = index; }

	public boolean hasSelection() { return selected >= 0 && selected < items.size(); }

	private int visibleRows() { return Math.max(1, (h - 4) / ROW_H); }

	public void render(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
		this.x = x;
		this.y = y;
		this.w = w;
		this.h = h;
		g.fill(x, y, x + w, y + h, Panel.BOX_BORDER);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, Panel.BOX);
		if (items.isEmpty()) {
			g.text(font, empty, x + 4, y + 4, Panel.MUTED, false);
			return;
		}
		scroll = Math.max(0, Math.min(scroll, items.size() - visibleRows()));
		g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
		for (int i = scroll; i < items.size() && i < scroll + visibleRows(); i++) {
			int ry = y + 2 + (i - scroll) * ROW_H;
			boolean hover = mouseX >= x && mouseX < x + w && mouseY >= ry && mouseY < ry + ROW_H;
			if (i == selected) g.fill(x + 1, ry, x + w - 1, ry + ROW_H, Panel.SELECTED);
			else if (hover) g.fill(x + 1, ry, x + w - 1, ry + ROW_H, 0xFF262C36);
			String text = items.get(i);
			if (font.width(text) > w - 8) text = font.plainSubstrByWidth(text, w - 8 - font.width("…")) + "…";
			g.text(font, text, x + 4, ry + 2, Panel.TEXT, false);
		}
		g.disableScissor();
		if (items.size() > visibleRows()) {
			int barH = Math.max(8, (h - 2) * visibleRows() / items.size());
			int barY = y + 1 + (h - 2 - barH) * scroll / Math.max(1, items.size() - visibleRows());
			g.fill(x + w - 3, barY, x + w - 1, barY + barH, 0xFF5A6270);
		}
	}

	public int click(double mx, double my) {
		if (mx < x || mx >= x + w || my < y || my >= y + h) return -1;
		int i = scroll + (int) ((my - y - 2) / ROW_H);
		if (i < 0 || i >= items.size()) return -1;
		selected = i;
		return i;
	}

	public boolean scroll(double mx, double my, double amount) {
		if (mx < x || mx >= x + w || my < y || my >= y + h) return false;
		scroll = Math.max(0, scroll - (int) Math.signum(amount));
		return true;
	}

	public boolean contains(double mx, double my) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}
}
