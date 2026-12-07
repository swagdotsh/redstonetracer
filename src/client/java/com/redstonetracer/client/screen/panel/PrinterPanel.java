package com.redstonetracer.client.screen.panel;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public class PrinterPanel extends Panel {
	private static final int LIST_W = 190;
	private final ListView jobs = new ListView();
	private final List<JsonObject> jobData = new ArrayList<>();
	private int previewScroll = 0;

	public PrinterPanel() {
		jobs.setEmptyText("No print jobs yet");
	}

	private JsonObject printer() {
		return obj(state(), "printer");
	}

	@Override
	protected void init() {
		int by = y;
		button("Test Page", x + w - 214, by, 70, b -> request("printer.test"));
		boolean paper = bool(printer(), "paper");
		button(paper ? "Paper: On" : "Paper: Off", x + w - 140, by, 74, b -> {
			JsonObject a = new JsonObject();
			a.addProperty("on", !bool(printer(), "paper"));
			request("printer.paper", a);
		});
		button("Clear", x + w - 62, by, 62, b -> request("printer.clear"));
	}

	@Override
	public void onResponse(String action, JsonObject reply) {
		if (screen != null && action.startsWith("printer.")) relayout();
	}

	@Override
	public void onShown() {
		request("state");
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		JsonObject s = state();
		JsonObject p = printer();
		String ip = str(s, "ip");
		int pages = p.has("pages") ? p.get("pages").getAsInt() : 0;
		label(g, (ip.isEmpty() ? "No IP address (set one in Config)" : "Ready at " + ip + ", TCP 9100") + "  -  " + pages + " page" + (pages == 1 ? "" : "s"),
			x, y + 4, ip.isEmpty() ? BAD : GOOD);

		jobData.clear();
		List<String> rows = new ArrayList<>();
		for (JsonElement e : arr(p, "jobs")) {
			JsonObject j = e.getAsJsonObject();
			jobData.add(j);
			rows.add("#" + j.get("id").getAsInt() + "  " + str(j, "title") + "  (" + ago(j.get("ago").getAsLong()) + ")");
		}
		jobs.setItems(rows);
		if (!jobs.hasSelection() && !jobData.isEmpty()) jobs.select(0);
		int top = y + ROW + 4;
		int bottom = y + h - 14;
		jobs.render(g, font, x, top, LIST_W, bottom - top, mouseX, mouseY);

		int px = x + LIST_W + 6;
		int pw = w - LIST_W - 6;
		g.fill(px, top, px + pw, bottom, 0xFFF4F2EC);
		if (jobs.hasSelection() && jobs.selected() < jobData.size()) {
			JsonObject j = jobData.get(jobs.selected());
			label(g, trim(str(j, "title"), pw - 12), px + 6, top + 5, 0xFF202020);
			label(g, trim("from " + str(j, "from"), pw - 12), px + 6, top + 16, 0xFF707070);
			List<FormattedCharSequence> lines = new ArrayList<>();
			for (String line : str(j, "body").split("\n", -1)) {
				if (line.isEmpty()) lines.add(FormattedCharSequence.EMPTY);
				else lines.addAll(font.split(Component.literal(line), pw - 12));
			}
			int visible = (bottom - (top + 30) - 4) / font.lineHeight;
			previewScroll = Math.max(0, Math.min(previewScroll, lines.size() - visible));
			int ly = top + 30;
			for (int i = previewScroll; i < Math.min(lines.size(), previewScroll + visible); i++) {
				g.text(font, lines.get(i), px + 6, ly, 0xFF202020, false);
				ly += font.lineHeight;
			}
		} else {
			label(g, "Nothing printed yet.", px + 6, top + 5, 0xFF707070);
		}
		label(g, "Print from a PC: Text Editor -> Print, or in the terminal: lp -h " + (ip.isEmpty() ? "<printer-ip>" : ip) + " <file>",
			x, y + h - 9, MUTED);
	}

	private static String ago(long seconds) {
		if (seconds < 60) return seconds + "s ago";
		if (seconds < 3600) return (seconds / 60) + "m ago";
		return (seconds / 3600) + "h ago";
	}

	@Override
	public boolean mouseClicked(double mx, double my, boolean doubleClick) {
		int i = jobs.click(mx, my);
		if (i < 0) return false;
		previewScroll = 0;
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double amount) {
		if (jobs.scroll(mx, my, amount)) return true;
		if (mx >= x + LIST_W + 6) {
			previewScroll = Math.max(0, previewScroll - (int) Math.signum(amount) * 2);
			return true;
		}
		return false;
	}
}
