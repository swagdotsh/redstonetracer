package com.redstonetracer.block;

import com.redstonetracer.block.entity.LaptopBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class LaptopBlock extends DeviceBlock {
	private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 10, 15);

	public LaptopBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new LaptopBlockEntity(pos, state);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public Vec3 cableAnchor(BlockState state, int port) {
		if (port == com.redstonetracer.block.entity.PcBlockEntity.RS232) return rotateFromNorth(state, 1.5 / 16.0, 0.5 / 16.0, 11 / 16.0);
		return rotateFromNorth(state, 0.5, 10 / 16.0, 13 / 16.0);
	}
}
