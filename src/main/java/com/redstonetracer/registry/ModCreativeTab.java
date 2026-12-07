package com.redstonetracer.registry;

import com.redstonetracer.RedstoneTracer;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

public final class ModCreativeTab {
	public static final ResourceKey<CreativeModeTab> KEY = ResourceKey.create(Registries.CREATIVE_MODE_TAB, RedstoneTracer.id("redstonetracer"));

	public static final CreativeModeTab TAB = Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, KEY, FabricCreativeModeTab.builder()
		.title(Component.translatable("itemGroup.redstonetracer"))
		.icon(() -> new ItemStack(ModBlocks.ROUTER))
		.displayItems((parameters, output) -> {
			output.accept(ModBlocks.PC);
			output.accept(ModBlocks.LAPTOP);
			output.accept(ModBlocks.SERVER);
			output.accept(ModBlocks.PRINTER);
			output.accept(ModBlocks.IP_PHONE);
			output.accept(ModBlocks.SWITCH);
			output.accept(ModBlocks.ROUTER);
			output.accept(ModBlocks.ACCESS_POINT);
			output.accept(ModBlocks.CLOUD);
			output.accept(ModBlocks.LAB_BOARD);
		})
		.build());

	public static final ResourceKey<CreativeModeTab> CABLES_KEY = ResourceKey.create(Registries.CREATIVE_MODE_TAB, RedstoneTracer.id("cables"));

	public static final CreativeModeTab CABLES = Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, CABLES_KEY, FabricCreativeModeTab.builder()
		.title(Component.translatable("itemGroup.redstonetracer.cables"))
		.icon(() -> new ItemStack(ModItems.AUTO_CABLE))
		.displayItems((parameters, output) -> {
			output.accept(ModItems.AUTO_CABLE);
			output.accept(ModItems.ETHERNET_CABLE);
			output.accept(ModItems.CROSSOVER_CABLE);
			output.accept(ModItems.FIBER_CABLE);
			output.accept(ModItems.CONSOLE_CABLE);
			output.accept(ModItems.SERIAL_DCE_CABLE);
			output.accept(ModItems.SERIAL_DTE_CABLE);
		})
		.build());

	private ModCreativeTab() {}

	public static void init() {}
}
