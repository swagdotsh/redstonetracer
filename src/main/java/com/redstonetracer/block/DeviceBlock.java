package com.redstonetracer.block;

import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import com.redstonetracer.item.CableItem;
import com.redstonetracer.network.ModNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public abstract class DeviceBlock extends BaseEntityBlock {
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	public static final EnumProperty<DeviceStatus> STATUS = EnumProperty.create("status", DeviceStatus.class);

	protected DeviceBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(STATUS, DeviceStatus.BOOTING));
	}

	@Override
	public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (level.isClientSide()) return null;
		return (tickLevel, pos, tickState, blockEntity) -> {
			if (blockEntity instanceof NetworkDeviceBlockEntity device) device.serverTick(tickState);
		};
	}

	public abstract Vec3 cableAnchor(BlockState state, int port);

	protected static Vec3 rotateFromNorth(BlockState state, double x, double y, double z) {
		return switch (state.getValue(FACING)) {
			case SOUTH -> new Vec3(1 - x, y, 1 - z);
			case EAST -> new Vec3(1 - z, y, x);
			case WEST -> new Vec3(z, y, 1 - x);
			default -> new Vec3(x, y, z);
		};
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, STATUS);
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
										  InteractionHand hand, BlockHitResult hitResult) {
		if (stack.getItem() instanceof CableItem) return InteractionResult.PASS;
		return super.useItemOn(stack, state, level, pos, player, hand, hitResult);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.@Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (!level.isClientSide() && placer instanceof Player player && level.getBlockEntity(pos) instanceof NetworkDeviceBlockEntity device) {
			device.ownership().claim(player);
			device.setChanged();
		}
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
		if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer
			&& level.getBlockEntity(pos) instanceof NetworkDeviceBlockEntity device) {
			if (!device.ownership().canUse(serverPlayer)) {
				serverPlayer.sendOverlayMessage(device.ownership().lockedMessage(device.getHostname()));
				return InteractionResult.SUCCESS;
			}
			if (device.isBooting()) {
				serverPlayer.sendOverlayMessage(Component.literal("Device is still booting up!").withStyle(ChatFormatting.GOLD));
				return InteractionResult.SUCCESS;
			}
			ModNetworking.openTerminal(serverPlayer, device);
		}
		return InteractionResult.SUCCESS;
	}
}
