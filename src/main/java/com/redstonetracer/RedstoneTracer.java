package com.redstonetracer;

import com.redstonetracer.network.ModNetworking;
import com.redstonetracer.registry.ModBlockEntities;
import com.redstonetracer.registry.ModBlocks;
import com.redstonetracer.registry.ModComponents;
import com.redstonetracer.registry.ModCreativeTab;
import com.redstonetracer.registry.ModItems;
import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RedstoneTracer implements ModInitializer {
	public static final String MOD_ID = "redstonetracer";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ModComponents.init();
		ModBlocks.init();
		ModItems.init();
		ModBlockEntities.init();
		ModCreativeTab.init();
		ModNetworking.init();
		LOGGER.info("Redstone Tracer loaded — time to cable up the office.");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
