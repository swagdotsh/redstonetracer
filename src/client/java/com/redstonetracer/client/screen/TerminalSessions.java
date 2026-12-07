package com.redstonetracer.client.screen;

import com.redstonetracer.client.config.ClientConfig;
import com.redstonetracer.network.TerminalPayloads;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

public final class TerminalSessions {
	public static final class Session {
		final List<String> scrollback = new ArrayList<>();
		final List<String> history = new ArrayList<>();

		public List<String> scrollback() { return scrollback; }

		public List<String> history() { return history; }
	}

	private static final Map<BlockPos, Session> SESSIONS = new HashMap<>();

	private TerminalSessions() {}

	public static Session open(BlockPos pos, List<String> banner) {
		if (ClientConfig.keepTerminalSession()) {
			Session existing = SESSIONS.get(pos);
			if (existing != null) return existing;
		}
		Session session = new Session();
		session.scrollback.addAll(banner);
		if (ClientConfig.keepTerminalSession()) SESSIONS.put(pos.immutable(), session);
		return session;
	}

	public static void clear() {
		SESSIONS.clear();
	}

	public static void onSettingChanged() {
		if (!ClientConfig.keepTerminalSession()) SESSIONS.clear();
		sendPreference();
	}

	public static void sendPreference() {
		if (Minecraft.getInstance().getConnection() != null && ClientPlayNetworking.canSend(TerminalPayloads.Prefs.TYPE)) {
			ClientPlayNetworking.send(new TerminalPayloads.Prefs(ClientConfig.keepTerminalSession()));
		}
	}
}
