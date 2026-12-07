package com.redstonetracer.network;

import com.redstonetracer.RedstoneTracer;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class TerminalPayloads {
	private TerminalPayloads() {}

	private static final StreamCodec<io.netty.buffer.ByteBuf, List<String>> LINES =
		ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(1024));

	public record Open(BlockPos pos, String kind, String title, String prompt, List<String> banner) implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(RedstoneTracer.id("terminal_open"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, Open::pos,
			ByteBufCodecs.STRING_UTF8, Open::kind,
			ByteBufCodecs.STRING_UTF8, Open::title,
			ByteBufCodecs.STRING_UTF8, Open::prompt,
			LINES, Open::banner,
			Open::new);

		@Override
		public Type<Open> type() { return TYPE; }
	}

	public record Command(BlockPos pos, String line) implements CustomPacketPayload {
		public static final Type<Command> TYPE = new Type<>(RedstoneTracer.id("terminal_command"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Command> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, Command::pos,
			ByteBufCodecs.stringUtf8(256), Command::line,
			Command::new);

		@Override
		public Type<Command> type() { return TYPE; }
	}

	public record Output(BlockPos pos, List<String> lines, boolean clear, String prompt) implements CustomPacketPayload {
		public static final Type<Output> TYPE = new Type<>(RedstoneTracer.id("terminal_output"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Output> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, Output::pos,
			LINES, Output::lines,
			ByteBufCodecs.BOOL, Output::clear,
			ByteBufCodecs.STRING_UTF8, Output::prompt,
			Output::new);

		@Override
		public Type<Output> type() { return TYPE; }
	}

	public record Prefs(boolean keepSession) implements CustomPacketPayload {
		public static final Type<Prefs> TYPE = new Type<>(RedstoneTracer.id("terminal_prefs"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Prefs> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, Prefs::keepSession,
			Prefs::new);

		@Override
		public Type<Prefs> type() { return TYPE; }
	}
}
