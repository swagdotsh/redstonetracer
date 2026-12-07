package com.redstonetracer.service;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Codecs {
	private Codecs() {}

	private record Entry(String key, String value) {
		static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("K").forGetter(Entry::key),
			Codec.STRING.fieldOf("V").forGetter(Entry::value)
		).apply(i, Entry::new));
	}

	public static final Codec<LinkedHashMap<String, String>> ORDERED_MAP = Entry.CODEC.listOf().xmap(
		list -> {
			LinkedHashMap<String, String> map = new LinkedHashMap<>();
			for (Entry e : list) map.put(e.key(), e.value());
			return map;
		},
		map -> {
			List<Entry> list = new ArrayList<>();
			for (Map.Entry<String, String> e : map.entrySet()) list.add(new Entry(e.getKey(), e.getValue()));
			return list;
		});
}
