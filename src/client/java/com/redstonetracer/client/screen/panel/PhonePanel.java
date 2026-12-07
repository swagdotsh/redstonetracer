package com.redstonetracer.client.screen.panel;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;

public class PhonePanel extends Panel {
	private static final int LEFT_W = 186;
	private static final String[] KEYS = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#"};
	private final ListView talk = new ListView();
	private final ListView log = new ListView();
	private long lastPoll = 0;
	private String lastCall = "";
	private boolean loaded = false;

	public PhonePanel() {
		talk.setEmptyText("Type below to talk once connected");
		log.setEmptyText("No calls yet");
	}

	private JsonObject phone() {
		return obj(state(), "phone");
	}

	private String call() {
		String c = str(phone(), "call");
		return c.isEmpty() ? "IDLE" : c;
	}

	@Override
	protected void init() {
		String call = call();
		int lcdH = 54;
		int ky = y + lcdH + 6;
		field("dial", x, ky, LEFT_W - 22, "number to call");
		button("⌫", x + LEFT_W - 18, ky, 18, b -> {
			String d = value("dial");
			if (!d.isEmpty()) set("dial", d.substring(0, d.length() - 1));
			relayout();
		});
		int kw = (LEFT_W - 8) / 3;
		for (int i = 0; i < KEYS.length; i++) {
			String key = KEYS[i];
			button(key, x + (i % 3) * (kw + 4), ky + ROW + 2 + (i / 3) * (FIELD_H + 2), kw, b -> {
				set("dial", value("dial") + key);
				relayout();
			});
		}
		int cy = ky + ROW + 2 + 4 * (FIELD_H + 2) + 4;
		int bw = (LEFT_W - 8) / 3;
		button("Call", x, cy, bw, b -> request("phone.dial", args("number", value("dial")))).active = call.equals("IDLE");
		button("Answer", x + bw + 4, cy, bw, b -> request("phone.answer")).active = call.equals("RINGING");
		button("Hang up", x + (bw + 4) * 2, cy, bw, b -> request("phone.hangup")).active = !call.equals("IDLE");

		int rx = x + LEFT_W + 10;
		int rw = w - LEFT_W - 10;
		int talkBottom = y + h / 2 + 10;
		field("say", rx, talkBottom + 4, rw - 44, call.equals("CONNECTED") ? "say something..." : "");
		button("Say", rx + rw - 40, talkBottom + 4, 40, b -> say()).active = call.equals("CONNECTED");

		if (!loaded && state().size() > 0) {
			loaded = true;
			set("server", str(phone(), "server"));
		}
		int sy = y + h - FIELD_H;
		field("server", rx + 76, sy, rw - 76 - 120, "gateway");
		button("Save", rx + rw - 116, sy, 50, b -> request("phone.server", args("server", value("server"))));
		button("Register", rx + rw - 62, sy, 62, b -> request("phone.register"));
	}

	private void say() {
		String text = value("say").strip();
		if (text.isEmpty()) return;
		set("say", "");
		request("phone.say", args("text", text));
		relayout();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isConfirmation() && call().equals("CONNECTED") && !value("say").isBlank()) {
			say();
			return true;
		}
		return false;
	}

	@Override
	public void onShown() {
		request("phone.status");
	}

	@Override
	public void onResponse(String action, JsonObject reply) {
		if (screen == null) return;
		String call = call();
		if (!call.equals(lastCall) || action.equals("phone.dial") || action.equals("phone.server")) {
			lastCall = call;
			relayout();
		}
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		long now = System.currentTimeMillis();
		if (now - lastPoll > 1000) {
			lastPoll = now;
			request("phone.status");
		}
		JsonObject p = phone();
		String call = call();

		int lcdH = 54;
		g.fill(x, y, x + LEFT_W, y + lcdH, 0xFF30363E);
		g.fill(x + 2, y + 2, x + LEFT_W - 2, y + lcdH - 2, 0xFFA6C8A8);
		int ink = 0xFF1E3322;
		boolean registered = bool(p, "registered");
		String line1 = registered ? "Line " + str(p, "number") : "Unregistered";
		g.text(font, line1, x + 6, y + 6, ink, false);
		String time = registered ? "SCCP " + str(p, "effectiveServer") : "";
		g.text(font, time, x + LEFT_W - 6 - font.width(time), y + 6, ink, false);
		String status;
		switch (call) {
			case "CALLING" -> status = "Ringing " + str(p, "remote") + "...";
			case "RINGING" -> status = "Incoming call: " + str(p, "remote");
			case "CONNECTED" -> {
				int secs = p.has("seconds") ? p.get("seconds").getAsInt() : 0;
				status = "Connected " + str(p, "remote") + "  " + secs / 60 + ":" + String.format("%02d", secs % 60);
			}
			default -> status = registered ? "Ready" : trim(str(p, "error").isEmpty() ? "Registering..." : str(p, "error"), LEFT_W - 12);
		}
		boolean blink = call.equals("RINGING") && (now / 400) % 2 == 0;
		g.text(font, trim(status, LEFT_W - 12), x + 6, y + 20, blink ? 0xFF7A1010 : ink, false);
		String ip = str(state(), "ip");
		int voice = p.has("voiceVlan") ? p.get("voiceVlan").getAsInt() : 0;
		g.text(font, (ip.isEmpty() ? "No IP" : ip) + (voice > 0 ? "  voice VLAN " + voice : ""), x + 6, y + 36, 0xFF3C5A40, false);

		int rx = x + LEFT_W + 10;
		int rw = w - LEFT_W - 10;
		label(g, "Conversation", rx, y + 2, 0xFFFFFFFF);
		List<String> lines = new ArrayList<>();
		for (JsonElement e : arr(p, "transcript")) lines.add(e.getAsString());
		talk.setItems(lines);
		int talkBottom = y + h / 2 + 10;
		talk.render(g, font, rx, y + 14, rw, talkBottom - (y + 14), mouseX, mouseY);

		int logTop = talkBottom + ROW + 10;
		label(g, "Recent calls", rx, logTop, 0xFFFFFFFF);
		List<String> entries = new ArrayList<>();
		for (JsonElement e : arr(p, "log")) {
			String[] parts = e.getAsString().split(" ", 2);
			String kind = parts[0];
			String arrow = kind.equals("out") ? "-> dialled " : kind.equals("in") ? "<- answered " : "✕ missed ";
			entries.add(arrow + (parts.length > 1 ? parts[1] : ""));
		}
		log.setItems(entries);
		log.render(g, font, rx, logTop + 12, rw, y + h - FIELD_H - 6 - (logTop + 12), mouseX, mouseY);
		rowLabel(g, "Call server", rx, y + h - FIELD_H);
	}

	@Override
	public boolean mouseClicked(double mx, double my, boolean doubleClick) {
		int i = log.click(mx, my);
		if (i >= 0) {
			List<JsonElement> list = arr(phone(), "log").asList();
			if (i < list.size()) {
				String[] parts = list.get(i).getAsString().split(" ", 2);
				if (parts.length > 1) set("dial", parts[1]);
				if (doubleClick && call().equals("IDLE")) request("phone.dial", args("number", value("dial")));
				relayout();
			}
			return true;
		}
		return talk.click(mx, my) >= 0;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double amount) {
		return talk.scroll(mx, my, amount) || log.scroll(mx, my, amount);
	}
}
