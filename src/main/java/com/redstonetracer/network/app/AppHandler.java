package com.redstonetracer.network.app;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.redstonetracer.block.entity.AccessPointBlockEntity;
import com.redstonetracer.block.entity.CloudBlockEntity;
import com.redstonetracer.block.entity.IpPhoneBlockEntity;
import com.redstonetracer.block.entity.LaptopBlockEntity;
import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import com.redstonetracer.block.entity.PcBlockEntity;
import com.redstonetracer.block.entity.PrinterBlockEntity;
import com.redstonetracer.block.entity.RouterBlockEntity;
import com.redstonetracer.block.entity.ServerBlockEntity;
import com.redstonetracer.block.entity.SwitchBlockEntity;
import static com.redstonetracer.network.app.Args.*;

public final class AppHandler {
	private AppHandler() {}

	public static String handle(NetworkDeviceBlockEntity device, String action, String body) {
		JsonObject args;
		try {
			JsonElement parsed = JsonParser.parseString(body.isEmpty() ? "{}" : body);
			args = parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
		} catch (RuntimeException e) {
			args = new JsonObject();
		}
		Reply r = new Reply();
		try {
			dispatch(device, action, args, r);
		} catch (RuntimeException e) {
			r.fail("Error: " + e.getMessage());
		}
		r.json.addProperty("ok", r.ok);
		r.json.addProperty("message", r.message);
		r.json.add("state", state(device));
		return r.json.toString();
	}

	private static void dispatch(NetworkDeviceBlockEntity device, String action, JsonObject a, Reply r) {
		if (action.equals("state")) return;
		if (action.equals("hostname.set")) {
			String name = str(a, "name");
			if (name.length() > 32 || !name.matches("[A-Za-z0-9][A-Za-z0-9-]*")) {
				r.fail("Hostnames use letters, digits and '-', up to 32 characters.");
				return;
			}
			device.setHostname(name);
			r.done("Hostname set to " + name + ".");
			return;
		}
		if (action.equals("config.save") || action.equals("config.erase")) {
			if (!(device instanceof com.redstonetracer.shell.IosCli.Device ios) || ios.startup() == null) {
				r.fail("This device has no startup config.");
				return;
			}
			if (action.equals("config.erase")) {
				ios.startup().erase(device);
				r.done("Startup config erased: after a reload, " + device.getHostname() + " starts with a blank config.");
			} else if (ios.startup().save(device, ios.runningConfig())) {
				r.done("Saved the running config as the startup config (copy running-config startup-config).");
			} else {
				r.fail("Couldn't save the config.");
			}
			return;
		}
		if (action.equals("port.set")) {
			boolean up = a.has("up") && a.get("up").getAsBoolean();
			int port = a.has("port") ? a.get("port").getAsInt() : 0;
			if (device instanceof PcBlockEntity pc) pc.setPortEnabled(up);
			else if (device instanceof RouterBlockEntity router && port >= 0 && port < router.ifaceCount()) {
				router.setShutdown(port, !up);
				r.done(router.ifaceName(port) + (up ? " turned on." : " turned off."));
				return;
			}
			else if (device instanceof AccessPointBlockEntity ap && port == AccessPointBlockEntity.ETHERNET) ap.setEthernetEnabled(up);
			else if (device instanceof SwitchBlockEntity sw && port >= 0 && port < SwitchBlockEntity.PORTS) sw.setShutdown(port, !up);
			else {
				r.fail("This device's ports can't be switched off here.");
				return;
			}
			r.done(device.portName(port) + (up ? " turned on." : " turned off."));
			return;
		}
		if (device instanceof ServerBlockEntity server && ServerApp.handle(server, action, a, r)) return;
		if (device instanceof PrinterBlockEntity printer && PrinterApp.handle(printer, action, a, r)) return;
		if (device instanceof IpPhoneBlockEntity phone && PhoneApp.handle(phone, action, a, r)) return;
		if (device instanceof PcBlockEntity pc && PcApp.handle(pc, action, a, r)) return;
		if (device instanceof RouterBlockEntity router && RouterApp.handle(router, action, a, r)) return;
		if (device instanceof SwitchBlockEntity sw && SwitchApp.handle(sw, action, a, r)) return;
		if (device instanceof LaptopBlockEntity laptop && LaptopApp.handle(laptop, action, a, r)) return;
		if (device instanceof AccessPointBlockEntity ap && AccessPointApp.handle(ap, action, a, r)) return;
		if (device instanceof CloudBlockEntity cloud && CloudApp.handle(cloud, action, a, r)) return;
		r.fail("This device can't do '" + action + "'.");
	}

	public static String kind(NetworkDeviceBlockEntity device) {
		if (device instanceof ServerBlockEntity) return "server";
		if (device instanceof LaptopBlockEntity) return "laptop";
		if (device instanceof PrinterBlockEntity) return "printer";
		if (device instanceof IpPhoneBlockEntity) return "phone";
		if (device instanceof PcBlockEntity) return "pc";
		if (device instanceof RouterBlockEntity) return "router";
		if (device instanceof AccessPointBlockEntity) return "ap";
		if (device instanceof CloudBlockEntity) return "cloud";
		return "switch";
	}

	public static JsonObject state(NetworkDeviceBlockEntity device) {
		JsonObject s = new JsonObject();
		s.addProperty("kind", kind(device));
		s.addProperty("hostname", device.getHostname());
		s.addProperty("mac", device.getMac());
		if (device instanceof com.redstonetracer.shell.IosCli.Device ios && ios.startup() != null) {
			com.redstonetracer.service.StartupConfig startup = ios.startup();
			if (!startup.isTracked()) startup.adoptLegacy(device, ios.runningConfig());
			JsonObject o = new JsonObject();
			o.addProperty("exists", startup.exists());
			o.addProperty("modified", startup.isModified(device));
			s.add("startup", o);
		}
		if (device instanceof PcBlockEntity pc) PcApp.state(pc, s);
		if (device instanceof PrinterBlockEntity printer) PrinterApp.state(printer, s);
		if (device instanceof IpPhoneBlockEntity phone) PhoneApp.state(phone, s);
		if (device instanceof ServerBlockEntity server) ServerApp.state(server, s);
		if (device instanceof SwitchBlockEntity sw) SwitchApp.state(sw, s);
		if (device instanceof RouterBlockEntity router) RouterApp.state(router, s);
		if (device instanceof LaptopBlockEntity laptop) LaptopApp.state(laptop, s);
		if (device instanceof AccessPointBlockEntity ap) AccessPointApp.state(ap, s);
		if (device instanceof CloudBlockEntity cloud) CloudApp.state(cloud, s);
		return s;
	}
}
