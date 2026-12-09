package com.redstonetracer.client.screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.redstonetracer.client.screen.panel.AccessPointConfigPanel;
import com.redstonetracer.client.screen.panel.CloudConfigPanel;
import com.redstonetracer.client.screen.panel.DesktopPanel;
import com.redstonetracer.client.screen.panel.PcConfigPanel;
import com.redstonetracer.client.screen.panel.PhonePanel;
import com.redstonetracer.client.screen.panel.PrinterPanel;
import com.redstonetracer.client.screen.panel.Panel;
import com.redstonetracer.client.screen.panel.RouterConfigPanel;
import com.redstonetracer.client.screen.panel.ServicesPanel;
import com.redstonetracer.client.screen.panel.SwitchConfigPanel;
import com.redstonetracer.client.screen.panel.TerminalPanel;
import com.redstonetracer.network.AppPayloads;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class DeviceScreen extends Screen {
	private static final int TITLE_BAR = 14;
	private static final int TAB_BAR = 15;
	private static final int STATUS_BAR = 12;

	private static final int COLOR_FRAME = 0xFF1E1E1E;
	private static final int COLOR_TITLE_BAR = 0xFF3A3A3A;
	private static final int COLOR_BODY = 0xFF22262C;
	private static final int COLOR_TAB = 0xFF2C323A;
	private static final int COLOR_TAB_ACTIVE = 0xFF22262C;

	private static final Map<BlockPos, String> LAST_TAB = new HashMap<>();

	private record Tab(String name, Panel panel) {}

	private final BlockPos pos;
	private final String kind;
	private final List<Tab> tabs = new ArrayList<>();
	private final TerminalPanel terminal;
	private int active;
	private JsonObject state = new JsonObject();
	private String status = "";
	private boolean statusOk = true;
	private boolean requestedState = false;
	private String owner = "";
	private boolean locked, canLock;
	private String undoLabel = "", redoLabel = "";

	private int left, top, right, bottom;

	public DeviceScreen(BlockPos pos, String kind, String title, String prompt, TerminalSessions.Session session) {
		super(Component.literal(title));
		this.pos = pos.immutable();
		this.kind = kind;
		this.terminal = new TerminalPanel(pos, prompt, session);
		switch (kind) {
			case "pc", "laptop" -> {
				tabs.add(new Tab("Config", new PcConfigPanel()));
				tabs.add(new Tab("Desktop", new DesktopPanel(kind.equals("laptop"))));
				tabs.add(new Tab("Terminal", terminal));
			}
			case "server" -> {
				tabs.add(new Tab("Config", new PcConfigPanel()));
				tabs.add(new Tab("Desktop", new DesktopPanel(false)));
				tabs.add(new Tab("Services", new ServicesPanel()));
				tabs.add(new Tab("Terminal", terminal));
			}
			case "router" -> {
				tabs.add(new Tab("Config", new RouterConfigPanel()));
				tabs.add(new Tab("CLI", terminal));
			}
			case "printer" -> {
				tabs.add(new Tab("Config", new PcConfigPanel()));
				tabs.add(new Tab("Print Queue", new PrinterPanel()));
			}
			case "phone" -> {
				tabs.add(new Tab("Config", new PcConfigPanel()));
				tabs.add(new Tab("Phone", new PhonePanel()));
			}
			case "ap" -> tabs.add(new Tab("Config", new AccessPointConfigPanel()));
			case "cloud" -> tabs.add(new Tab("Config", new CloudConfigPanel()));
			default -> {
				tabs.add(new Tab("Config", new SwitchConfigPanel()));
				tabs.add(new Tab("CLI", terminal));
			}
		}
		String last = LAST_TAB.get(this.pos);
		String preferred = last != null ? last : kind.equals("router") ? "CLI" : kind.equals("switch") ? "CLI"
			: kind.equals("printer") ? "Print Queue" : kind.equals("phone") ? "Phone" : "Desktop";
		for (int i = 0; i < tabs.size(); i++) if (tabs.get(i).name().equals(preferred)) active = i;
	}

	public BlockPos getPos() { return pos; }

	public Font font() { return font; }

	public JsonObject state() { return state; }

	public String kind() { return kind; }

	public TerminalPanel terminal() { return terminal; }

	public <T extends GuiEventListener & Renderable & NarratableEntry> T add(T widget) {
		return addRenderableWidget(widget);
	}

	public void relayout() {
		rebuildWidgets();
	}

	public void selectTab(String name) {
		for (int i = 0; i < tabs.size(); i++) {
			if (tabs.get(i).name().equals(name)) {
				active = i;
				LAST_TAB.put(pos, name);
				tabs.get(i).panel().bind(this);
				tabs.get(i).panel().onShown();
				relayout();
				return;
			}
		}
	}

	public void focus(GuiEventListener widget) {
		setInitialFocus(widget);
	}

	public void setStatus(String message, boolean ok) {
		status = message;
		statusOk = ok;
	}

	public void request(String action, JsonObject args) {
		ClientPlayNetworking.send(new AppPayloads.Request(pos, action, args.toString()));
	}

	public void receiveResponse(String action, String json) {
		JsonObject reply;
		try {
			JsonElement e = JsonParser.parseString(json);
			reply = e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
		} catch (RuntimeException e) {
			return;
		}
		if (reply.has("state") && reply.get("state").isJsonObject()) state = reply.getAsJsonObject("state");
		if (reply.has("owner")) owner = reply.get("owner").getAsString();
		if (reply.has("locked")) locked = reply.get("locked").getAsBoolean();
		if (reply.has("canLock")) canLock = reply.get("canLock").getAsBoolean();
		if (reply.has("undo")) undoLabel = reply.get("undo").getAsString();
		if (reply.has("redo")) redoLabel = reply.get("redo").getAsString();
		boolean ok = !reply.has("ok") || reply.get("ok").getAsBoolean();
		String message = reply.has("message") ? reply.get("message").getAsString() : "";
		if (!message.isEmpty() || !ok) setStatus(message, ok);
		boolean restored = action.equals("device.undo") || action.equals("device.redo") || action.equals("device.changed");
		for (Tab tab : tabs) {
			try {
				if (restored) tab.panel().reloadFromState();
				tab.panel().onResponse(action, reply);
			} catch (RuntimeException e) {
				com.redstonetracer.RedstoneTracer.LOGGER.error("Device window failed to handle '{}'", action, e);
			}
		}
		if (restored && tabs.get(active).panel() != terminal) relayout();
	}

	public void receiveOutput(List<String> lines, boolean clear, String prompt) {
		terminal.receiveOutput(lines, clear, prompt);
	}

	@Override
	protected void init() {
		int panelWidth = Math.min(width - 16, 560);
		int panelHeight = Math.min(height - 16, 360);
		left = (width - panelWidth) / 2;
		top = (height - panelHeight) / 2;
		right = left + panelWidth;
		bottom = top + panelHeight;

		for (Tab tab : tabs) tab.panel().bind(this);
		int contentTop = top + TITLE_BAR + TAB_BAR;
		Panel panel = tabs.get(active).panel();
		panel.attach(this, left + 6, contentTop + 5, right - left - 12, bottom - STATUS_BAR - contentTop - 8);
		if (!requestedState) {
			requestedState = true;
			request("state", new JsonObject());
		}
	}

	@Override
	protected void setInitialFocus() {
		if (tabs.get(active).panel() == terminal && terminal.input() != null) setInitialFocus(terminal.input());
	}

	private int tabWidth(Tab tab) {
		return font.width(tab.name()) + 16;
	}

	private String lockLabel() {
		return locked ? "Unlock" : "Lock";
	}

	private int lockButtonLeft() {
		return canLock ? right - 6 - font.width(lockLabel()) - 8 : -1;
	}

	private int redoButtonLeft() {
		int edge = lockButtonLeft() >= 0 ? lockButtonLeft() - 4 : right - 4;
		return edge - font.width("Redo") - 8;
	}

	private int undoButtonLeft() {
		return redoButtonLeft() - 2 - font.width("Undo") - 8;
	}

	private boolean overTitleButton(double mx, double my, int x, String label) {
		return mx >= x && mx < x + font.width(label) + 8 && my >= top + 1 && my < top + TITLE_BAR - 1;
	}

	private void undoRedo(boolean undo) {
		if ((undo ? undoLabel : redoLabel).isEmpty()) return;
		request(undo ? "device.undo" : "device.redo", new JsonObject());
	}

	private void drawTitleButton(GuiGraphicsExtractor g, int x, String label, boolean enabled, int mouseX, int mouseY) {
		boolean hover = enabled && overTitleButton(mouseX, mouseY, x, label);
		g.fill(x, top + 1, x + font.width(label) + 8, top + TITLE_BAR - 1, !enabled ? 0xFF353A42 : hover ? 0xFF5A6474 : 0xFF4A505A);
		g.text(font, label, x + 4, top + 3, enabled ? 0xFFFFFFFF : 0xFF6C727C, false);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		int lx = lockButtonLeft();
		if (lx >= 0 && mx >= lx && mx < right - 4 && my >= top + 1 && my < top + TITLE_BAR - 1) {
			JsonObject args = new JsonObject();
			args.addProperty("locked", !locked);
			request("device.lock", args);
			return true;
		}
		if (overTitleButton(mx, my, undoButtonLeft(), "Undo")) {
			undoRedo(true);
			return true;
		}
		if (overTitleButton(mx, my, redoButtonLeft(), "Redo")) {
			undoRedo(false);
			return true;
		}
		int tabTop = top + TITLE_BAR;
		if (my >= tabTop && my < tabTop + TAB_BAR) {
			int tx = left + 4;
			for (Tab tab : tabs) {
				int tw = tabWidth(tab);
				if (mx >= tx && mx < tx + tw) {
					if (tabs.get(active) != tab) selectTab(tab.name());
					return true;
				}
				tx += tw + 2;
			}
		}
		if (super.mouseClicked(event, doubleClick)) return true;
		return tabs.get(active).panel().mouseClicked(mx, my, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (super.mouseScrolled(x, y, scrollX, scrollY)) return true;
		return tabs.get(active).panel().mouseScrolled(x, y, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (tabs.get(active).panel().keyPressed(event)) return true;
		if (tabs.get(active).panel() != terminal && event.hasControlDownWithQuirk()) {
			if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_Z) {
				undoRedo(!event.hasShiftDown());
				return true;
			}
			if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_Y) {
				undoRedo(false);
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		g.fill(left - 2, top - 2, right + 2, bottom + 2, COLOR_FRAME);
		g.fill(left, top, right, top + TITLE_BAR, COLOR_TITLE_BAR);
		String hostname = state.has("hostname") ? state.get("hostname").getAsString() : "";
		g.text(font, hostname.isEmpty() ? title.getString() : hostname, left + 6, top + 3, 0xFFFFFFFF, false);
		int lx = lockButtonLeft();
		int infoRight = right - 6;
		if (lx >= 0) {
			boolean hover = mouseX >= lx && mouseX < right - 4 && mouseY >= top + 1 && mouseY < top + TITLE_BAR - 1;
			g.fill(lx, top + 1, right - 4, top + TITLE_BAR - 1, hover ? 0xFF5A6474 : 0xFF4A505A);
			g.text(font, lockLabel(), lx + 4, top + 3, 0xFFFFFFFF, false);
			infoRight = lx - 6;
		}
		drawTitleButton(g, undoButtonLeft(), "Undo", !undoLabel.isEmpty(), mouseX, mouseY);
		drawTitleButton(g, redoButtonLeft(), "Redo", !redoLabel.isEmpty(), mouseX, mouseY);
		infoRight = undoButtonLeft() - 6;
		String info = locked ? "Locked" + (owner.isEmpty() ? "" : " by " + owner) : owner.isEmpty() ? "" : "Owner: " + owner;
		if (!info.isEmpty()) g.text(font, info, infoRight - font.width(info), top + 3, locked ? 0xFFFFC266 : 0xFFA8B0BC, false);
		g.fill(left, top + TITLE_BAR, right, bottom, COLOR_TAB);

		int tabTop = top + TITLE_BAR;
		int tx = left + 4;
		for (int i = 0; i < tabs.size(); i++) {
			Tab tab = tabs.get(i);
			int tw = tabWidth(tab);
			boolean selected = i == active;
			boolean hover = mouseX >= tx && mouseX < tx + tw && mouseY >= tabTop && mouseY < tabTop + TAB_BAR;
			g.fill(tx, tabTop + 2, tx + tw, tabTop + TAB_BAR, selected ? COLOR_TAB_ACTIVE : hover ? 0xFF363D47 : COLOR_TAB);
			if (selected) g.fill(tx, tabTop + 2, tx + tw, tabTop + 3, Panel.ACCENT);
			g.centeredText(font, tab.name(), tx + tw / 2, tabTop + 5, selected ? 0xFFFFFFFF : 0xFFB0B0B0);
			tx += tw + 2;
		}

		int contentTop = tabTop + TAB_BAR;
		g.fill(left, contentTop, right, bottom - STATUS_BAR, COLOR_BODY);
		tabs.get(active).panel().render(g, mouseX, mouseY);

		g.fill(left, bottom - STATUS_BAR, right, bottom, 0xFF181B20);
		String hint = !undoLabel.isEmpty() && overTitleButton(mouseX, mouseY, undoButtonLeft(), "Undo") ? "Undo: " + undoLabel
			: !redoLabel.isEmpty() && overTitleButton(mouseX, mouseY, redoButtonLeft(), "Redo") ? "Redo: " + redoLabel : "";
		if (!hint.isEmpty() || !status.isEmpty()) {
			String text = hint.isEmpty() ? status : hint + "   (Ctrl+Z / Ctrl+Y)";
			int max = right - left - 12;
			if (font.width(text) > max) text = font.plainSubstrByWidth(text, max - font.width("…")) + "…";
			g.text(font, text, left + 6, bottom - STATUS_BAR + 2, !hint.isEmpty() ? 0xFFD8DCE4 : statusOk ? 0xFFB8E0B8 : Panel.BAD, false);
		}

		super.extractRenderState(g, mouseX, mouseY, a);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
