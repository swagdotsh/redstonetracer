package com.redstonetracer.client.screen.panel;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public abstract class SidebarPanel extends Panel {
	protected static final int SIDE_W = 84;
	private static final int ITEM_H = 14;

	protected record Entry(String label, boolean header) {
		static Entry header(String label) { return new Entry(label, true); }

		static Entry page(String label) { return new Entry(label, false); }
	}

	protected String page = "";
	private int sideScroll = 0;

	protected abstract List<Entry> entries();

	protected abstract void initPage(String page, int px, int py, int pw, int ph);

	protected abstract void renderPage(GuiGraphicsExtractor g, String page, int px, int py, int pw, int ph, int mouseX, int mouseY);

	protected String pageTitle(String page) { return page; }

	protected void select(String newPage) {
		page = newPage;
		relayout();
	}

	private int contentX() { return x + SIDE_W + 6; }

	private int contentY() { return y + ITEM_H + 4; }

	@Override
	protected void init() {
		List<Entry> entries = entries();
		if (entries.stream().noneMatch(e -> !e.header() && e.label().equals(page))) {
			page = entries.stream().filter(e -> !e.header()).map(Entry::label).findFirst().orElse("");
		}
		initPage(page, contentX(), contentY(), x + w - contentX(), y + h - contentY());
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		g.fill(x, y, x + SIDE_W, y + h, 0xFF1A1E24);
		List<Entry> all = entries();
		int visible = h / ITEM_H;
		sideScroll = Math.max(0, Math.min(sideScroll, all.size() - visible));
		g.enableScissor(x, y, x + SIDE_W, y + h);
		int ry = y;
		for (Entry e : all.subList(sideScroll, all.size())) {
			if (e.header()) {
				g.fill(x, ry, x + SIDE_W, ry + ITEM_H, 0xFF2C333D);
				g.centeredText(font, e.label(), x + SIDE_W / 2, ry + 3, 0xFFFFFFFF);
			} else {
				boolean selected = e.label().equals(page);
				boolean hover = mouseX >= x && mouseX < x + SIDE_W && mouseY >= ry && mouseY < ry + ITEM_H;
				if (selected) g.fill(x, ry, x + SIDE_W, ry + ITEM_H, SELECTED);
				else if (hover) g.fill(x, ry, x + SIDE_W, ry + ITEM_H, 0xFF262C36);
				g.centeredText(font, trim(e.label(), SIDE_W - 4), x + SIDE_W / 2, ry + 3, selected ? 0xFFFFFFFF : TEXT);
			}
			ry += ITEM_H;
		}
		g.disableScissor();
		if (all.size() > visible) {
			int barH = Math.max(8, h * visible / all.size());
			int barY = y + (h - barH) * sideScroll / Math.max(1, all.size() - visible);
			g.fill(x + SIDE_W - 2, barY, x + SIDE_W, barY + barH, 0xFF5A6270);
		}
		int cx = contentX();
		g.fill(cx, y, x + w, y + ITEM_H, 0xFF2C333D);
		g.centeredText(font, pageTitle(page), cx + (x + w - cx) / 2, y + 3, 0xFFFFFFFF);
		renderPage(g, page, cx, contentY(), x + w - cx, y + h - contentY(), mouseX, mouseY);
	}

	@Override
	public boolean mouseClicked(double mx, double my, boolean doubleClick) {
		if (mx >= x && mx < x + SIDE_W && my >= y) {
			int i = (int) ((my - y) / ITEM_H) + sideScroll;
			List<Entry> entries = entries();
			if (i < entries.size() && !entries.get(i).header()) {
				if (!entries.get(i).label().equals(page)) select(entries.get(i).label());
				return true;
			}
		}
		return pageClicked(mx, my, doubleClick);
	}

	protected boolean pageClicked(double mx, double my, boolean doubleClick) { return false; }

	@Override
	public final boolean mouseScrolled(double mx, double my, double amount) {
		if (mx >= x && mx < x + SIDE_W && my >= y && my < y + h) {
			sideScroll = Math.max(0, sideScroll - (int) Math.signum(amount) * 2);
			return true;
		}
		return pageScrolled(mx, my, amount);
	}

	protected boolean pageScrolled(double mx, double my, double amount) { return false; }

	protected void portToggle(int bx, int by, boolean on, Runnable toggle) {
		button((on ? "[x] " : "[  ] ") + "On", bx, by, 44, b -> toggle.run());
	}
}
