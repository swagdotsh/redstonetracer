package com.redstonetracer.client.screen.panel;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public class FtpApp extends Panel {
	private final ListView local = new ListView();
	private final ListView remote = new ListView();
	private List<String> localNames = new ArrayList<>();
	private List<String> remoteNames = new ArrayList<>();
	private boolean connected = false;

	public FtpApp() {
		values.put("user", "redstone");
		values.put("password", "redstone");
		local.setEmptyText("No local files");
		remote.setEmptyText("Not connected");
	}

	private JsonObject login(String... extra) {
		JsonObject a = args("server", value("server"), "user", value("user"), "password", value("password"));
		for (int i = 0; i + 1 < extra.length; i += 2) a.addProperty(extra[i], extra[i + 1]);
		return a;
	}

	@Override
	protected void init() {
		int fw = (w - 80) / 3;
		field("server", x, y, fw, "server (IP or name)");
		field("user", x + fw + 4, y, fw - 4, "user");
		passwordField("password", x + fw * 2 + 4, y, fw - 4, "password");
		button(connected ? "Refresh" : "Connect", x + w - 72, y, 72, b -> request("ftp.list", login()));

		int half = (w - 8) / 2;
		int by = y + h - FIELD_H;
		button("Upload >", x, by, 70, b -> {
			if (local.hasSelection()) request("ftp.put", login("name", localNames.get(local.selected())));
		});
		button("< Download", x + half + 8, by, 74, b -> {
			if (remote.hasSelection()) request("ftp.get", login("name", remoteNames.get(remote.selected())));
		});
		button("Delete", x + half + 86, by, 54, b -> {
			if (remote.hasSelection()) request("ftp.delete", login("name", remoteNames.get(remote.selected())));
		});
	}

	@Override
	public void onResponse(String action, JsonObject reply) {
		if (!action.startsWith("ftp.")) return;
		if (bool(reply, "ok")) {
			remoteNames = new ArrayList<>();
			arr(reply, "ftpFiles").forEach(e -> remoteNames.add(e.getAsString()));
			remote.setItems(remoteNames);
			remote.setEmptyText("No files on the server");
			if (!connected) {
				connected = true;
				relayout();
			}
		} else if (action.equals("ftp.list")) {
			connected = false;
			remoteNames = new ArrayList<>();
			remote.setItems(remoteNames);
			remote.setEmptyText("Not connected");
		}
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int half = (w - 8) / 2;
		int top = y + ROW + 14;
		label(g, "This PC", x, y + ROW + 3, MUTED);
		label(g, connected ? "Server: " + value("server") : "Server", x + half + 8, y + ROW + 3, MUTED);
		localNames = new ArrayList<>(obj(state(), "files").keySet());
		local.setItems(localNames);
		local.render(g, font, x, top, half, y + h - FIELD_H - 4 - top, mouseX, mouseY);
		remote.render(g, font, x + half + 8, top, w - half - 8, y + h - FIELD_H - 4 - top, mouseX, mouseY);
	}

	@Override
	public boolean mouseClicked(double mx, double my, boolean doubleClick) {
		return local.click(mx, my) >= 0 || remote.click(mx, my) >= 0;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double amount) {
		return local.scroll(mx, my, amount) || remote.scroll(mx, my, amount);
	}
}
