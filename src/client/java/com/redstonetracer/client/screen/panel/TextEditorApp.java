package com.redstonetracer.client.screen.panel;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public class TextEditorApp extends Panel {
	private static final int LIST_W = 110;
	private final ListView list = new ListView();
	private final List<String> names = new ArrayList<>();

	public TextEditorApp() {
		list.setEmptyText("No files yet");
	}

	@Override
	protected void init() {
		int ex = x + LIST_W + 6;
		int ew = w - LIST_W - 6;
		button("New", x, y + h - FIELD_H, 52, b -> {
			set("name", "");
			set("content", "");
			list.select(-1);
			relayout();
		});
		button("Delete", x + 56, y + h - FIELD_H, 54, b -> {
			if (!value("name").isEmpty()) request("files.delete", args("name", value("name")));
			set("name", "");
			set("content", "");
			list.select(-1);
			relayout();
		});
		field("name", ex + 34, y, ew - 34 - 54, "notes.txt");
		button("Save", x + w - 50, y, 50, b -> request("files.save", args("name", value("name"), "content", value("content"))));
		textArea("content", ex, y + ROW + 2, ew, h - ROW * 2 - 6, 16000, "Type here...");
		int py = y + h - FIELD_H;
		field("printer", ex + 44, py, ew - 44 - 54, "printer address or name");
		button("Print", x + w - 50, py, 50, b -> {
			String title = value("name").isBlank() ? "Untitled document" : value("name");
			request("print", args("printer", value("printer"), "title", title, "body", value("content")));
		});
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		names.clear();
		obj(state(), "files").keySet().forEach(names::add);
		list.setItems(new ArrayList<>(names));
		list.render(g, font, x, y, LIST_W, h - FIELD_H - 4, mouseX, mouseY);
		rowLabel(g, "Name", x + LIST_W + 6, y);
		rowLabel(g, "Printer", x + LIST_W + 6, y + h - FIELD_H);
	}

	@Override
	public boolean mouseClicked(double mx, double my, boolean doubleClick) {
		int i = list.click(mx, my);
		if (i < 0 || i >= names.size()) return false;
		String name = names.get(i);
		set("name", name);
		set("content", str(obj(state(), "files"), name));
		relayout();
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double amount) {
		return list.scroll(mx, my, amount);
	}

	@Override
	public void onResponse(String action, JsonObject reply) {}
}
