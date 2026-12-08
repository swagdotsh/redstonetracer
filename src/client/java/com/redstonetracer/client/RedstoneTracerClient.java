package com.redstonetracer.client;

import com.redstonetracer.client.render.CableRenderer;
import com.redstonetracer.client.render.PacketAnimator;
import com.redstonetracer.network.PacketAnimationPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import com.redstonetracer.client.config.ClientConfig;
import com.redstonetracer.client.screen.DeviceScreen;
import com.redstonetracer.network.AppPayloads;
import com.redstonetracer.client.screen.TerminalSessions;
import com.redstonetracer.network.TerminalPayloads;
import com.redstonetracer.registry.ModBlockEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

public class RedstoneTracerClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientConfig.load();
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			TerminalSessions.clear();
			TerminalSessions.sendPreference();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			TerminalSessions.clear();
			PacketAnimator.clear();
			com.redstonetracer.client.sim.Simulation.clear();
		});
		com.redstonetracer.client.sim.SimulationKeys.register();
		net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
			com.redstonetracer.RedstoneTracer.id("simulation"), com.redstonetracer.client.sim.SimulationHud::render);

		BlockEntityRenderers.register(ModBlockEntities.PC, context -> new CableRenderer<>());
		BlockEntityRenderers.register(ModBlockEntities.SWITCH, context -> new CableRenderer<>());
		BlockEntityRenderers.register(ModBlockEntities.ROUTER, context -> new CableRenderer<>());
		BlockEntityRenderers.register(ModBlockEntities.SERVER, context -> new CableRenderer<>());
		BlockEntityRenderers.register(ModBlockEntities.ACCESS_POINT, context -> new CableRenderer<>());
		BlockEntityRenderers.register(ModBlockEntities.CLOUD, context -> new CableRenderer<>());
		BlockEntityRenderers.register(ModBlockEntities.PRINTER, context -> new CableRenderer<>());
		BlockEntityRenderers.register(ModBlockEntities.IP_PHONE, context -> new CableRenderer<>());

		ClientTickEvents.END_CLIENT_TICK.register(PacketAnimator::tick);
		ClientTickEvents.END_CLIENT_TICK.register(com.redstonetracer.client.sim.Simulation::tick);
		ClientTickEvents.END_CLIENT_TICK.register(com.redstonetracer.client.sim.SimulationKeys::tick);
		ClientPlayNetworking.registerGlobalReceiver(com.redstonetracer.network.CablePayloads.OpenPicker.TYPE, (payload, context) -> {
			try {
				if (!com.redstonetracer.client.config.ClientConfig.askCablePort()) {
					ClientPlayNetworking.send(new com.redstonetracer.network.CablePayloads.Choose(payload.pos(),
						com.redstonetracer.network.CablePayloads.AUTO_PORT));
				} else {
					context.client().gui.setScreen(new com.redstonetracer.client.screen.PortPickerScreen(payload));
				}
			} catch (RuntimeException e) {
				com.redstonetracer.RedstoneTracer.LOGGER.warn("Couldn't open the port picker", e);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(PacketAnimationPayload.TYPE, (payload, context) -> {
			try {
				if (com.redstonetracer.client.sim.Simulation.enabled()) com.redstonetracer.client.sim.Simulation.capture(payload.flights());
				else PacketAnimator.play(payload.flights());
			} catch (RuntimeException e) {
				com.redstonetracer.RedstoneTracer.LOGGER.error("Couldn't animate packets", e);
			}
		});

		ClientPlayNetworking.registerGlobalReceiver(TerminalPayloads.Open.TYPE, (payload, context) ->
			context.client().gui.setScreen(new DeviceScreen(payload.pos(), payload.kind(), payload.title(), payload.prompt(),
				TerminalSessions.open(payload.pos(), payload.banner()))));

		ClientPlayNetworking.registerGlobalReceiver(TerminalPayloads.Output.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof DeviceScreen screen && screen.getPos().equals(payload.pos())) {
				screen.receiveOutput(payload.lines(), payload.clear(), payload.prompt());
			}
		});

		ClientPlayNetworking.registerGlobalReceiver(AppPayloads.Response.TYPE, (payload, context) -> {
			if (payload.action().equals("lab.open")) {
				context.client().gui.setScreen(new com.redstonetracer.client.screen.LabScreen(payload.pos(), payload.json()));
				return;
			}
			if (context.client().gui.screen() instanceof com.redstonetracer.client.screen.LabScreen lab && lab.getPos().equals(payload.pos())) {
				lab.receive(payload.action(), payload.json());
				return;
			}
			if (context.client().gui.screen() instanceof DeviceScreen screen && screen.getPos().equals(payload.pos())) {
				screen.receiveResponse(payload.action(), payload.json());
			}
		});
	}
}
