package com.redstonetracer.network;

import com.redstonetracer.RedstoneTracer;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class CablePayloads {
	private CablePayloads() {}

	public static final int AUTO_PORT = -2;

	public record PortInfo(int port, String name, String detail, boolean usable, String note) {
		public static final StreamCodec<FriendlyByteBuf, PortInfo> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, PortInfo::port,
			ByteBufCodecs.stringUtf8(64), PortInfo::name,
			ByteBufCodecs.stringUtf8(128), PortInfo::detail,
			ByteBufCodecs.BOOL, PortInfo::usable,
			ByteBufCodecs.stringUtf8(256), PortInfo::note,
			PortInfo::new);
	}

	public record OpenPicker(BlockPos pos, String title, String subtitle, List<PortInfo> ports) implements CustomPacketPayload {
		public static final Type<OpenPicker> TYPE = new Type<>(RedstoneTracer.id("cable_picker"));
		public static final StreamCodec<RegistryFriendlyByteBuf, OpenPicker> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, OpenPicker::pos,
			ByteBufCodecs.stringUtf8(128), OpenPicker::title,
			ByteBufCodecs.stringUtf8(256), OpenPicker::subtitle,
			PortInfo.CODEC.apply(ByteBufCodecs.list(64)).cast(), OpenPicker::ports,
			OpenPicker::new);

		@Override
		public Type<OpenPicker> type() { return TYPE; }
	}

	public record Choose(BlockPos pos, int port) implements CustomPacketPayload {
		public static final Type<Choose> TYPE = new Type<>(RedstoneTracer.id("cable_choose"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Choose> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, Choose::pos,
			ByteBufCodecs.VAR_INT, Choose::port,
			Choose::new);

		@Override
		public Type<Choose> type() { return TYPE; }
	}
}
