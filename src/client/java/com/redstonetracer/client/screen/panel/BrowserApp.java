package com.redstonetracer.client.screen.panel;

import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.KeyEvent;

public class BrowserApp extends Panel {
	private final HtmlView view = new HtmlView();
	private final Deque<String> back = new ArrayDeque<>();
	private String currentUrl = "";
	private boolean loaded = false;

	public BrowserApp() {
		values.put("url", "http://");
		view.setHtml("<html><body><h3>Web Browser</h3><p>Type an address above, for example "
			+ "<b>http://192.168.1.10</b> or <b>http://www.office.mc</b>, and press Go.</p>"
			+ "<p>Servers have a web server on by default; set up names in a server's Services tab, under DNS.</p></body></html>");
	}

	@Override
	protected void init() {
		Button backBtn = button("<", x, y, 16, b -> {
			if (!back.isEmpty()) navigate(back.pop(), false);
		});
		backBtn.active = !back.isEmpty();
		Button reload = button("↻", x + 20, y, 16, b -> {
			if (!currentUrl.isEmpty()) navigate(currentUrl, false);
		});
		reload.active = !currentUrl.isEmpty();
		field("url", x + 40, y, w - 40 - 50, "http://");
		button("Go", x + w - 46, y, 46, b -> navigate(value("url"), true));
	}

	private void navigate(String url, boolean remember) {
		if (url.isBlank() || url.strip().equals("http://")) return;
		if (remember && loaded && !currentUrl.isEmpty()) back.push(currentUrl);
		set("url", url.strip());
		request("browser.get", args("url", url.strip()));
		relayout();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isConfirmation()) {
			navigate(value("url"), true);
			return true;
		}
		return false;
	}

	@Override
	public void onResponse(String action, JsonObject reply) {
		if (!action.equals("browser.get")) return;
		JsonObject page = obj(reply, "page");
		currentUrl = str(page, "url");
		loaded = true;
		set("url", currentUrl);
		view.setHtml(str(page, "html"));
		screen.setStatus(view.title().isEmpty() ? currentUrl : view.title() + "  —  " + currentUrl, bool(page, "ok"));
		relayout();
	}

	private String resolve(String href) {
		if (href.matches("(?i)^https?://.*")) return href;
		String base = currentUrl.replaceFirst("(?i)^https?://", "");
		int slash = base.indexOf('/');
		String host = slash < 0 ? base : base.substring(0, slash);
		if (href.startsWith("/")) return "http://" + host + href;
		String dir = slash < 0 ? "" : base.substring(slash + 1);
		int last = dir.lastIndexOf('/');
		dir = last < 0 ? "" : dir.substring(0, last + 1);
		return "http://" + host + "/" + dir + href;
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		view.render(g, font, x, y + ROW + 2, w, h - ROW - 2, mouseX, mouseY);
	}

	@Override
	public boolean mouseClicked(double mx, double my, boolean doubleClick) {
		String href = view.linkAt(mx, my);
		if (href == null) return false;
		if (href.startsWith("#") || href.matches("(?i)^(javascript|mailto):.*")) return true;
		navigate(resolve(href), true);
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double amount) {
		return view.scroll(mx, my, amount);
	}
}
