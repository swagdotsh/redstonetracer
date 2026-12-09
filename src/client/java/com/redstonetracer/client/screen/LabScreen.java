package com.redstonetracer.client.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.redstonetracer.lab.LabGoal;
import com.redstonetracer.network.AppPayloads;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public class LabScreen extends Screen {
	private static final int ROW_H = 22;
	private static final int TEXT = 0xFFE0E0E0;
	private static final int MUTED = 0xFF9A9A9A;
	private static final int GOOD = 0xFF6FCF6F;
	private static final int BAD = 0xFFFF6B6B;
	private static final int BOX = 0xFF1A1E24;
	private static final int BORDER = 0xFF3A414C;

	private final BlockPos pos;
	private JsonObject state;
	private boolean canEdit;
	private String message = "";
	private boolean messageOk = true;
	private int scroll;

	private int left, top, right, bottom, listTop, listBottom;
	private EditBox titleBox, notesBox, deviceBox, targetBox, expectBox, pointsBox;
	private Button typeButton, checkButton, autoButton, hintsButton, undoButton, redoButton;
	private LabGoal.Type type = LabGoal.Type.PING;
	private String sentTitle = "", sentNotes = "";

	public LabScreen(BlockPos pos, String json) {
		super(Component.literal("Lab"));
		this.pos = pos;
		this.state = parse(json);
		this.canEdit = bool(state, "canEdit");
		this.sentTitle = str(state, "title");
		this.sentNotes = str(state, "notes");
	}

	public BlockPos getPos() { return pos; }

	private static JsonObject parse(String json) {
		try {
			JsonElement e = JsonParser.parseString(json);
			return e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
		} catch (RuntimeException e) {
			return new JsonObject();
		}
	}

	private static String str(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() ? "" : e.getAsString();
	}

	private static boolean bool(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e != null && !e.isJsonNull() && e.getAsBoolean();
	}

	private static int num(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() ? 0 : e.getAsInt();
	}

	private JsonArray goals() {
		JsonElement e = state.get("goals");
		return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
	}

	private void request(String action, JsonObject args) {
		ClientPlayNetworking.send(new AppPayloads.Request(pos, action, args.toString()));
	}

	public void receive(String action, String json) {
		JsonObject reply = parse(json);
		state = reply;
		message = str(reply, "message");
		messageOk = bool(reply, "ok");
		if (action.equals("lab.add") && messageOk) {
			targetBox.setValue("");
			expectBox.setValue("");
		}
		if ((action.equals("lab.import") || action.equals("lab.undo") || action.equals("lab.redo")) && messageOk) {
			titleBox.setValue(str(state, "title"));
			notesBox.setValue(str(state, "notes"));
			sentTitle = str(state, "title");
			sentNotes = str(state, "notes");
		}
		updateOptionButtons();
		clampScroll();
	}

	private void updateOptionButtons() {
		if (undoButton != null) {
			String undo = str(state, "undo"), redo = str(state, "redo");
			undoButton.active = !undo.isEmpty();
			redoButton.active = !redo.isEmpty();
			undoButton.setTooltip(undo.isEmpty() ? null : Tooltip.create(Component.literal("Undo: " + undo + "  (Ctrl+Z)")));
			redoButton.setTooltip(redo.isEmpty() ? null : Tooltip.create(Component.literal("Redo: " + redo + "  (Ctrl+Y)")));
		}
		boolean auto = !state.has("autoCheck") || bool(state, "autoCheck");
		if (checkButton != null) checkButton.setMessage(Component.literal(auto ? "Check now" : "Submit"));
		if (autoButton != null) autoButton.setMessage(Component.literal("Auto: " + (auto ? "On" : "Off")));
		if (hintsButton != null) hintsButton.setMessage(Component.literal("Hints: " + (!state.has("showHints") || bool(state, "showHints") ? "On" : "Off")));
	}

	private void undoRedo(boolean undo) {
		if (!canEdit || str(state, undo ? "undo" : "redo").isEmpty()) return;
		sendMeta();
		request(undo ? "lab.undo" : "lab.redo", new JsonObject());
	}

	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		if (canEdit && !(getFocused() instanceof EditBox) && event.hasControlDownWithQuirk()) {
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

	private void toggleOption(String key) {
		JsonObject a = new JsonObject();
		a.addProperty(key, state.has(key) && !bool(state, key));
		request("lab.options", a);
	}

	@Override
	protected void init() {
		int w = Math.min(width - 20, 480);
		int h = Math.min(height - 40, 320);
		left = (width - w) / 2;
		right = left + w;
		top = Math.max(10, (height - h) / 2);
		bottom = top + h;

		titleBox = new EditBox(font, left + 6, top + 6, w - 110, 16, Component.literal("Lab title"));
		titleBox.setMaxLength(48);
		titleBox.setValue(str(state, "title"));
		titleBox.setHint(Component.literal("Lab title").withColor(0xFF707070));
		notesBox = new EditBox(font, left + 6, top + 26, canEdit ? w - 12 - 80 : w - 12, 16, Component.literal("Instructions"));
		notesBox.setMaxLength(400);
		notesBox.setValue(str(state, "notes"));
		notesBox.setHint(Component.literal("Instructions for students (optional)").withColor(0xFF707070));
		listTop = top + 48;
		if (canEdit) {
			addRenderableWidget(titleBox);
			addRenderableWidget(notesBox);
			undoButton = addRenderableWidget(Button.builder(Component.literal("Undo"), b -> undoRedo(true)).bounds(right - 82, top + 26, 37, 16).build());
			redoButton = addRenderableWidget(Button.builder(Component.literal("Redo"), b -> undoRedo(false)).bounds(right - 43, top + 26, 37, 16).build());
		} else {
			listTop = top + 26 + Math.min(3, Math.max(1, font.split(Component.literal(str(state, "notes")), w - 12).size())) * 10
				+ (str(state, "notes").isEmpty() ? -10 : 2);
		}

		int buttonsY = bottom - 22;
		int editY = buttonsY - 22;
		listBottom = (canEdit ? editY : buttonsY) - 14;

		if (canEdit) {
			int x = left + 6;
			typeButton = addRenderableWidget(Button.builder(Component.literal(type.title), b -> cycleType()).bounds(x, editY, 100, 16).build());
			typeButton.setTooltip(Tooltip.create(Component.literal("Click to change what this goal checks")));
			x += 104;
			int remaining = right - 6 - 44 - x - 30;
			deviceBox = new EditBox(font, x, editY, remaining / 4, 16, Component.literal("Device"));
			deviceBox.setMaxLength(32);
			x += remaining / 4 + 4;
			targetBox = new EditBox(font, x, editY, remaining * 3 / 8 - 4, 16, Component.literal("Target"));
			targetBox.setMaxLength(128);
			x += remaining * 3 / 8;
			expectBox = new EditBox(font, x, editY, remaining * 3 / 8 - 4, 16, Component.literal("Expect"));
			expectBox.setMaxLength(128);
			x += remaining * 3 / 8;
			pointsBox = new EditBox(font, x, editY, 26, 16, Component.literal("Points"));
			pointsBox.setMaxLength(3);
			pointsBox.setHint(Component.literal("pts").withColor(0xFF707070));
			pointsBox.setTooltip(Tooltip.create(Component.literal("Points for this goal (blank: 1)")));
			addRenderableWidget(deviceBox);
			addRenderableWidget(targetBox);
			addRenderableWidget(expectBox);
			addRenderableWidget(pointsBox);
			addRenderableWidget(Button.builder(Component.literal("Add"), b -> addGoal()).bounds(right - 46, editY, 40, 16).build());
			updateHints();
		}

		int bw = canEdit ? (right - left - 12 - 20) / 6 : (right - left - 12 - 4) / 2;
		int bx = left + 6;
		checkButton = addRenderableWidget(Button.builder(Component.literal("Check now"), b -> request("lab.check", new JsonObject()))
			.bounds(bx, buttonsY, bw, 18).build());
		bx += bw + 4;
		if (canEdit) {
			autoButton = addRenderableWidget(Button.builder(Component.literal("Auto"), b -> toggleOption("autoCheck")).bounds(bx, buttonsY, bw, 18).build());
			autoButton.setTooltip(Tooltip.create(Component.literal("On: goals are checked every 5 seconds. Off: only when a student presses Submit.")));
			bx += bw + 4;
			hintsButton = addRenderableWidget(Button.builder(Component.literal("Hints"), b -> toggleOption("showHints")).bounds(bx, buttonsY, bw, 18).build());
			hintsButton.setTooltip(Tooltip.create(Component.literal("On: students see why a goal fails. Off: only done / not done.")));
			bx += bw + 4;
		}
		if (canEdit) {
			Button copy = addRenderableWidget(Button.builder(Component.literal("Copy lab"), b -> copyLab()).bounds(bx, buttonsY, bw, 18).build());
			copy.setTooltip(Tooltip.create(Component.literal("Copy this lab to the clipboard, to paste on another board or world")));
			bx += bw + 4;
			Button paste = addRenderableWidget(Button.builder(Component.literal("Paste lab"), b -> pasteLab()).bounds(bx, buttonsY, bw, 18).build());
			paste.setTooltip(Tooltip.create(Component.literal("Replace this lab with one from the clipboard")));
			bx += bw + 4;
		}
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(bx, buttonsY, bw, 18).build());
		updateOptionButtons();
		clampScroll();
	}

	private void cycleType() {
		LabGoal.Type[] all = LabGoal.Type.values();
		type = all[(type.ordinal() + 1) % all.length];
		typeButton.setMessage(Component.literal(type.title));
		updateHints();
	}

	private void updateHints() {
		deviceBox.setHint(Component.literal(type.deviceHint).withColor(0xFF707070));
		targetBox.setHint(Component.literal(type.targetHint).withColor(0xFF707070));
		LabGoal sample = new LabGoal(type, "", "", "", "");
		targetBox.visible = sample.hasTarget();
		expectBox.visible = sample.hasExpect();
		expectBox.setHint(Component.literal(type == LabGoal.Type.VLAN ? "Name (optional)" : "Text it shows").withColor(0xFF707070));
	}

	private void addGoal() {
		JsonObject a = new JsonObject();
		a.addProperty("type", type.name());
		a.addProperty("device", deviceBox.getValue());
		LabGoal sample = new LabGoal(type, "", "", "", "");
		a.addProperty("target", sample.hasTarget() ? targetBox.getValue() : "");
		a.addProperty("expect", sample.hasExpect() ? expectBox.getValue() : "");
		a.addProperty("points", pointsBox.getValue().isBlank() ? "1" : pointsBox.getValue());
		request("lab.add", a);
	}

	private void copyLab() {
		JsonObject lab = new JsonObject();
		lab.addProperty("title", titleBox.getValue());
		lab.addProperty("notes", notesBox.getValue());
		JsonArray list = new JsonArray();
		for (JsonElement e : goals()) {
			JsonObject g = e.getAsJsonObject(), out = new JsonObject();
			for (String key : List.of("type", "device", "target", "expect", "label")) out.addProperty(key, str(g, key));
			out.addProperty("points", Math.max(1, num(g, "points")));
			list.add(out);
		}
		lab.addProperty("autoCheck", !state.has("autoCheck") || bool(state, "autoCheck"));
		lab.addProperty("showHints", !state.has("showHints") || bool(state, "showHints"));
		lab.add("goals", list);
		minecraft.keyboardHandler.setClipboard(lab.toString());
		message = "Copied " + list.size() + " goals to the clipboard.";
		messageOk = true;
	}

	private void pasteLab() {
		JsonObject a = new JsonObject();
		a.addProperty("json", minecraft.keyboardHandler.getClipboard());
		request("lab.import", a);
	}

	private void sendMeta() {
		if (!canEdit) return;
		String t = titleBox.getValue().strip(), n = notesBox.getValue().strip();
		if (t.equals(sentTitle) && n.equals(sentNotes)) return;
		sentTitle = t;
		sentNotes = n;
		JsonObject a = new JsonObject();
		a.addProperty("title", t);
		a.addProperty("notes", n);
		request("lab.meta", a);
	}

	private int visibleRows() {
		return Math.max(1, (listBottom - listTop) / ROW_H);
	}

	private void clampScroll() {
		scroll = Math.max(0, Math.min(scroll, goals().size() - visibleRows()));
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		super.extractBackground(g, mouseX, mouseY, a);
		g.fill(left - 1, top - 1, right + 1, bottom + 1, BORDER);
		g.fill(left, top, right, bottom, 0xFF22272E);
		g.fill(left + 4, listTop - 2, right - 4, listBottom + 2, BORDER);
		g.fill(left + 5, listTop - 1, right - 5, listBottom + 1, BOX);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		super.extractRenderState(g, mouseX, mouseY, a);
		int passed = num(state, "passed"), total = num(state, "total");
		boolean done = total > 0 && passed == total;
		if (!canEdit) {
			String title = str(state, "title");
			g.text(font, title.isEmpty() ? "Lab" : title, left + 6, top + 10, 0xFFFFFFFF, false);
			int y = top + 26;
			List<FormattedCharSequence> lines = font.split(Component.literal(str(state, "notes")), right - left - 12);
			for (int i = 0; i < Math.min(3, lines.size()); i++, y += 10) g.text(font, lines.get(i), left + 6, y, MUTED, false);
		}
		int score = num(state, "score"), maxScore = num(state, "maxScore");
		boolean weighted = maxScore != total;
		String progress = total == 0 ? "No goals yet" : weighted ? score + " / " + maxScore + " points" : passed + " / " + total + " done";
		int px = right - 6 - 92;
		g.text(font, progress, right - 6 - font.width(progress), top + 4, done ? GOOD : TEXT, false);
		g.fill(px, top + 15, right - 6, top + 20, 0xFF3A3F46);
		if (total > 0) g.fill(px, top + 15, px + (weighted && maxScore > 0 ? 92 * score / maxScore : 92 * passed / total), top + 20, done ? GOOD : 0xFF4F8FD0);

		JsonArray list = goals();
		if (list.isEmpty()) {
			String hint = canEdit ? "Add goals below: pick a type, the device's hostname, and what it should reach."
				: "This lab has no goals yet.";
			g.centeredText(font, hint, (left + right) / 2, listTop + 8, MUTED);
		}
		int rows = visibleRows();
		int textRight = right - 8 - (canEdit ? 36 : 0);
		for (int i = 0; i < rows && scroll + i < list.size(); i++) {
			int index = scroll + i;
			JsonObject goal = list.get(index).getAsJsonObject();
			int y = listTop + i * ROW_H;
			boolean checked = goal.has("pass");
			boolean pass = bool(goal, "pass");
			int color = !checked ? 0xFF707070 : pass ? GOOD : BAD;
			g.fill(left + 9, y + 3, left + 17, y + 11, color);
			if (checked && pass) g.fill(left + 11, y + 5, left + 15, y + 9, 0xFF1E5A1E);
			int pts = num(goal, "points");
			String suffix = pts > 1 ? "  (" + pts + " pts)" : "";
			g.text(font, (index + 1) + ". " + trim(str(goal, "text"), textRight - left - 22 - font.width((index + 1) + ". " + suffix)) + suffix,
				left + 22, y + 3, TEXT, false);
			g.text(font, trim(checked ? str(goal, "detail") : "Not checked yet", textRight - left - 22), left + 22, y + 12, MUTED, false);
			if (canEdit) {
				drawIcon(g, "^", right - 40, y + 3, mouseX, mouseY, index > 0);
				drawIcon(g, "v", right - 29, y + 3, mouseX, mouseY, index < list.size() - 1);
				drawIcon(g, "x", right - 18, y + 3, mouseX, mouseY, true);
			}
		}
		if (list.size() > rows) {
			int trackH = listBottom - listTop;
			int barH = Math.max(10, trackH * rows / list.size());
			int barY = listTop + (trackH - barH) * scroll / Math.max(1, list.size() - rows);
			g.fill(right - 7, barY, right - 5, barY + barH, 0xFF6A717C);
		}
		if (canEdit && type == LabGoal.Type.OUTPUT) {
			g.text(font, "Type a show command, e.g. show ip ospf neighbor, and text it must contain, e.g. FULL", left + 6, listBottom + 3, MUTED, false);
		} else if (!message.isEmpty()) {
			g.text(font, trim(message, right - left - 12), left + 6, listBottom + 3, messageOk ? GOOD : BAD, false);
		} else if (total > 0) {
			boolean auto = !state.has("autoCheck") || bool(state, "autoCheck");
			g.text(font, done ? "Everything works! The board gives off a redstone signal." : auto ? "Checks run every 5 seconds." : "Press Submit to check your work.",
				left + 6, listBottom + 3, done ? GOOD : MUTED, false);
		}
	}

	private void drawIcon(GuiGraphicsExtractor g, String icon, int x, int y, int mouseX, int mouseY, boolean active) {
		boolean hover = active && mouseX >= x && mouseX < x + 9 && mouseY >= y && mouseY < y + 9;
		g.fill(x, y, x + 9, y + 9, hover ? 0xFF4A5260 : 0xFF2E333B);
		g.centeredText(font, icon, x + 5, y + 1, active ? (icon.equals("x") ? BAD : TEXT) : 0xFF555555);
	}

	private String trim(String text, int maxWidth) {
		if (maxWidth <= 0) return "";
		if (font.width(text) <= maxWidth) return text;
		return font.plainSubstrByWidth(text, maxWidth - font.width("...")) + "...";
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		if (!canEdit) return false;
		double mx = event.x(), my = event.y();
		if (my < listTop || my >= listBottom) return false;
		int i = (int) ((my - listTop) / ROW_H);
		int index = scroll + i;
		JsonArray list = goals();
		if (index >= list.size()) return false;
		int y = listTop + i * ROW_H + 3;
		if (my < y || my >= y + 9) return false;
		JsonObject a = new JsonObject();
		a.addProperty("index", index);
		if (mx >= right - 40 && mx < right - 31 && index > 0) {
			a.addProperty("dir", -1);
			request("lab.move", a);
			return true;
		}
		if (mx >= right - 29 && mx < right - 20 && index < list.size() - 1) {
			a.addProperty("dir", 1);
			request("lab.move", a);
			return true;
		}
		if (mx >= right - 18 && mx < right - 9) {
			request("lab.remove", a);
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (y >= listTop && y < listBottom) {
			scroll -= (int) Math.signum(scrollY);
			clampScroll();
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	public void removed() {
		sendMeta();
		super.removed();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
