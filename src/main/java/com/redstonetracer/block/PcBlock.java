package com.redstonetracer.block;

import com.redstonetracer.block.entity.PcBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class PcBlock extends DeviceBlock {
	public PcBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new PcBlockEntity(pos, state);
	}

	@Override
	public Vec3 cableAnchor(BlockState state, int port) {
		if (port == com.redstonetracer.block.entity.PcBlockEntity.RS232) return rotateFromNorth(state, 0.3, 0.45, 1.0);
		return rotateFromNorth(state, 0.5, 0.25, 1.0);
	}
}
