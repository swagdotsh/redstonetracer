package com.redstonetracer.block;

import com.redstonetracer.block.entity.RouterBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class RouterBlock extends DeviceBlock {
	private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 8, 16);

	public RouterBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new RouterBlockEntity(pos, state);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public Vec3 cableAnchor(BlockState state, int port) {
		if (port == com.redstonetracer.block.entity.RouterBlockEntity.CONSOLE) return rotateFromNorth(state, 0.5 / 16.0, 3.5 / 16.0, 0.0);
		double x = (12.5 - port * 2.0) / 16.0;
		return rotateFromNorth(state, x, 3.5 / 16.0, 0.0);
	}
}
