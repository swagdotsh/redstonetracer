package com.redstonetracer.network;

import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import com.redstonetracer.shell.ShellResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.redstonetracer.net.PacketTrace;
import com.redstonetracer.network.app.AppHandler;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public final class ModNetworking {
	private static final Set<UUID> KEEP_SESSION = ConcurrentHashMap.newKeySet();

	private ModNetworking() {}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(TerminalPayloads.Open.TYPE, TerminalPayloads.Open.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TerminalPayloads.Output.TYPE, TerminalPayloads.Output.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(TerminalPayloads.Command.TYPE, TerminalPayloads.Command.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(TerminalPayloads.Prefs.TYPE, TerminalPayloads.Prefs.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(AppPayloads.Request.TYPE, AppPayloads.Request.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(AppPayloads.Response.TYPE, AppPayloads.Response.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PacketAnimationPayload.TYPE, PacketAnimationPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(CablePayloads.OpenPicker.TYPE, CablePayloads.OpenPicker.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(CablePayloads.Choose.TYPE, CablePayloads.Choose.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(CablePayloads.Choose.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!player.isWithinBlockInteractionRange(payload.pos(), 4.0)) return;
			if (!(player.level().getBlockEntity(payload.pos()) instanceof NetworkDeviceBlockEntity device)) return;
			for (net.minecraft.world.InteractionHand hand : net.minecraft.world.InteractionHand.values()) {
				net.minecraft.world.item.ItemStack stack = player.getItemInHand(hand);
				if (stack.getItem() instanceof com.redstonetracer.item.CableItem cable) {
					cable.choose(player, stack, device, payload.port());
					return;
				}
			}
		});

		ServerPlayNetworking.registerGlobalReceiver(AppPayloads.Request.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!player.isWithinBlockInteractionRange(payload.pos(), 4.0)) return;
			if (player.level().getBlockEntity(payload.pos()) instanceof com.redstonetracer.block.entity.LabBoardBlockEntity board) {
				PacketTrace.start();
				String labReply;
				try {
					labReply = LabHandler.handle(player, board, payload.action(), payload.json());
				} finally {
					List<PacketTrace.Flight> flights = PacketTrace.finish();
					if (payload.action().equals("lab.check")) broadcastAnimation(player, board.getBlockPos(), flights);
				}
				ServerPlayNetworking.send(player, new AppPayloads.Response(payload.pos(), payload.action(), labReply));
				return;
			}
			if (!(player.level().getBlockEntity(payload.pos()) instanceof NetworkDeviceBlockEntity device)) return;
			if (!device.ownership().canUse(player)) {
				player.sendOverlayMessage(device.ownership().lockedMessage(device.getHostname()));
				return;
			}
			if (payload.action().equals("device.lock")) {
				ServerPlayNetworking.send(player, new AppPayloads.Response(payload.pos(), payload.action(), setLock(player, device, payload.json())));
				return;
			}
			if (payload.action().equals("device.undo") || payload.action().equals("device.redo")) {
				ServerPlayNetworking.send(player, new AppPayloads.Response(payload.pos(), payload.action(),
					undoRedo(player, device, payload.action().equals("device.undo"))));
				return;
			}
			PacketTrace.start();
			String reply;
			try {
				String action = payload.action();
				String[] result = new String[1];
				reply = action.equals("state") ? AppHandler.handle(device, action, payload.json())
					: device.history().record(device, () -> undoLabel(action, result[0]), () -> result[0] = AppHandler.handle(device, action, payload.json()));
			} finally {
				broadcastAnimation(player, device, PacketTrace.finish());
			}
			ServerPlayNetworking.send(player, new AppPayloads.Response(payload.pos(), payload.action(), withAccess(player, device, reply)));
		});

		ServerPlayNetworking.registerGlobalReceiver(TerminalPayloads.Prefs.TYPE, (payload, context) -> {
			if (payload.keepSession()) KEEP_SESSION.add(context.player().getUUID());
			else KEEP_SESSION.remove(context.player().getUUID());
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> KEEP_SESSION.remove(handler.getPlayer().getUUID()));

		ServerPlayNetworking.registerGlobalReceiver(TerminalPayloads.Command.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!player.isWithinBlockInteractionRange(payload.pos(), 4.0)) return;
			if (!(player.level().getBlockEntity(payload.pos()) instanceof NetworkDeviceBlockEntity device)) return;
			if (!device.ownership().canUse(player)) {
				player.sendOverlayMessage(device.ownership().lockedMessage(device.getHostname()));
				return;
			}

			String typedAt = device.prompt();
			boolean secret = typedAt.endsWith("assword: ") || typedAt.endsWith("assword:");
			PacketTrace.start();
			ShellResult result;
			int versionBefore = device.history().version();
			try {
				result = device.history().record(device, () -> secret ? "password" : payload.line().strip(), () -> device.runCommand(payload.line()));
			} finally {
				broadcastAnimation(player, device, PacketTrace.finish());
			}
			if (device.history().version() != versionBefore) {
				ServerPlayNetworking.send(player, new AppPayloads.Response(payload.pos(), "device.changed",
					withAccess(player, device, AppHandler.handle(device, "state", "{}"))));
			}
			List<String> lines = new ArrayList<>();
			if (!result.clear()) lines.add(typedAt.endsWith("assword: ") ? typedAt.stripTrailing() : typedAt + payload.line());
			lines.addAll(result.lines());
			ServerPlayNetworking.send(player, new TerminalPayloads.Output(payload.pos(), lines, result.clear(), device.prompt()));
		});
	}

	private static String withAccess(ServerPlayer player, NetworkDeviceBlockEntity device, String reply) {
		try {
			com.google.gson.JsonObject json = com.google.gson.JsonParser.parseString(reply).getAsJsonObject();
			com.redstonetracer.service.Ownership o = device.ownership();
			json.addProperty("owner", o.ownerName());
			json.addProperty("locked", o.isLocked());
			json.addProperty("canLock", o.canManage(player));
			com.redstonetracer.service.UndoHistory h = device.history();
			json.addProperty("undo", h.undoLabel() == null ? "" : h.undoLabel());
			json.addProperty("redo", h.redoLabel() == null ? "" : h.redoLabel());
			return json.toString();
		} catch (RuntimeException e) {
			return reply;
		}
	}

	private static String undoLabel(String action, String reply) {
		try {
			String message = com.google.gson.JsonParser.parseString(reply).getAsJsonObject().get("message").getAsString();
			if (!message.isBlank()) return message.length() > 60 ? message.substring(0, 57) + "..." : message;
		} catch (RuntimeException ignored) {
		}
		return action.replace('.', ' ');
	}

	private static String undoRedo(ServerPlayer player, NetworkDeviceBlockEntity device, boolean undo) {
		String label = undo ? device.history().undo(device) : device.history().redo(device);
		if (label != null) device.restored();
		com.google.gson.JsonObject reply = com.google.gson.JsonParser.parseString(AppHandler.handle(device, "state", "{}")).getAsJsonObject();
		reply.addProperty("ok", label != null);
		reply.addProperty("message", label == null ? (undo ? "Nothing to undo." : "Nothing to redo.") : (undo ? "Undid: " : "Redid: ") + label);
		return withAccess(player, device, reply.toString());
	}

	private static String setLock(ServerPlayer player, NetworkDeviceBlockEntity device, String body) {
		com.redstonetracer.service.Ownership o = device.ownership();
		String message;
		boolean ok = o.canManage(player);
		if (!ok) {
			message = "Only " + o.ownerName() + " or an operator can lock or unlock " + device.getHostname() + ".";
		} else {
			boolean lock;
			try {
				lock = com.google.gson.JsonParser.parseString(body).getAsJsonObject().get("locked").getAsBoolean();
			} catch (RuntimeException e) {
				lock = !o.isLocked();
			}
			if (!o.hasOwner()) o.claim(player);
			o.setLocked(lock);
			device.setChanged();
			message = lock
				? device.getHostname() + " is locked: only " + o.ownerName() + " and operators can open it, recable it or break it."
				: device.getHostname() + " is unlocked: anyone can use it.";
		}
		com.google.gson.JsonObject reply = com.google.gson.JsonParser.parseString(AppHandler.handle(device, "state", "{}")).getAsJsonObject();
		reply.addProperty("ok", ok);
		reply.addProperty("message", message);
		return withAccess(player, device, reply.toString());
	}

	private static void broadcastAnimation(ServerPlayer player, NetworkDeviceBlockEntity device, List<PacketTrace.Flight> flights) {
		broadcastAnimation(player, device.getBlockPos(), flights);
	}

	private static void broadcastAnimation(ServerPlayer player, net.minecraft.core.BlockPos at, List<PacketTrace.Flight> flights) {
		if (flights.isEmpty() || !(player.level() instanceof ServerLevel level)) return;
		PacketAnimationPayload payload = new PacketAnimationPayload(flights);
		for (ServerPlayer p : PlayerLookup.around(level, at, 96)) {
			if (ServerPlayNetworking.canSend(p, PacketAnimationPayload.TYPE)) ServerPlayNetworking.send(p, payload);
		}
	}

	public static void openTerminal(ServerPlayer player, NetworkDeviceBlockEntity device) {
		if (!KEEP_SESSION.contains(player.getUUID())) device.onTerminalOpened();
		ServerPlayNetworking.send(player, new TerminalPayloads.Open(device.getBlockPos(), AppHandler.kind(device), device.getHostname(), device.prompt(), device.banner()));
	}
}
