package com.redstonetracer;

import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;

/** Encodes a value to JSON and back, the way it would be saved with the world. */
public final class CodecTestUtil {
	private CodecTestUtil() {}

	public static <T> T roundTrip(Codec<T> codec, T value) {
		JsonElement json = codec.encodeStart(JsonOps.INSTANCE, value).getOrThrow();
		return codec.parse(JsonOps.INSTANCE, json).getOrThrow();
	}

	public static <T> T parse(Codec<T> codec, String json) {
		return codec.parse(JsonOps.INSTANCE, com.google.gson.JsonParser.parseString(json)).getOrThrow();
	}
}
