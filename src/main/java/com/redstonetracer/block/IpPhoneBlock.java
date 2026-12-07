package com.redstonetracer.block;

import com.redstonetracer.block.entity.IpPhoneBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class IpPhoneBlock extends DeviceBlock {
	private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 4, 13);

	public IpPhoneBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new IpPhoneBlockEntity(pos, state);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public Vec3 cableAnchor(BlockState state, int port) {
		return rotateFromNorth(state, 0.5, 1 / 16.0, 13 / 16.0);
	}
}
