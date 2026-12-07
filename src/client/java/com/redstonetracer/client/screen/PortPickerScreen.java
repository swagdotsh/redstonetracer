package com.redstonetracer.client.screen;

import com.redstonetracer.network.CablePayloads;
import com.redstonetracer.network.CablePayloads.PortInfo;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

public class PortPickerScreen extends Screen {
	private static final int BUTTON_W = 66;
	private static final int BUTTON_H = 20;
	private static final int GAP = 4;

	private final CablePayloads.OpenPicker picker;
	private final List<Button> portButtons = new ArrayList<>();
	private int gridTop;
	private int gridBottom;

	public PortPickerScreen(CablePayloads.OpenPicker picker) {
		super(Component.literal(picker.title()));
		this.picker = picker;
	}

	@Override
	protected void init() {
		portButtons.clear();
		List<PortInfo> ports = picker.ports();
		int cols = Math.max(1, Math.min(ports.size() <= 4 ? ports.size() : 6, (width - 20) / (BUTTON_W + GAP)));
		int rows = (ports.size() + cols - 1) / cols;
		int gridW = cols * (BUTTON_W + GAP) - GAP;
		int left = (width - gridW) / 2;
		gridTop = Math.max(44, (height - rows * (BUTTON_H + GAP) - 70) / 2);
		for (int i = 0; i < ports.size(); i++) {
			PortInfo p = ports.get(i);
			int bx = left + (i % cols) * (BUTTON_W + GAP);
			int by = gridTop + (i / cols) * (BUTTON_H + GAP);
			boolean warn = p.usable() && p.note().startsWith("link will stay down");
			Component label = Component.literal(p.name()).withStyle(warn ? ChatFormatting.GOLD : ChatFormatting.WHITE);
			Button b = Button.builder(label, btn -> choose(p.port())).bounds(bx, by, BUTTON_W, BUTTON_H).build();
			b.active = p.usable();
			b.setTooltip(Tooltip.create(Component.literal(p.detail() + (p.note().isEmpty() ? "" : "\n" + p.note()))));
			portButtons.add(addRenderableWidget(b));
		}
		gridBottom = gridTop + rows * (BUTTON_H + GAP);
		int by = gridBottom + 26;
		addRenderableWidget(Button.builder(Component.literal("Pick for me"), b -> choose(CablePayloads.AUTO_PORT))
			.bounds(width / 2 - 104, by, 100, 20).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose()).bounds(width / 2 + 4, by, 100, 20).build());
	}

	private void choose(int port) {
		ClientPlayNetworking.send(new CablePayloads.Choose(picker.pos(), port));
		onClose();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		super.extractRenderState(g, mouseX, mouseY, a);
		g.centeredText(font, title, width / 2, gridTop - 30, 0xFFFFFFFF);
		g.centeredText(font, picker.subtitle(), width / 2, gridTop - 18, 0xFFA0A8B4);
		for (int i = 0; i < portButtons.size(); i++) {
			Button b = portButtons.get(i);
			if (mouseX < b.getX() || mouseX >= b.getX() + b.getWidth() || mouseY < b.getY() || mouseY >= b.getY() + b.getHeight()) continue;
			PortInfo p = picker.ports().get(i);
			int color = !p.usable() ? 0xFFFF6B6B : p.note().startsWith("link will stay down") ? 0xFFE0A040 : 0xFF8FD18F;
			String line = p.name() + " - " + p.detail() + (p.note().isEmpty() ? "" : " - " + p.note());
			g.centeredText(font, font.plainSubstrByWidth(line, width - 20), width / 2, gridBottom + 8, color);
			return;
		}
		g.centeredText(font, "Grey: taken or the cable doesn't fit.  Gold: plugs in, but the link stays down.", width / 2, gridBottom + 8, 0xFF8A919B);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
