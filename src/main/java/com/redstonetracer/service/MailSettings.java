package com.redstonetracer.service;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

public record MailSettings(String name, String address, String incoming, String outgoing, String user, String password) {
	public static final MailSettings EMPTY = new MailSettings("", "", "", "", "", "");

	public static final Codec<MailSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
		Codec.STRING.fieldOf("Name").forGetter(MailSettings::name),
		Codec.STRING.fieldOf("Address").forGetter(MailSettings::address),
		Codec.STRING.fieldOf("Incoming").forGetter(MailSettings::incoming),
		Codec.STRING.fieldOf("Outgoing").forGetter(MailSettings::outgoing),
		Codec.STRING.fieldOf("User").forGetter(MailSettings::user),
		Codec.STRING.fieldOf("Password").forGetter(MailSettings::password)
	).apply(i, MailSettings::new));

	public boolean isComplete() {
		return !address.isEmpty() && !incoming.isEmpty() && !outgoing.isEmpty() && !user.isEmpty();
	}
}
