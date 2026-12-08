package com.redstonetracer.network;

import com.redstonetracer.RedstoneTracer;
import com.redstonetracer.net.PacketTrace;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record PacketAnimationPayload(List<PacketTrace.Flight> flights) implements CustomPacketPayload {
	public static final Type<PacketAnimationPayload> TYPE = new Type<>(RedstoneTracer.id("packet_animation"));

	private static final StreamCodec<RegistryFriendlyByteBuf, PacketTrace.Segment> SEGMENT = StreamCodec.composite(
		BlockPos.STREAM_CODEC, PacketTrace.Segment::from,
		ByteBufCodecs.VAR_INT, PacketTrace.Segment::fromPort,
		BlockPos.STREAM_CODEC, PacketTrace.Segment::to,
		ByteBufCodecs.VAR_INT, PacketTrace.Segment::toPort,
		PacketTrace.Segment::new);

	private static final StreamCodec<RegistryFriendlyByteBuf, PacketTrace.Event> EVENT = StreamCodec.composite(
		BlockPos.STREAM_CODEC, PacketTrace.Event::at,
		ByteBufCodecs.VAR_INT, PacketTrace.Event::port,
		ByteBufCodecs.VAR_INT, PacketTrace.Event::segment,
		ByteBufCodecs.stringUtf8(64), PacketTrace.Event::device,
		ByteBufCodecs.stringUtf8(256), PacketTrace.Event::title,
		ByteBufCodecs.stringUtf8(256).apply(ByteBufCodecs.list(16)), PacketTrace.Event::details,
		ByteBufCodecs.BOOL, PacketTrace.Event::drop,
		PacketTrace.Event::new);

	private static final StreamCodec<RegistryFriendlyByteBuf, PacketTrace.Flight> FLIGHT = StreamCodec.composite(
		ByteBufCodecs.INT, PacketTrace.Flight::color,
		SEGMENT.apply(ByteBufCodecs.list(64)), PacketTrace.Flight::segments,
		ByteBufCodecs.BOOL, PacketTrace.Flight::failed,
		ByteBufCodecs.stringUtf8(64), PacketTrace.Flight::label,
		EVENT.apply(ByteBufCodecs.list(64)), PacketTrace.Flight::events,
		PacketTrace.Flight::new);

	public static final StreamCodec<RegistryFriendlyByteBuf, PacketAnimationPayload> CODEC = StreamCodec.composite(
		FLIGHT.apply(ByteBufCodecs.list(64)), PacketAnimationPayload::flights,
		PacketAnimationPayload::new);

	@Override
	public Type<PacketAnimationPayload> type() { return TYPE; }
}
