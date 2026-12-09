package com.redstonetracer.client.screen.panel;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.redstonetracer.client.screen.DeviceScreen;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

public abstract class Panel {
	public static final int ROW = 20;
	public static final int FIELD_H = 16;
	public static final int TEXT = 0xFFE0E0E0;
	public static final int MUTED = 0xFF9A9A9A;
	public static final int ACCENT = 0xFF6FB6FF;
	public static final int GOOD = 0xFF6FCF6F;
	public static final int BAD = 0xFFFF6B6B;
	public static final int BOX = 0xFF1A1E24;
	public static final int BOX_BORDER = 0xFF3A414C;
	public static final int SELECTED = 0xFF2F4F7F;

	protected DeviceScreen screen;
	protected Font font;
	protected int x, y, w, h;
	protected final Map<String, String> values = new HashMap<>();

	public void bind(DeviceScreen screen) {
		this.screen = screen;
		this.font = screen.font();
	}

	public final void attach(DeviceScreen screen, int x, int y, int w, int h) {
		this.screen = screen;
		this.font = screen.font();
		this.x = x;
		this.y = y;
		this.w = w;
		this.h = h;
		init();
	}

	protected abstract void init();

	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {}

	public boolean mouseClicked(double mx, double my, boolean doubleClick) { return false; }

	public boolean mouseScrolled(double mx, double my, double amount) { return false; }

	public boolean keyPressed(KeyEvent event) { return false; }

	public void onResponse(String action, JsonObject reply) {}

	public void onShown() {}

	public void reloadFromState() {}

	protected void startupButtons(int px, int py, int pw, int ph) {
		int by = py + ph - FIELD_H;
		button("Save", px + pw - 112, by, 54, b -> request("config.save"));
		button("Erase", px + pw - 54, by, 54, b -> request("config.erase"));
	}

	protected void startupStatus(GuiGraphicsExtractor g, int px, int py, int pw, int ph) {
		JsonObject s = state().has("startup") && state().get("startup").isJsonObject() ? state().getAsJsonObject("startup") : new JsonObject();
		boolean exists = s.has("exists") && s.get("exists").getAsBoolean();
		boolean modified = s.has("modified") && s.get("modified").getAsBoolean();
		String text = !exists ? "Startup config: none saved. A reload starts this device blank."
			: modified ? "Startup config: unsaved changes. Save keeps them after a reload." : "Startup config: saved";
		label(g, text, px, py + ph - FIELD_H + 4, !exists || modified ? 0xFFFFC266 : GOOD);
	}

	protected JsonObject state() { return screen.state(); }

	protected void request(String action, JsonObject args) { screen.request(action, args); }

	protected void request(String action) { screen.request(action, new JsonObject()); }

	protected void relayout() { screen.relayout(); }

	protected String value(String key) { return values.getOrDefault(key, ""); }

	protected void set(String key, String value) { values.put(key, value); }

	protected Button button(String label, int bx, int by, int bw, Button.OnPress onPress) {
		return screen.add(Button.builder(Component.literal(label), onPress).bounds(bx, by, bw, FIELD_H).build());
	}

	protected EditBox field(String key, int fx, int fy, int fw, String hint) {
		EditBox box = new EditBox(font, fx, fy, fw, FIELD_H, Component.literal(hint));
		box.setMaxLength(256);
		box.setValue(value(key));
		box.setResponder(v -> values.put(key, v));
		if (!hint.isEmpty()) box.setHint(Component.literal(hint).withColor(0xFF707070));
		return screen.add(box);
	}

	protected EditBox passwordField(String key, int fx, int fy, int fw, String hint) {
		EditBox box = field(key, fx, fy, fw, hint);
		box.addFormatter((text, offset) -> FormattedCharSequence.forward("*".repeat(text.length()), Style.EMPTY));
		return box;
	}

	protected MultiLineEditBox textArea(String key, int ax, int ay, int aw, int ah, int limit, String placeholder) {
		MultiLineEditBox box = MultiLineEditBox.builder().setX(ax).setY(ay)
			.setPlaceholder(Component.literal(placeholder).withColor(0xFF707070))
			.build(font, aw, ah, Component.literal(placeholder));
		box.setCharacterLimit(limit);
		box.setValue(value(key));
		box.setValueListener(v -> values.put(key, v));
		return screen.add(box);
	}

	protected void label(GuiGraphicsExtractor g, String text, int lx, int ly, int color) {
		g.text(font, text, lx, ly, color, false);
	}

	protected void rowLabel(GuiGraphicsExtractor g, String text, int lx, int rowY) {
		g.text(font, text, lx, rowY + (FIELD_H - font.lineHeight) / 2 + 1, MUTED, false);
	}

	protected void box(GuiGraphicsExtractor g, int bx, int by, int bw, int bh) {
		g.fill(bx, by, bx + bw, by + bh, BOX_BORDER);
		g.fill(bx + 1, by + 1, bx + bw - 1, by + bh - 1, BOX);
	}

	protected String trim(String text, int width) {
		if (font.width(text) <= width) return text;
		return font.plainSubstrByWidth(text, width - font.width("…")) + "…";
	}

	protected static String str(JsonObject o, String key) {
		JsonElement e = o == null ? null : o.get(key);
		return e == null || e.isJsonNull() ? "" : e.getAsString();
	}

	protected static boolean bool(JsonObject o, String key) {
		JsonElement e = o == null ? null : o.get(key);
		return e != null && !e.isJsonNull() && e.getAsBoolean();
	}

	protected static JsonObject obj(JsonObject o, String key) {
		JsonElement e = o == null ? null : o.get(key);
		return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
	}

	protected static JsonArray arr(JsonObject o, String key) {
		JsonElement e = o == null ? null : o.get(key);
		return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
	}

	protected static JsonObject args(String... keyValues) {
		JsonObject o = new JsonObject();
		for (int i = 0; i + 1 < keyValues.length; i += 2) o.addProperty(keyValues[i], keyValues[i + 1]);
		return o;
	}

	protected static void each(JsonObject map, Consumer<Map.Entry<String, JsonElement>> action) {
		map.entrySet().forEach(action);
	}
}
