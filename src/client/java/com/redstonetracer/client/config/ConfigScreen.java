package com.redstonetracer.client.config;

import com.redstonetracer.RedstoneTracer;
import com.redstonetracer.client.guide.GuideScreen;
import com.redstonetracer.client.guide.Guides;
import com.redstonetracer.client.screen.TerminalSessions;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.jspecify.annotations.Nullable;

public class ConfigScreen extends Screen {
	private static final String[] TABS = {"General", "Terminal", "Animations", "Guides", "About"};
	private static final int PANEL_W = 340;
	private static final int TAB_H = 18;
	private static final int ROW_H = 34;
	private static final int SWITCH_W = 26;
	private static final int SWITCH_H = 12;
	private static final int SELECT_W = 104;

	private static int activeTab = 0;

	private final @Nullable Screen parent;
	private int left, top, right, bottom;
	private final List<Row> rows = new ArrayList<>();

	private sealed interface Row permits Toggle, Choice {
		String label();
		String description();
	}

	private record Toggle(String label, String description, BooleanSupplier get, Consumer<Boolean> set) implements Row {}

	private record Choice(String label, String description, String[] options, IntSupplier get, IntConsumer set) implements Row {}

	public ConfigScreen(@Nullable Screen parent) {
		super(Component.literal("Redstone Tracer Settings"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		int w = Math.min(width - 20, PANEL_W);
		left = (width - w) / 2;
		right = left + w;
		top = 34;
		bottom = Math.min(height - 32, top + TAB_H + 6 * ROW_H + 10);
		rows.clear();
		switch (activeTab) {
			case 0 -> {
				rows.add(new Toggle("Packet animations", "Show packets running along the cables.",
					ClientConfig::packetAnimations, ClientConfig::setPacketAnimations));
				rows.add(new Toggle("Choose cable ports", "Ask which port a cable goes in (off: pick one for me).",
					ClientConfig::askCablePort, ClientConfig::setAskCablePort));
				rows.add(new Toggle("Show Wi-Fi range", "Outline an access point's range when you look at it.",
					ClientConfig::showWifiRange, ClientConfig::setShowWifiRange));
				rows.add(new Toggle("Keep terminal when closed", "Keep a terminal's text, history and CLI mode.",
					ClientConfig::keepTerminalSession, v -> {
						ClientConfig.setKeepTerminalSession(v);
						TerminalSessions.onSettingChanged();
					}));
			}
			case 1 -> {
				rows.add(new Toggle("Keep terminal when closed", "Off: every terminal starts fresh.",
					ClientConfig::keepTerminalSession, v -> {
						ClientConfig.setKeepTerminalSession(v);
						TerminalSessions.onSettingChanged();
					}));
				rows.add(new Choice("Colour theme", "Colours of the terminal window.", ClientConfig.THEME_NAMES,
					ClientConfig::terminalTheme, ClientConfig::setTerminalTheme));
				rows.add(new Toggle("Monospaced font", "Unifont, so IOS tables and '^' markers line up.",
					ClientConfig::monospaceFont, ClientConfig::setMonospaceFont));
			}
			case 2 -> {
				rows.add(new Toggle("Packet animations", "Coloured dots along the cables when devices talk.",
					ClientConfig::packetAnimations, ClientConfig::setPacketAnimations));
				rows.add(new Choice("Speed", "How fast packets travel.", new String[] {"Slow", "Normal", "Fast"},
					ClientConfig::animationSpeed, ClientConfig::setAnimationSpeed));
				rows.add(new Toggle("Trails", "A short fading trail behind each packet.",
					ClientConfig::particleTrails, ClientConfig::setParticleTrails));
				rows.add(new Toggle("Dropped packet puff", "Dropped packets end in a red puff.",
					ClientConfig::failureBursts, ClientConfig::setFailureBursts));
				rows.add(new Toggle("Simulation mode", "Packets wait at each device. Step with , and . (also key K).",
					ClientConfig::simulationMode, com.redstonetracer.client.sim.Simulation::setEnabled));
			}
			case 3 -> {
				int bw = (right - left - 30) / 2;
				int i = 0;
				for (Guides.Guide guide : Guides.ALL) {
					int bx = left + 10 + (i % 2) * (bw + 10);
					int by = top + TAB_H + 10 + (i / 2) * 22;
					if (by + 20 > bottom - 4) break;
					String id = guide.id();
					addRenderableWidget(Button.builder(Component.literal(guide.title()),
						b -> minecraft.gui.setScreen(new GuideScreen(this, id))).bounds(bx, by, bw, 20).build());
					i++;
				}
			}
			default -> {
			}
		}
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
			.bounds(width / 2 - 100, bottom + 6, 200, 20).build());
	}

	private int tabWidth() {
		return (right - left) / TABS.length;
	}

	private int rowTop(int i) {
		return top + TAB_H + 6 + i * ROW_H;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		super.extractBackground(g, mouseX, mouseY, a);
		int tw = tabWidth();
		for (int i = 0; i < TABS.length; i++) {
			int tx = left + i * tw;
			int tr = i == TABS.length - 1 ? right : tx + tw;
			boolean active = i == activeTab;
			boolean hover = !active && mouseX >= tx && mouseX < tr && mouseY >= top && mouseY < top + TAB_H;
			g.fill(tx, top, tr - 1, top + TAB_H, active ? 0xE0283240 : hover ? 0xC0222A34 : 0xA0161A20);
			if (active) g.fill(tx, top, tr - 1, top + 2, 0xFF4DA6FF);
			g.centeredText(font, TABS[i], (tx + tr) / 2, top + 5, active ? 0xFFFFFFFF : 0xFFA8B0BC);
		}
		g.fill(left, top + TAB_H, right, bottom, 0xE0283240);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		super.extractRenderState(g, mouseX, mouseY, a);
		g.centeredText(font, title, width / 2, 12, 0xFFFFFFFF);

		for (int i = 0; i < rows.size(); i++) {
			Row row = rows.get(i);
			int ry = rowTop(i);
			if (i > 0) g.fill(left + 8, ry - 3, right - 8, ry - 2, 0x40FFFFFF);
			g.text(font, row.label(), left + 10, ry + 4, 0xFFFFFFFF, false);
			g.text(font, row.description(), left + 10, ry + 16, 0xFF9AA4B0, false);
			switch (row) {
				case Toggle t -> drawSwitch(g, right - 10 - SWITCH_W, ry + 8, t.get().getAsBoolean(), mouseX, mouseY);
				case Choice c -> drawChoice(g, right - 10 - SELECT_W, ry + 6, c, mouseX, mouseY);
			}
		}

		if (activeTab == 3) {
			g.centeredText(font, "Pick a topic to open it.", width / 2, bottom - 12, 0xFF9AA4B0);
		} else if (activeTab == 4) {
			drawAbout(g);
		}
	}

	private void drawSwitch(GuiGraphicsExtractor g, int x, int y, boolean on, int mouseX, int mouseY) {
		boolean hover = mouseX >= x && mouseX < x + SWITCH_W && mouseY >= y && mouseY < y + SWITCH_H;
		int track = on ? (hover ? 0xFF5CBF66 : 0xFF3FA34D) : (hover ? 0xFF5A616B : 0xFF464C55);
		g.fill(x + 1, y, x + SWITCH_W - 1, y + SWITCH_H, track);
		g.fill(x, y + 1, x + SWITCH_W, y + SWITCH_H - 1, track);
		int knob = on ? x + SWITCH_W - SWITCH_H : x;
		g.fill(knob + 2, y + 2, knob + SWITCH_H - 2, y + SWITCH_H - 2, 0xFFF2F4F7);
		g.text(font, on ? "ON" : "OFF", x - (on ? 16 : 20), y + 2, on ? 0xFF7EE08A : 0xFF8A919B, false);
	}

	private void drawChoice(GuiGraphicsExtractor g, int x, int y, Choice c, int mouseX, int mouseY) {
		boolean hover = mouseX >= x && mouseX < x + SELECT_W && mouseY >= y && mouseY < y + 16;
		g.fill(x, y, x + SELECT_W, y + 16, hover ? 0xFF3A4452 : 0xFF2E3642);
		g.outline(x, y, SELECT_W, 16, 0xFF4DA6FF);
		g.text(font, "<", x + 5, y + 4, 0xFFA8B0BC, false);
		g.text(font, ">", x + SELECT_W - 10, y + 4, 0xFFA8B0BC, false);
		g.centeredText(font, c.options()[c.get().getAsInt()], x + SELECT_W / 2, y + 4, 0xFFFFFFFF);
	}

	private void drawAbout(GuiGraphicsExtractor g) {
		String version = FabricLoader.getInstance().getModContainer(RedstoneTracer.MOD_ID)
			.map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
		int y = top + TAB_H + 14;
		String[] lines = {
			"§lRedstone Tracer§r  v" + version,
			"",
			"Place PCs, laptops, printers, IP phones, switches,",
			"routers, servers, access points and the Internet,",
			"cable them up and configure them with IOS and bash.",
			"",
			"§7Open source. Packet colours:",
		};
		for (String line : lines) {
			g.centeredText(font, line, width / 2, y, 0xFFE0E4EA);
			y += 11;
		}
		String[][] legend = {{"ICMP", "FFE14D"}, {"DHCP", "55E07A"}, {"DNS", "C07CFF"}, {"HTTP", "4DA6FF"},
			{"Mail", "FF9A3D"}, {"FTP", "3DE0D8"}, {"VoIP", "FF6FB5"}, {"Print", "B8C4D6"}};
		int lx = width / 2 - 150;
		for (int i = 0; i < legend.length; i++) {
			int cx = lx + (i % 4) * 78;
			int cy = y + 4 + (i / 4) * 14;
			int color = 0xFF000000 | Integer.parseInt(legend[i][1], 16);
			g.fill(cx, cy + 1, cx + 7, cy + 8, color);
			g.text(font, legend[i][0], cx + 11, cy, 0xFFD0D4DA, false);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		if (my >= top && my < top + TAB_H && mx >= left && mx < right) {
			int tab = Math.min(TABS.length - 1, (int) ((mx - left) / tabWidth()));
			if (tab != activeTab) {
				activeTab = tab;
				click();
				rebuildWidgets();
			}
			return true;
		}
		for (int i = 0; i < rows.size(); i++) {
			int ry = rowTop(i);
			if (my < ry || my >= ry + ROW_H - 4 || mx < left || mx >= right) continue;
			switch (rows.get(i)) {
				case Toggle t -> t.set().accept(!t.get().getAsBoolean());
				case Choice c -> {
					int sx = right - 10 - SELECT_W;
					int step = mx >= sx && mx < sx + SELECT_W / 2 ? -1 : 1;
					int n = c.options().length;
					c.set().accept(Math.floorMod(c.get().getAsInt() + step, n));
				}
			}
			click();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	private void click() {
		minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}
}
