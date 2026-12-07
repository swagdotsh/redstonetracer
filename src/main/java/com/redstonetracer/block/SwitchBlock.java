package com.redstonetracer.block;

import com.redstonetracer.block.entity.SwitchBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class SwitchBlock extends DeviceBlock {
	private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 6, 16);

	public SwitchBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new SwitchBlockEntity(pos, state);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public Vec3 cableAnchor(BlockState state, int port) {
		if (port == com.redstonetracer.block.entity.SwitchBlockEntity.CONSOLE) return rotateFromNorth(state, 0.85, 3 / 16.0, 1.0);
		int column = port / 2;
		int row = port % 2;
		double x = (2.5 + column * 1.0) / 16.0;
		double y = (row == 0 ? 3.5 : 1.5) / 16.0;
		return rotateFromNorth(state, x, y, 0.0);
	}
}
