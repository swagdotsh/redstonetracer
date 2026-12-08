package com.redstonetracer.client.sim;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public class SimulationScreen extends Screen {
	private static final int ROW_H = 12;
	private static final int TEXT = 0xFFE0E0E0;
	private static final int MUTED = 0xFF9AA3AE;
	private static final int BAD = 0xFFFF6B6B;
	private static final int ACCENT = 0xFF4DA6FF;

	private int left, top, right, bottom, listRight, listTop, listBottom;
	private int scroll;
	private int shownCurrent = -2;
	private Button playButton;

	public SimulationScreen() {
		super(Component.literal("Simulation Event List"));
	}

	@Override
	protected void init() {
		int w = Math.min(width - 20, 520);
		int h = Math.min(height - 20, 300);
		left = (width - w) / 2;
		right = left + w;
		top = (height - h) / 2;
		bottom = top + h;
		listRight = left + w * 11 / 20;
		listTop = top + 30;
		listBottom = bottom - 30;

		int by = bottom - 24, bw = (w - 12 - 4 * 4) / 5, bx = left + 6;
		addRenderableWidget(Button.builder(Component.literal("< Back"), b -> step(-1)).bounds(bx, by, bw, 18).build());
		playButton = addRenderableWidget(Button.builder(Component.literal(playLabel()), b -> {
			Simulation.setPlaying(!Simulation.playing());
			b.setMessage(Component.literal(playLabel()));
		}).bounds(bx + (bw + 4), by, bw, 18).build());
		addRenderableWidget(Button.builder(Component.literal("Forward >"), b -> step(1)).bounds(bx + 2 * (bw + 4), by, bw, 18).build());
		addRenderableWidget(Button.builder(Component.literal("Clear"), b -> {
			Simulation.clear();
			scroll = 0;
		}).bounds(bx + 3 * (bw + 4), by, bw, 18).build());
		addRenderableWidget(Button.builder(Component.literal("Realtime"), b -> {
			Simulation.setEnabled(false);
			onClose();
		}).bounds(bx + 4 * (bw + 4), by, bw, 18).build());
	}

	private static String playLabel() {
		return Simulation.playing() ? "Pause" : "Play";
	}

	private void step(int dir) {
		Simulation.setPlaying(false);
		if (dir > 0) Simulation.next();
		else Simulation.previous();
		playButton.setMessage(Component.literal(playLabel()));
	}

	private int visibleRows() {
		return Math.max(1, (listBottom - listTop) / ROW_H);
	}

	private void followCurrent() {
		int cur = Simulation.current();
		if (cur == shownCurrent) return;
		shownCurrent = cur;
		if (cur < scroll) scroll = cur;
		else if (cur >= scroll + visibleRows()) scroll = cur - visibleRows() + 1;
		clampScroll();
	}

	private void clampScroll() {
		scroll = Math.clamp(scroll, 0, Math.max(0, Simulation.steps().size() - visibleRows()));
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		super.extractBackground(g, mouseX, mouseY, a);
		g.fill(left - 1, top - 1, right + 1, bottom + 1, 0xFF3A414C);
		g.fill(left, top, right, bottom, 0xF0161A20);
		g.fill(left, top, right, top + 2, ACCENT);
		g.fill(left + 4, listTop - 2, listRight, listBottom + 1, 0xFF1F242B);
		g.fill(listRight + 4, listTop - 2, right - 4, listBottom + 1, 0xFF1F242B);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		super.extractRenderState(g, mouseX, mouseY, a);
		playButton.setMessage(Component.literal(playLabel()));
		followCurrent();
		List<Simulation.Step> steps = Simulation.steps();
		g.text(font, "Simulation: Event List", left + 6, top + 8, 0xFFFFFFFF, false);
		String count = steps.isEmpty() ? "No events" : (Simulation.current() + 1) + " / " + steps.size();
		g.text(font, count, right - 6 - font.width(count), top + 8, TEXT, false);
		g.text(font, "#", left + 8, listTop - 12 + 2, MUTED, false);
		g.text(font, "At device", left + 30, listTop - 12 + 2, MUTED, false);
		g.text(font, "Event", left + 100, listTop - 12 + 2, MUTED, false);

		if (steps.isEmpty()) {
			g.text(font, "Nothing captured yet. Close this,", left + 10, listTop + 6, MUTED, false);
			g.text(font, "then ping or browse from a device.", left + 10, listTop + 18, MUTED, false);
		}
		int rows = visibleRows();
		for (int i = 0; i < rows && scroll + i < steps.size(); i++) {
			int index = scroll + i;
			Simulation.Step s = steps.get(index);
			int y = listTop + i * ROW_H;
			boolean selected = index == Simulation.current();
			boolean hover = mouseX >= left + 4 && mouseX < listRight && mouseY >= y && mouseY < y + ROW_H;
			if (selected) g.fill(left + 4, y, listRight, y + ROW_H, 0xFF2E4A6B);
			else if (hover) g.fill(left + 4, y, listRight, y + ROW_H, 0xFF2A3038);
			if (index > 0 && steps.get(index - 1).flight() != s.flight()) g.fill(left + 4, y, listRight, y + 1, 0xFF3A414C);
			g.fill(left + 6, y + 3, left + 11, y + 8, 0xFF000000 | s.packet().color());
			g.text(font, String.valueOf(s.number()), left + 14, y + 2, MUTED, false);
			g.text(font, trim(s.event().device(), 64), left + 30, y + 2, TEXT, false);
			g.text(font, trim(s.event().title(), listRight - left - 104), left + 100, y + 2, s.event().drop() ? BAD : TEXT, false);
		}

		Simulation.Step cur = Simulation.currentStep();
		int dx = listRight + 8, dw = right - 8 - dx, y = listTop + 2;
		if (cur == null) return;
		g.fill(dx, y + 1, dx + 7, y + 8, 0xFF000000 | cur.packet().color());
		g.text(font, cur.packet().label().isEmpty() ? "Packet" : cur.packet().label(), dx + 11, y, 0xFFFFFFFF, false);
		y += 14;
		for (FormattedCharSequence line : font.split(Component.literal(cur.event().title()), dw)) {
			if (y > listBottom - 10) return;
			g.text(font, line, dx, y, cur.event().drop() ? BAD : TEXT, false);
			y += 10;
		}
		y += 4;
		for (String d : cur.event().details()) {
			List<FormattedCharSequence> wrapped = new ArrayList<>(font.split(Component.literal(d), dw - 6));
			for (int i = 0; i < wrapped.size(); i++) {
				if (y > listBottom - 10) return;
				if (i == 0) g.text(font, "-", dx, y, MUTED, false);
				g.text(font, wrapped.get(i), dx + 6, y, d.startsWith("Drop:") ? BAD : MUTED, false);
				y += 10;
			}
		}
	}

	private String trim(String s, int width) {
		if (font.width(s) <= width) return s;
		return font.plainSubstrByWidth(s, width - font.width("...")) + "...";
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		double mx = event.x(), my = event.y();
		if (mx < left + 4 || mx >= listRight || my < listTop || my >= listTop + visibleRows() * ROW_H) return false;
		int index = scroll + (int) ((my - listTop) / ROW_H);
		if (index >= Simulation.steps().size()) return false;
		Simulation.setPlaying(false);
		Simulation.select(index);
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (x < listRight) {
			scroll -= (int) Math.signum(scrollY) * 3;
			clampScroll();
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (SimulationKeys.next().matches(event)) {
			step(1);
			return true;
		}
		if (SimulationKeys.previous().matches(event)) {
			step(-1);
			return true;
		}
		if (SimulationKeys.list().matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
