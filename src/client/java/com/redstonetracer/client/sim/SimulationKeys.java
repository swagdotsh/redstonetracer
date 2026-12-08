package com.redstonetracer.client.sim;

import com.mojang.blaze3d.platform.InputConstants;
import com.redstonetracer.RedstoneTracer;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

public final class SimulationKeys {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(RedstoneTracer.id("redstonetracer"));

	private static KeyMapping toggle, next, previous, list;

	private SimulationKeys() {}

	public static void register() {
		toggle = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.redstonetracer.simulation", InputConstants.KEY_K, CATEGORY));
		next = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.redstonetracer.sim_next", InputConstants.KEY_PERIOD, CATEGORY));
		previous = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.redstonetracer.sim_previous", InputConstants.KEY_COMMA, CATEGORY));
		list = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.redstonetracer.sim_list", InputConstants.KEY_J, CATEGORY));
	}

	public static KeyMapping toggle() { return toggle; }

	public static KeyMapping next() { return next; }

	public static KeyMapping previous() { return previous; }

	public static KeyMapping list() { return list; }

	public static void tick(Minecraft mc) {
		while (toggle.consumeClick()) Simulation.toggle();
		boolean on = Simulation.enabled();
		while (next.consumeClick()) if (on) {
			Simulation.setPlaying(false);
			Simulation.next();
		}
		while (previous.consumeClick()) if (on) {
			Simulation.setPlaying(false);
			Simulation.previous();
		}
		while (list.consumeClick()) {
			if (!on) Simulation.setEnabled(true);
			mc.gui.setScreen(new SimulationScreen());
		}
	}
}
