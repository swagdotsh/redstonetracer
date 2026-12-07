package com.redstonetracer.client.screen.panel;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

public class EmailApp extends Panel {
	private enum View { INBOX, READ, COMPOSE, SETTINGS }

	private View view = View.INBOX;
	private final ListView inbox = new ListView();
	private int reading = -1;
	private int readScroll = 0;

	public EmailApp() {
		inbox.setEmptyText("No mail. Press Receive to check the server.");
	}

	@Override
	public void onShown() {
		if (str(obj(state(), "mail"), "address").isEmpty()) {
			loadSettings();
			view = View.SETTINGS;
		}
	}

	private void loadSettings() {
		JsonObject m = obj(state(), "mail");
		for (String key : new String[] {"name", "address", "incoming", "outgoing", "user", "password"}) set("m." + key, str(m, key));
	}

	private void show(View v) {
		view = v;
		relayout();
	}

	@Override
	protected void init() {
		switch (view) {
			case INBOX -> {
				int bx = x;
				button("Compose", bx, y, 60, b -> show(View.COMPOSE));
				button("Receive", bx + 64, y, 60, b -> request("mail.receive"));
				button("Settings", bx + 128, y, 60, b -> {
					loadSettings();
					show(View.SETTINGS);
				});
			}
			case READ -> {
				button("Back", x, y, 50, b -> show(View.INBOX));
				button("Reply", x + 54, y, 50, b -> {
					JsonObject m = message(reading);
					String from = str(m, "from");
					int lt = from.indexOf('<');
					set("to", lt >= 0 ? from.substring(lt + 1, from.length() - 1) : from);
					set("subject", str(m, "subject").startsWith("Re: ") ? str(m, "subject") : "Re: " + str(m, "subject"));
					set("body", "\n\n--- " + from + " wrote:\n" + str(m, "body"));
					show(View.COMPOSE);
				});
				button("Delete", x + 108, y, 50, b -> {
					JsonObject a = new JsonObject();
					a.addProperty("index", reading);
					request("mail.delete", a);
					show(View.INBOX);
				});
			}
			case COMPOSE -> {
				int fx = x + 50;
				field("to", fx, y, w - 50, "bob@office.mc");
				field("subject", fx, y + ROW, w - 50, "Subject");
				textArea("body", x, y + ROW * 2 + 2, w, h - ROW * 3 - 6, 4000, "Write your message...");
				button("Send", x, y + h - FIELD_H, 60, b -> request("mail.send",
					args("to", value("to"), "subject", value("subject"), "body", value("body"))));
				button("Cancel", x + 64, y + h - FIELD_H, 60, b -> show(View.INBOX));
			}
			case SETTINGS -> {
				int fx = x + 130;
				int fw = Math.min(200, w - 130);
				String[][] rows = {{"name", "Alice"}, {"address", "alice@office.mc"}, {"incoming", "mail.office.mc or an IP"},
					{"outgoing", "mail.office.mc or an IP"}, {"user", "alice"}};
				int ry = y;
				for (String[] row : rows) {
					field("m." + row[0], fx, ry, fw, row[1]);
					ry += ROW;
				}
				passwordField("m.password", fx, ry, fw, "");
				ry += ROW + 4;
				button("Save", fx, ry, 60, b -> request("mail.settings", args("name", value("m.name"), "address", value("m.address"),
					"incoming", value("m.incoming"), "outgoing", value("m.outgoing"), "user", value("m.user"), "password", value("m.password"))));
				button("Back", fx + 64, ry, 60, b -> show(View.INBOX));
			}
		}
	}

	private JsonObject message(int index) {
		JsonArray list = arr(state(), "inbox");
		return index >= 0 && index < list.size() && list.get(index).isJsonObject() ? list.get(index).getAsJsonObject() : new JsonObject();
	}

	@Override
	public void onResponse(String action, JsonObject reply) {
		if (action.equals("mail.send") && bool(reply, "ok")) {
			set("to", "");
			set("subject", "");
			set("body", "");
			show(View.INBOX);
		} else if (action.equals("mail.settings") && bool(reply, "ok")) {
			show(View.INBOX);
		}
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		switch (view) {
			case INBOX -> {
				List<String> rows = new ArrayList<>();
				for (var e : arr(state(), "inbox")) {
					JsonObject m = e.getAsJsonObject();
					rows.add(str(m, "sent") + "   " + str(m, "from") + "   —   " + str(m, "subject"));
				}
				inbox.setItems(rows);
				inbox.render(g, font, x, y + ROW + 2, w, h - ROW - 2, mouseX, mouseY);
				String addr = str(obj(state(), "mail"), "address");
				g.text(font, addr.isEmpty() ? "No account set up" : addr, x + 196, y + 4, MUTED, false);
			}
			case READ -> {
				JsonObject m = message(reading);
				int ly = y + ROW + 2;
				label(g, "From:  " + str(m, "from"), x, ly, TEXT);
				label(g, "To:  " + str(m, "to"), x, ly + 11, TEXT);
				label(g, "Subject:  " + str(m, "subject"), x, ly + 22, 0xFFFFFFFF);
				label(g, str(m, "sent"), x + w - font.width(str(m, "sent")), ly, MUTED);
				int boxY = ly + 36;
				box(g, x, boxY, w, y + h - boxY);
				var lines = font.split(Component.literal(str(m, "body")), w - 10);
				int visible = (y + h - boxY - 8) / font.lineHeight;
				readScroll = Math.max(0, Math.min(readScroll, lines.size() - visible));
				for (int i = readScroll; i < lines.size() && i < readScroll + visible; i++) {
					g.text(font, lines.get(i), x + 5, boxY + 4 + (i - readScroll) * font.lineHeight, TEXT, false);
				}
			}
			case COMPOSE -> {
				rowLabel(g, "To", x, y);
				rowLabel(g, "Subject", x, y + ROW);
			}
			case SETTINGS -> {
				String[] labels = {"Your Name", "Email Address", "Incoming Mail Server", "Outgoing Mail Server", "User Name", "Password"};
				for (int i = 0; i < labels.length; i++) rowLabel(g, labels[i], x, y + i * ROW);
				label(g, "The servers need the email service on, with this user added (Services -> EMAIL).", x, y + 7 * ROW + 10, MUTED);
			}
		}
	}

	@Override
	public boolean mouseClicked(double mx, double my, boolean doubleClick) {
		if (view != View.INBOX) return false;
		int i = inbox.click(mx, my);
		if (i < 0) return false;
		reading = i;
		readScroll = 0;
		show(View.READ);
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double amount) {
		if (view == View.READ) {
			readScroll = Math.max(0, readScroll - (int) Math.signum(amount) * 2);
			return true;
		}
		return view == View.INBOX && inbox.scroll(mx, my, amount);
	}
}
