package com.redstonetracer.registry;

import com.redstonetracer.RedstoneTracer;
import com.redstonetracer.block.entity.AccessPointBlockEntity;
import com.redstonetracer.block.entity.CloudBlockEntity;
import com.redstonetracer.block.entity.IpPhoneBlockEntity;
import com.redstonetracer.block.entity.LaptopBlockEntity;
import com.redstonetracer.block.entity.PrinterBlockEntity;
import com.redstonetracer.block.entity.PcBlockEntity;
import com.redstonetracer.block.entity.RouterBlockEntity;
import com.redstonetracer.block.entity.ServerBlockEntity;
import com.redstonetracer.block.entity.SwitchBlockEntity;
import java.util.Set;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ModBlockEntities {
	public static final BlockEntityType<PcBlockEntity> PC = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, RedstoneTracer.id("pc"),
		new BlockEntityType<>(PcBlockEntity::new, Set.of(ModBlocks.PC)));

	public static final BlockEntityType<SwitchBlockEntity> SWITCH = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, RedstoneTracer.id("switch"),
		new BlockEntityType<>(SwitchBlockEntity::new, Set.of(ModBlocks.SWITCH)));

	public static final BlockEntityType<RouterBlockEntity> ROUTER = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, RedstoneTracer.id("router"),
		new BlockEntityType<>(RouterBlockEntity::new, Set.of(ModBlocks.ROUTER)));

	public static final BlockEntityType<ServerBlockEntity> SERVER = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, RedstoneTracer.id("server"),
		new BlockEntityType<>(ServerBlockEntity::new, Set.of(ModBlocks.SERVER)));

	public static final BlockEntityType<LaptopBlockEntity> LAPTOP = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, RedstoneTracer.id("laptop"),
		new BlockEntityType<>(LaptopBlockEntity::new, Set.of(ModBlocks.LAPTOP)));

	public static final BlockEntityType<PrinterBlockEntity> PRINTER = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, RedstoneTracer.id("printer"),
		new BlockEntityType<>(PrinterBlockEntity::new, Set.of(ModBlocks.PRINTER)));

	public static final BlockEntityType<IpPhoneBlockEntity> IP_PHONE = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, RedstoneTracer.id("ip_phone"),
		new BlockEntityType<>(IpPhoneBlockEntity::new, Set.of(ModBlocks.IP_PHONE)));

	public static final BlockEntityType<AccessPointBlockEntity> ACCESS_POINT = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, RedstoneTracer.id("access_point"),
		new BlockEntityType<>(AccessPointBlockEntity::new, Set.of(ModBlocks.ACCESS_POINT)));

	public static final BlockEntityType<CloudBlockEntity> CLOUD = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, RedstoneTracer.id("cloud"),
		new BlockEntityType<>(CloudBlockEntity::new, Set.of(ModBlocks.CLOUD)));

	public static final BlockEntityType<com.redstonetracer.block.entity.LabBoardBlockEntity> LAB_BOARD = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, RedstoneTracer.id("lab_board"),
		new BlockEntityType<>(com.redstonetracer.block.entity.LabBoardBlockEntity::new, Set.of(ModBlocks.LAB_BOARD)));

	private ModBlockEntities() {}

	public static void init() {}
}
