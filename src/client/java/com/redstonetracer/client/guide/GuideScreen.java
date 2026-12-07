package com.redstonetracer.client.guide;

import com.redstonetracer.client.screen.panel.HtmlView;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

public class GuideScreen extends Screen {
	private static final int LIST_W = 130;
	private static final int ITEM_H = 16;

	private final @Nullable Screen parent;
	private final HtmlView view = new HtmlView();
	private String current = "";
	private int left, top, right, bottom;
	private int itemH = ITEM_H;

	public GuideScreen(@Nullable Screen parent) {
		this(parent, Guides.ALL.getFirst().id());
	}

	public GuideScreen(@Nullable Screen parent, String topic) {
		super(Component.literal("Redstone Tracer Guides"));
		this.parent = parent;
		show(topic);
	}

	private void show(String id) {
		current = id;
		view.setHtml(Guides.byId(id).html());
	}

	@Override
	protected void init() {
		int w = Math.min(width - 20, 620);
		int h = Math.min(height - 50, 380);
		left = (width - w) / 2;
		top = 24;
		right = left + w;
		bottom = top + h;
		itemH = Math.max(10, Math.min(ITEM_H, (h - 4) / Guides.ALL.size()));
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
			.bounds(width / 2 - 100, bottom + 4, 200, 20).build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		super.extractRenderState(g, mouseX, mouseY, a);
		g.centeredText(font, title, width / 2, 8, 0xFFFFFFFF);
		g.fill(left - 1, top - 1, right + 1, bottom + 1, 0xFF3A414C);
		g.fill(left, top, left + LIST_W, bottom, 0xFF1A1E24);
		int y = top + 2;
		for (Guides.Guide guide : Guides.ALL) {
			boolean selected = guide.id().equals(current);
			boolean hover = mouseX >= left && mouseX < left + LIST_W && mouseY >= y && mouseY < y + itemH;
			if (selected) g.fill(left, y, left + LIST_W, y + itemH, 0xFF2F4F7F);
			else if (hover) g.fill(left, y, left + LIST_W, y + itemH, 0xFF262C36);
			g.text(font, guide.title(), left + 6, y + (itemH - 8) / 2, selected ? 0xFFFFFFFF : 0xFFC8C8C8, false);
			y += itemH;
		}
		view.render(g, font, left + LIST_W + 1, top, right - left - LIST_W - 1, bottom - top, mouseX, mouseY);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		double mx = event.x(), my = event.y();
		if (mx >= left && mx < left + LIST_W && my >= top + 2) {
			int i = (int) ((my - top - 2) / itemH);
			if (i >= 0 && i < Guides.ALL.size()) {
				show(Guides.ALL.get(i).id());
				return true;
			}
		}
		String href = view.linkAt(mx, my);
		if (href != null && href.startsWith("guide:")) {
			show(href.substring(6));
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		return view.scroll(x, y, scrollY) || super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}
}
