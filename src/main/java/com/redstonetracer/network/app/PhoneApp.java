package com.redstonetracer.network.app;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.redstonetracer.block.entity.IpPhoneBlockEntity;
import com.redstonetracer.net.Ipv4;
import static com.redstonetracer.network.app.Args.*;

final class PhoneApp {
	private PhoneApp() {}

	static boolean handle(IpPhoneBlockEntity phone, String action, JsonObject a, Reply r) {
		switch (action) {
			case "phone.status" -> {}
			case "phone.server" -> {
				String server = str(a, "server");
				if (!server.isEmpty() && !Ipv4.isValid(server)) {
					r.fail("The call server is an IP address, e.g. 192.168.10.1 (empty = use the default gateway).");
					return true;
				}
				phone.setCallServer(server);
				String err = phone.register();
				if (err == null) r.done("Registered: this phone is " + phone.getNumber() + ".");
				else r.fail("Saved, but not registered: " + err + ".");
			}
			case "phone.register" -> {
				String err = phone.register();
				if (err == null) r.done("Registered with " + phone.effectiveCallServer() + ": this phone is " + phone.getNumber() + ".");
				else r.fail("Registration failed: " + err + ".");
			}
			case "phone.dial" -> {
				String err = phone.dial(str(a, "number"));
				if (err == null) r.done("Ringing " + phone.getRemoteNumber() + "...");
				else r.fail(err);
			}
			case "phone.answer" -> {
				String err = phone.answer();
				if (err == null) r.done("Connected to " + phone.getRemoteNumber() + ".");
				else r.fail(err);
			}
			case "phone.hangup" -> {
				phone.hangUp();
				r.done("Call ended.");
			}
			case "phone.say" -> {
				String err = phone.say(text(a, "text").strip());
				if (err != null) r.fail(err);
			}
			default -> { return false; }
		}
		return true;
	}

	static void state(IpPhoneBlockEntity phone, JsonObject s) {
		JsonObject o = new JsonObject();
		o.addProperty("number", phone.getNumber());
		o.addProperty("registered", phone.isRegistered());
		o.addProperty("error", phone.getRegisterError());
		o.addProperty("server", phone.getCallServerSetting());
		o.addProperty("effectiveServer", phone.effectiveCallServer());
		o.addProperty("call", phone.getCallState().name());
		o.addProperty("remote", phone.getRemoteNumber());
		o.addProperty("seconds", phone.callSeconds());
		o.addProperty("voiceVlan", phone.voiceVlan());
		JsonArray transcript = new JsonArray();
		phone.getTranscript().forEach(transcript::add);
		o.add("transcript", transcript);
		JsonArray log = new JsonArray();
		for (IpPhoneBlockEntity.CallLogEntry e : phone.getCallLog()) log.add(e.kind() + " " + e.number());
		o.add("log", log);
		s.add("phone", o);
	}
}
