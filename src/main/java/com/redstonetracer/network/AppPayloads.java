package com.redstonetracer.network;

import com.redstonetracer.RedstoneTracer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class AppPayloads {
	private AppPayloads() {}

	private static final StreamCodec<io.netty.buffer.ByteBuf, String> JSON = ByteBufCodecs.stringUtf8(1 << 19);

	public record Request(BlockPos pos, String action, String json) implements CustomPacketPayload {
		public static final Type<Request> TYPE = new Type<>(RedstoneTracer.id("app_request"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, Request::pos,
			ByteBufCodecs.stringUtf8(64), Request::action,
			JSON, Request::json,
			Request::new);

		@Override
		public Type<Request> type() { return TYPE; }
	}

	public record Response(BlockPos pos, String action, String json) implements CustomPacketPayload {
		public static final Type<Response> TYPE = new Type<>(RedstoneTracer.id("app_response"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Response> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, Response::pos,
			ByteBufCodecs.stringUtf8(64), Response::action,
			JSON, Response::json,
			Response::new);

		@Override
		public Type<Response> type() { return TYPE; }
	}
}
