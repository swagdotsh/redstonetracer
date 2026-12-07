package com.redstonetracer.block;

import com.redstonetracer.block.entity.AccessPointBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class AccessPointBlock extends DeviceBlock {
	private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 3, 14);

	public AccessPointBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new AccessPointBlockEntity(pos, state);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public Vec3 cableAnchor(BlockState state, int port) {
		if (port == AccessPointBlockEntity.RADIO) return rotateFromNorth(state, 0.5, 11 / 16.0, 11.5 / 16.0);
		return rotateFromNorth(state, 0.5, 1.5 / 16.0, 14 / 16.0);
	}
}
