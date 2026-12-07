package com.redstonetracer.registry;

import com.redstonetracer.RedstoneTracer;
import com.redstonetracer.item.CableItem;
import com.redstonetracer.net.Cables.CableType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

public final class ModItems {
	public static final Item ETHERNET_CABLE = register("ethernet_cable", CableType.STRAIGHT);
	public static final Item CROSSOVER_CABLE = register("crossover_cable", CableType.CROSSOVER);
	public static final Item FIBER_CABLE = register("fiber_cable", CableType.FIBER);
	public static final Item CONSOLE_CABLE = register("console_cable", CableType.CONSOLE);
	public static final Item SERIAL_DCE_CABLE = register("serial_dce_cable", CableType.SERIAL_DCE);
	public static final Item SERIAL_DTE_CABLE = register("serial_dte_cable", CableType.SERIAL_DTE);
	public static final Item AUTO_CABLE = register("auto_cable", null);

	private ModItems() {}

	private static Item register(String name, @Nullable CableType type) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, RedstoneTracer.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new CableItem(new Item.Properties().setId(key), type));
	}

	public static Item cableItem(@Nullable CableType type) {
		if (type == null) return ETHERNET_CABLE;
		return switch (type) {
			case STRAIGHT -> ETHERNET_CABLE;
			case CROSSOVER -> CROSSOVER_CABLE;
			case FIBER -> FIBER_CABLE;
			case CONSOLE -> CONSOLE_CABLE;
			case SERIAL_DCE -> SERIAL_DCE_CABLE;
			case SERIAL_DTE -> SERIAL_DTE_CABLE;
		};
	}

	public static void init() {}
}
