package com.redstonetracer.service;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

public record Mail(String from, String to, String subject, String body, String sent) {
	public static final Codec<Mail> CODEC = RecordCodecBuilder.create(i -> i.group(
		Codec.STRING.fieldOf("From").forGetter(Mail::from),
		Codec.STRING.fieldOf("To").forGetter(Mail::to),
		Codec.STRING.fieldOf("Subject").forGetter(Mail::subject),
		Codec.STRING.fieldOf("Body").forGetter(Mail::body),
		Codec.STRING.fieldOf("Sent").forGetter(Mail::sent)
	).apply(i, Mail::new));

	public static String user(String address) {
		int at = address.indexOf('@');
		return at < 0 ? address : address.substring(0, at);
	}

	public static String domain(String address) {
		int at = address.indexOf('@');
		return at < 0 ? "" : address.substring(at + 1);
	}

	public static boolean isAddress(String s) {
		return s.matches("[A-Za-z0-9._-]+@[A-Za-z0-9.-]+");
	}
}
