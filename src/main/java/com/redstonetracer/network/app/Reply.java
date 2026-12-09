package com.redstonetracer.network.app;

import com.google.gson.JsonObject;
import static com.redstonetracer.network.app.Args.*;

public final class Reply {
	public final JsonObject json = new JsonObject();
	public boolean ok = true;
	public String message = "";

	public Reply fail(String msg) {
		ok = false;
		message = msg;
		return this;
	}

	public Reply done(String msg) {
		message = msg;
		return this;
	}
}
