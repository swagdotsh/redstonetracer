package com.redstonetracer.registry;

import com.redstonetracer.RedstoneTracer;
import com.redstonetracer.block.AccessPointBlock;
import com.redstonetracer.block.CloudBlock;
import com.redstonetracer.block.IpPhoneBlock;
import com.redstonetracer.block.LaptopBlock;
import com.redstonetracer.block.PcBlock;
import com.redstonetracer.block.PrinterBlock;
import com.redstonetracer.block.RouterBlock;
import com.redstonetracer.block.ServerBlock;
import com.redstonetracer.block.SwitchBlock;
import java.util.function.Function;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

public final class ModBlocks {
	public static final Block PC = register("pc", PcBlock::new,
		BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5F).sound(SoundType.METAL));

	public static final Block SWITCH = register("switch", SwitchBlock::new,
		BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1.5F).sound(SoundType.METAL).noOcclusion());

	public static final Block ROUTER = register("router", RouterBlock::new,
		BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLUE).strength(1.5F).sound(SoundType.METAL).noOcclusion());

	public static final Block SERVER = register("server", ServerBlock::new,
		BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5F).sound(SoundType.METAL));

	public static final Block LAPTOP = register("laptop", LaptopBlock::new,
		BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1.0F).sound(SoundType.METAL).noOcclusion());

	public static final Block ACCESS_POINT = register("access_point", AccessPointBlock::new,
		BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(1.0F).sound(SoundType.METAL).noOcclusion());

	public static final Block CLOUD = register("cloud", CloudBlock::new,
		BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(1.5F).sound(SoundType.WOOL));

	public static final Block PRINTER = register("printer", PrinterBlock::new,
		BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(1.0F).sound(SoundType.METAL).noOcclusion());

	public static final Block IP_PHONE = register("ip_phone", IpPhoneBlock::new,
		BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(0.8F).sound(SoundType.METAL).noOcclusion());

	public static final Block LAB_BOARD = register("lab_board", com.redstonetracer.block.LabBoardBlock::new,
		BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN).strength(1.0F).sound(SoundType.WOOD));

	private ModBlocks() {}

	private static Block register(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties props) {
		ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, RedstoneTracer.id(name));
		Block block = Registry.register(BuiltInRegistries.BLOCK, blockKey, factory.apply(props.setId(blockKey)));

		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, RedstoneTracer.id(name));
		Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		return block;
	}

	public static void init() {}
}
