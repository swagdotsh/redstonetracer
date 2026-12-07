package com.redstonetracer.block;

import com.redstonetracer.block.entity.CloudBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class CloudBlock extends DeviceBlock {
	public CloudBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new CloudBlockEntity(pos, state);
	}

	@Override
	public Vec3 cableAnchor(BlockState state, int port) {
		double x = (12.5 - port * 3.0) / 16.0;
		return rotateFromNorth(state, x, 3.5 / 16.0, 0.0);
	}
}
