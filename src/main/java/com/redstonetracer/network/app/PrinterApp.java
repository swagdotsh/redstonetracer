package com.redstonetracer.network.app;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.redstonetracer.block.entity.PrinterBlockEntity;
import static com.redstonetracer.network.app.Args.*;

final class PrinterApp {
	private PrinterApp() {}

	static boolean handle(PrinterBlockEntity printer, String action, JsonObject a, Reply r) {
		switch (action) {
			case "printer.clear" -> {
				printer.clearQueue();
				r.done("Print queue cleared.");
			}
			case "printer.paper" -> {
				printer.setPaperOutput(bool(a, "on"));
				r.done(printer.isPaperOutput() ? "Paper output on: jobs come out of the printer." : "Paper output off: jobs only go to the queue.");
			}
			case "printer.test" -> {
				printer.printTestPage();
				r.done("Printed a test page.");
			}
			default -> { return false; }
		}
		return true;
	}

	static void state(PrinterBlockEntity printer, JsonObject s) {
		JsonObject o = new JsonObject();
		o.addProperty("paper", printer.isPaperOutput());
		o.addProperty("pages", printer.getPagesPrinted());
		JsonArray jobs = new JsonArray();
		long now = printer.getLevel() == null ? 0 : printer.getLevel().getGameTime();
		for (PrinterBlockEntity.PrintJob j : printer.getJobs().reversed()) {
			JsonObject jo = new JsonObject();
			jo.addProperty("id", j.id());
			jo.addProperty("from", j.from());
			jo.addProperty("title", j.title());
			jo.addProperty("body", j.body());
			jo.addProperty("ago", Math.max(0, (now - j.gameTime()) / 20));
			jobs.add(jo);
		}
		o.add("jobs", jobs);
		s.add("printer", o);
	}
}
