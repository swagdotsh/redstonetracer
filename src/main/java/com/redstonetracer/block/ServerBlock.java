package com.redstonetracer.block;

import com.redstonetracer.block.entity.ServerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class ServerBlock extends DeviceBlock {
	public ServerBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new ServerBlockEntity(pos, state);
	}

	@Override
	public Vec3 cableAnchor(BlockState state, int port) {
		return rotateFromNorth(state, 0.5, 0.2, 1.0);
	}
}
