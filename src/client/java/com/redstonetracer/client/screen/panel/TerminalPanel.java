package com.redstonetracer.client.screen.panel;

import com.redstonetracer.client.config.ClientConfig;
import com.redstonetracer.client.screen.TerminalSessions;
import com.redstonetracer.network.TerminalPayloads;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

public class TerminalPanel extends Panel {
	public static final Style MONO = Style.EMPTY.withFont(new FontDescription.Resource(Identifier.withDefaultNamespace("uniform")));
	private static final int MAX_SCROLLBACK = 500;
	private static final int PADDING = 5;

	private final BlockPos pos;
	private final List<String> scrollback;
	private final List<String> history;
	private String prompt;
	private int historyIndex;
	private int scrollOffset = 0;
	private String pending = "";
	private @Nullable EditBox input;

	public TerminalPanel(BlockPos pos, String prompt, TerminalSessions.Session session) {
		this.pos = pos;
		this.prompt = prompt;
		this.scrollback = session.scrollback();
		this.history = session.history();
		this.historyIndex = history.size();
	}

	public static Component mono(String text) {
		return ClientConfig.monospaceFont() ? Component.literal(text).withStyle(MONO) : Component.literal(text);
	}

	public @Nullable EditBox input() { return input; }

	@Override
	protected void init() {
		input = new EditBox(font, 0, y + h - PADDING - font.lineHeight, 10, font.lineHeight, Component.literal("Command"));
		input.setBordered(false);
		input.setMaxLength(256);
		input.setTextColor(ClientConfig.terminalColors()[1]);
		input.setCanLoseFocus(false);
		input.addFormatter((text, offset) -> FormattedCharSequence.forward(secret() ? "" : text, ClientConfig.monospaceFont() ? MONO : Style.EMPTY));
		input.setValue(pending);
		input.setResponder(v -> pending = v);
		layoutInput();
		screen.add(input);
		screen.focus(input);
	}

	private void layoutInput() {
		if (input == null) return;
		int promptWidth = font.width(mono(prompt));
		input.setX(x + PADDING + promptWidth);
		input.setWidth(Math.max(10, w - PADDING * 2 - promptWidth));
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (input == null) return false;
		if (event.isConfirmation()) {
			submit();
			return true;
		}
		if (event.isUp()) {
			recallHistory(-1);
			return true;
		}
		if (event.isDown()) {
			recallHistory(1);
			return true;
		}
		return false;
	}

	private void submit() {
		String line = input.getValue();
		input.setValue("");
		scrollOffset = 0;
		if (!secret() && !line.isBlank() && (history.isEmpty() || !history.getLast().equals(line))) history.add(line);
		historyIndex = history.size();
		ClientPlayNetworking.send(new TerminalPayloads.Command(pos, line));
	}

	private boolean secret() {
		return prompt.endsWith("assword: ");
	}

	private void recallHistory(int direction) {
		if (history.isEmpty() || secret()) return;
		historyIndex = Math.max(0, Math.min(history.size(), historyIndex + direction));
		input.setValue(historyIndex < history.size() ? history.get(historyIndex) : "");
	}

	public void receiveOutput(List<String> lines, boolean clear, String newPrompt) {
		if (clear) scrollback.clear();
		scrollback.addAll(lines);
		while (scrollback.size() > MAX_SCROLLBACK) scrollback.removeFirst();
		scrollOffset = 0;
		if (!newPrompt.equals(prompt)) {
			prompt = newPrompt;
			layoutInput();
		}
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double amount) {
		scrollOffset = Math.max(0, scrollOffset + (int) Math.signum(amount) * 3);
		return true;
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int[] colors = ClientConfig.terminalColors();
		g.fill(x - 6, y - 5, x + w + 6, y + h + 3, colors[0]);
		int textWidth = w - PADDING * 2;
		List<FormattedCharSequence> wrapped = new ArrayList<>();
		for (String line : scrollback) {
			if (line.isEmpty()) wrapped.add(FormattedCharSequence.EMPTY);
			else wrapped.addAll(font.split(mono(line), textWidth));
		}
		int inputY = y + h - PADDING - font.lineHeight;
		int visibleLines = (inputY - (y + PADDING)) / font.lineHeight;
		scrollOffset = Math.min(scrollOffset, Math.max(0, wrapped.size() - visibleLines));
		int end = wrapped.size() - scrollOffset;
		int start = Math.max(0, end - visibleLines);
		int ly = inputY - (end - start) * font.lineHeight;
		for (int i = start; i < end; i++) {
			g.text(font, wrapped.get(i), x + PADDING, ly, colors[1], false);
			ly += font.lineHeight;
		}
		g.text(font, mono(prompt), x + PADDING, inputY, colors[2], false);
	}
}
