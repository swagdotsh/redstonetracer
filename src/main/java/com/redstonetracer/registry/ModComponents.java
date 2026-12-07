package com.redstonetracer.registry;

import com.redstonetracer.RedstoneTracer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;

public final class ModComponents {
	public static final DataComponentType<BlockPos> CABLE_START = Registry.register(
		BuiltInRegistries.DATA_COMPONENT_TYPE, RedstoneTracer.id("cable_start"),
		DataComponentType.<BlockPos>builder().persistent(BlockPos.CODEC).networkSynchronized(BlockPos.STREAM_CODEC).build());

	public static final DataComponentType<Integer> CABLE_START_PORT = Registry.register(
		BuiltInRegistries.DATA_COMPONENT_TYPE, RedstoneTracer.id("cable_start_port"),
		DataComponentType.<Integer>builder().persistent(com.mojang.serialization.Codec.INT)
			.networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT).build());

	private ModComponents() {}

	public static void init() {}
}
