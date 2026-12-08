package com.redstonetracer.client.sim;

import com.redstonetracer.net.PacketTrace;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public final class SimulationHud {
	private static final int WIDTH = 240;
	private static final int TEXT = 0xFFE0E0E0;
	private static final int MUTED = 0xFF9AA3AE;
	private static final int BAD = 0xFFFF6B6B;
	private static final int ACCENT = 0xFF4DA6FF;

	private SimulationHud() {}

	public static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (!Simulation.enabled() || mc.gui.screen() instanceof SimulationScreen) return;
		Font font = mc.font;
		int x = 4, y = 4, w = Math.min(WIDTH, mc.getWindow().getGuiScaledWidth() / 2);
		List<Simulation.Step> steps = Simulation.steps();
		Simulation.Step step = Simulation.currentStep();

		String keys = key(SimulationKeys.previous()) + "/" + key(SimulationKeys.next()) + " step  "
			+ key(SimulationKeys.list()) + " list  " + key(SimulationKeys.toggle()) + " exit";
		int lines = 2;
		List<FormattedCharSequence> title = List.of();
		List<FormattedCharSequence> details = List.of();
		if (step != null) {
			title = font.split(Component.literal(step.event().title()), w - 12);
			details = new java.util.ArrayList<>();
			for (String d : step.event().details()) details.addAll(font.split(Component.literal(d), w - 16));
			if (details.size() > 9) details = details.subList(0, 9);
			lines += 1 + title.size() + details.size();
		} else {
			lines += 2;
		}
		int h = 6 + lines * 10;
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xC03A414C);
		g.fill(x, y, x + w, y + h, 0xC0161A20);
		g.fill(x, y, x + w, y + 2, ACCENT);

		int ty = y + 5;
		String head = "SIMULATION" + (Simulation.playing() ? "  > playing" : "");
		g.text(font, head, x + 5, ty, ACCENT, false);
		String count = steps.isEmpty() ? "no events" : (Simulation.current() + 1) + " / " + steps.size();
		g.text(font, count, x + w - 5 - font.width(count), ty, TEXT, false);
		ty += 10;
		g.text(font, keys, x + 5, ty, MUTED, false);
		ty += 10;

		if (step == null) {
			g.text(font, "Run a ping or open a web page:", x + 5, ty, TEXT, false);
			g.text(font, "its packets will wait here.", x + 5, ty + 10, TEXT, false);
			return;
		}
		PacketTrace.Flight packet = step.packet();
		g.fill(x + 5, ty + 1, x + 12, ty + 8, 0xFF000000 | packet.color());
		g.text(font, packet.label().isEmpty() ? "Packet" : packet.label(), x + 16, ty, TEXT, false);
		ty += 10;
		int color = step.event().drop() ? BAD : 0xFFFFFFFF;
		for (FormattedCharSequence line : title) {
			g.text(font, line, x + 5, ty, color, false);
			ty += 10;
		}
		for (FormattedCharSequence line : details) {
			g.text(font, line, x + 9, ty, MUTED, false);
			ty += 10;
		}
	}

	private static String key(KeyMapping mapping) {
		return mapping.getTranslatedKeyMessage().getString();
	}
}
