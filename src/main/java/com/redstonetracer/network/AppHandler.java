package com.redstonetracer.network;

import com.google.gson.JsonArray;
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
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.service.Mail;
import com.redstonetracer.service.MailSettings;
import com.redstonetracer.service.NetworkApps;
import com.redstonetracer.service.Printing;
import com.redstonetracer.service.ServerServices;
import com.redstonetracer.service.ServiceHost;
import com.redstonetracer.shell.LinuxShell;
import com.redstonetracer.shell.ServerShell;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class AppHandler {
	private AppHandler() {}

	private static final String NAME = "[A-Za-z0-9][A-Za-z0-9._-]{0,31}";
	private static final int MAX_FILE = 16000;
	private static final int MAX_PAGE = 32000;

	private static final class Reply {
		final JsonObject json = new JsonObject();
		boolean ok = true;
		String message = "";

		Reply fail(String msg) {
			ok = false;
			message = msg;
			return this;
		}

		Reply done(String msg) {
			message = msg;
			return this;
		}
	}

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

	private static String str(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() ? "" : e.getAsString().strip();
	}

	private static String text(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() ? "" : e.getAsString();
	}

	public static int parsePrefix(String mask) {
		String m = mask.startsWith("/") ? mask.substring(1) : mask;
		if (m.matches("\\d{1,2}")) {
			int p = Integer.parseInt(m);
			return p <= 32 ? p : -1;
		}
		return Ipv4.prefixOf(m);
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
		if (device instanceof ServerBlockEntity server && serverAction(server, action, a, r)) return;
		if (device instanceof PrinterBlockEntity printer && printerAction(printer, action, a, r)) return;
		if (device instanceof IpPhoneBlockEntity phone && phoneAction(phone, action, a, r)) return;
		if (device instanceof PcBlockEntity pc && pcAction(pc, action, a, r)) return;
		if (device instanceof RouterBlockEntity router && routerAction(router, action, a, r)) return;
		if (device instanceof SwitchBlockEntity sw && switchAction(sw, action, a, r)) return;
		if (device instanceof LaptopBlockEntity laptop && laptopAction(laptop, action, a, r)) return;
		if (device instanceof AccessPointBlockEntity ap && apAction(ap, action, a, r)) return;
		if (device instanceof CloudBlockEntity cloud && cloudAction(cloud, action, a, r)) return;
		r.fail("This device can't do '" + action + "'.");
	}

	private static boolean pcAction(PcBlockEntity pc, String action, JsonObject a, Reply r) {
		switch (action) {
			case "ipconfig.static" -> ipStatic(pc, a, r);
			case "ipconfig.dhcp" -> {
				List<String> log = new ArrayList<>();
				boolean ok = LinuxShell.requestLease(pc, log);
				if (ok) r.done("DHCP request successful.");
				else r.fail("DHCP request failed: no DHCP server answered." + (pc.isLinkUp(PcBlockEntity.ETH0) ? "" : pc instanceof LaptopBlockEntity
					? " wlan0 isn't connected to a wireless network." : " eth0 has no link."));
			}
			case "browser.get" -> {
				NetworkApps.WebPage page = NetworkApps.httpGet(pc, str(a, "url"));
				JsonObject p = new JsonObject();
				p.addProperty("ok", page.ok());
				p.addProperty("url", page.url());
				p.addProperty("html", page.html());
				r.json.add("page", p);
			}
			case "mail.settings" -> {
				String address = str(a, "address");
				if (!address.isEmpty() && !Mail.isAddress(address)) {
					r.fail("'" + address + "' isn't an email address like bob@office.mc");
					return true;
				}
				pc.setMailSettings(new MailSettings(str(a, "name"), address, str(a, "incoming"), str(a, "outgoing"), str(a, "user"), text(a, "password")));
				r.done("Mail settings saved.");
			}
			case "mail.send" -> {
				NetworkApps.Outcome o = NetworkApps.sendMail(pc, str(a, "to"), str(a, "subject"), clip(text(a, "body"), MAX_FILE));
				r.ok = o.ok();
				r.message = o.message();
			}
			case "mail.receive" -> {
				NetworkApps.Outcome o = NetworkApps.receiveMail(pc);
				r.ok = o.ok();
				r.message = o.message();
			}
			case "mail.delete" -> {
				int i = a.has("index") ? a.get("index").getAsInt() : -1;
				if (i >= 0 && i < pc.getInbox().size()) {
					pc.getInbox().remove(i);
					pc.setChanged();
				}
			}
			case "files.save" -> {
				String name = str(a, "name");
				if (!name.matches(NAME)) {
					r.fail("File names use letters, digits, '.', '_' and '-' (up to 32).");
					return true;
				}
				pc.getFiles().put(name, clip(text(a, "content"), MAX_FILE));
				pc.setChanged();
				r.done("Saved " + name + ".");
			}
			case "files.delete" -> {
				pc.getFiles().remove(str(a, "name"));
				pc.setChanged();
			}
			case "ftp.list", "ftp.get", "ftp.put", "ftp.delete" -> ftp(pc, action, a, r);
			case "print" -> {
				String body = text(a, "body");
				if (body.isBlank()) {
					r.fail("There's nothing to print.");
					return true;
				}
				Printing.Result res = Printing.print(pc, str(a, "printer"), str(a, "title"), clip(body, 20000));
				if (res.ok()) r.done("Sent to the printer: " + res.message() + ".");
				else r.fail(res.message());
			}
			default -> { return false; }
		}
		return true;
	}

	private static boolean printerAction(PrinterBlockEntity printer, String action, JsonObject a, Reply r) {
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

	private static boolean phoneAction(IpPhoneBlockEntity phone, String action, JsonObject a, Reply r) {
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

	private static String clip(String s, int max) {
		return s.length() > max ? s.substring(0, max) : s;
	}

	private static void ipStatic(PcBlockEntity pc, JsonObject a, Reply r) {
		String ip = str(a, "ip"), mask = str(a, "mask"), gw = str(a, "gateway"), dns = str(a, "dns");
		if (ip.isEmpty()) {
			pc.clearAddress();
		} else {
			if (!Ipv4.isValid(ip)) {
				r.fail("'" + ip + "' isn't an IP address.");
				return;
			}
			int prefix = parsePrefix(mask);
			if (prefix <= 0 || prefix > 30) {
				r.fail("'" + mask + "' isn't a valid subnet mask (e.g. 255.255.255.0).");
				return;
			}
			if (!Ipv4.isHostAddress(Ipv4.parse(ip), prefix)) {
				r.fail(ip + " is the network or broadcast address of its subnet.");
				return;
			}
			pc.setAddress(ip, prefix);
		}
		if (!gw.isEmpty()) {
			if (!Ipv4.isValid(gw)) {
				r.fail("'" + gw + "' isn't an IP address.");
				return;
			}
			if (!pc.isOnLink(gw)) {
				r.fail("The gateway " + gw + " must be on this PC's subnet.");
				return;
			}
		}
		pc.setGateway(gw);
		if (!dns.isEmpty() && !Ipv4.isValid(dns)) {
			r.fail("'" + dns + "' isn't an IP address.");
			return;
		}
		pc.setDnsServer(dns);
		r.done("Saved.");
	}

	private static void ftp(PcBlockEntity pc, String action, JsonObject a, Reply r) {
		NetworkApps.FtpLogin login = NetworkApps.ftpLogin(pc, str(a, "server"), str(a, "user"), text(a, "password"));
		if (login.server() == null) {
			r.fail(login.error());
			return;
		}
		ServiceHost server = login.server();
		ServerServices svc = login.svc();
		String name = str(a, "name");
		switch (action) {
			case "ftp.get" -> {
				String content = svc.ftpFiles.get(name);
				if (content == null) {
					r.fail("550 " + name + ": No such file.");
					return;
				}
				pc.getFiles().put(name, content);
				pc.setChanged();
				r.done("226 Transfer complete: downloaded " + name + " (" + content.length() + " bytes).");
			}
			case "ftp.put" -> {
				String content = pc.getFiles().get(name);
				if (content == null) {
					r.fail("local: " + name + ": No such file.");
					return;
				}
				svc.ftpFiles.put(name, content);
				server.servicesChanged();
				r.done("226 Transfer complete: uploaded " + name + " (" + content.length() + " bytes).");
			}
			case "ftp.delete" -> {
				if (svc.ftpFiles.remove(name) == null) {
					r.fail("550 " + name + ": No such file.");
					return;
				}
				server.servicesChanged();
				r.done("250 Delete operation successful.");
			}
			default -> r.done("230 Login successful. " + svc.ftpFiles.size() + " file(s) on " + server.serviceHostName(str(a, "server")) + ".");
		}
		JsonArray names = new JsonArray();
		svc.ftpFiles.keySet().forEach(names::add);
		r.json.add("ftpFiles", names);
	}

	private static boolean serverAction(ServerBlockEntity s, String action, JsonObject a, Reply r) {
		ServerServices svc = s.services();
		switch (action) {
			case "service.set" -> {
				boolean on = a.has("running") && a.get("running").getAsBoolean();
				String error = ServerShell.setRunning(s, str(a, "service"), on);
				if (error != null) r.fail("Can't start: " + error + ".");
			}
			case "dhcp.pool.add" -> {
				String network = str(a, "network");
				int prefix = parsePrefix(str(a, "mask"));
				if (!Ipv4.isValid(network) || prefix <= 0 || prefix > 30) {
					r.fail("Enter a network address and a subnet mask, e.g. 192.168.1.0 and 255.255.255.0.");
					return true;
				}
				network = Ipv4.format(Ipv4.network(Ipv4.parse(network), prefix));
				String dns = str(a, "dns");
				if (!dns.isEmpty() && !Ipv4.isValid(dns)) {
					r.fail("'" + dns + "' isn't an IP address.");
					return true;
				}
				String error = ServerShell.validatePool(network, prefix, str(a, "start"), str(a, "end"), str(a, "gateway"));
				if (error != null) {
					r.fail(error);
					return true;
				}
				s.putPool(new ServerBlockEntity.DhcpPool(network, prefix, str(a, "start"), str(a, "end"), str(a, "gateway"), dns));
				r.done("Pool for " + network + "/" + prefix + " saved.");
			}
			case "dhcp.pool.del" -> s.removePool(str(a, "network"), a.has("prefix") ? a.get("prefix").getAsInt() : -1);
			case "dns.add" -> {
				String error = ServerShell.addDnsRecord(s, str(a, "name"), str(a, "ip"));
				if (error != null) r.fail(error);
			}
			case "dns.del" -> {
				svc.dnsRecords.remove(str(a, "name"));
				s.setChanged();
			}
			case "http.save" -> {
				String name = str(a, "name");
				if (!name.matches(NAME)) {
					r.fail("Page names use letters, digits, '.', '_' and '-', e.g. about.html");
					return true;
				}
				svc.webPages.put(name, clip(text(a, "html"), MAX_PAGE));
				s.setChanged();
				r.done("Saved " + name + ".");
			}
			case "http.delete" -> {
				svc.webPages.remove(str(a, "name"));
				s.setChanged();
			}
			case "mail.domain" -> {
				String domain = NetworkApps.normalizeName(str(a, "domain"));
				if (!domain.isEmpty() && !domain.matches("[a-z0-9.-]+")) {
					r.fail("'" + domain + "' isn't a domain name.");
					return true;
				}
				svc.mailDomain = domain;
				if (domain.isEmpty()) svc.mailRunning = false;
				s.setChanged();
				r.done("Domain set.");
			}
			case "mail.user.add", "ftp.user.add" -> {
				String user = str(a, "user");
				if (!user.matches("[A-Za-z0-9._-]{1,32}")) {
					r.fail("User names use letters, digits, '.', '_' and '-'.");
					return true;
				}
				(action.startsWith("mail") ? svc.mailUsers : svc.ftpUsers).put(user, text(a, "password"));
				s.setChanged();
				r.done("User " + user + " saved.");
			}
			case "mail.user.del" -> {
				svc.mailUsers.remove(str(a, "user"));
				svc.mailboxes.remove(str(a, "user"));
				s.setChanged();
			}
			case "ftp.user.del" -> {
				svc.ftpUsers.remove(str(a, "user"));
				s.setChanged();
			}
			case "ftp.file.del" -> {
				svc.ftpFiles.remove(str(a, "name"));
				s.setChanged();
			}
			default -> { return false; }
		}
		return true;
	}

	private static boolean routerAction(RouterBlockEntity router, String action, JsonObject a, Reply r) {
		switch (action) {
			case "router.iface" -> {
				int port = a.has("port") ? a.get("port").getAsInt() : -1;
				if (port < 0 || port >= router.ifaceCount()) return true;
				String ip = str(a, "ip"), helper = str(a, "helper");
				RouterBlockEntity.Interface self = router.iface(port);
				if (self.isSub()) {
					int vlan = a.has("vlan") ? a.get("vlan").getAsInt() : 0;
					if (vlan < 1 || vlan > 4094) {
						r.fail("Enter the VLAN this sub-interface carries (1-4094).");
						return true;
					}
					for (int i = RouterBlockEntity.PORTS; i < router.ifaceCount(); i++) {
						if (i != port && router.iface(i).port == self.port && router.iface(i).vlan == vlan) {
							r.fail("VLAN " + vlan + " is already used by " + router.ifaceName(i) + ".");
							return true;
						}
					}
					router.setVlan(port, vlan);
				}
				if (a.has("nat")) {
					try {
						router.setNat(port, RouterBlockEntity.NatSide.valueOf(str(a, "nat")));
					} catch (IllegalArgumentException ignored) {
					}
				}
				if (ip.isEmpty()) {
					router.clearAddress(port);
				} else {
					int prefix = parsePrefix(str(a, "mask"));
					if (!Ipv4.isValid(ip) || prefix <= 0 || prefix > 30) {
						r.fail("Enter an IP address and subnet mask, e.g. 192.168.1.1 and 255.255.255.0.");
						return true;
					}
					if (!Ipv4.isHostAddress(Ipv4.parse(ip), prefix)) {
						r.fail(ip + " is the network or broadcast address of its subnet.");
						return true;
					}
					for (int other = 0; other < router.ifaceCount(); other++) {
						RouterBlockEntity.Interface o = router.iface(other);
						if (other != port && o.hasAddress() && (Ipv4.inSubnet(ip, o.ip, o.prefix) || Ipv4.inSubnet(o.ip, ip, prefix))) {
							r.fail(ip + "/" + prefix + " overlaps with " + router.ifaceName(other) + " (" + o.ip + "/" + o.prefix + ").");
							return true;
						}
					}
					router.setAddress(port, ip, prefix);
				}
				if (!helper.isEmpty() && !Ipv4.isValid(helper)) {
					r.fail("'" + helper + "' isn't an IP address.");
					return true;
				}
				router.setHelper(port, helper);
				if (RouterBlockEntity.isSerial(port)) {
					if (a.has("encap")) router.setEncapsulation(port, str(a, "encap").equals("ppp") ? "ppp" : "hdlc");
					if (a.has("clock")) {
						String c = str(a, "clock");
						int rate = 0;
						if (!c.isEmpty()) {
							try {
								rate = Integer.parseInt(c);
							} catch (NumberFormatException e) {
								rate = -1;
							}
							final int fr = rate;
							if (java.util.Arrays.stream(com.redstonetracer.shell.RouterCli.CLOCK_RATES).noneMatch(x -> x == fr)) {
								r.fail("Pick a standard clock rate, e.g. 64000 or 128000.");
								return true;
							}
						}
						if (rate > 0 && router.serialRole(port).equals("DTE")) {
							r.fail("This end of the cable is the DTE. Set the clock rate on the DCE end.");
							return true;
						}
						router.setClockRate(port, rate);
					}
				}
				router.setShutdown(port, !(a.has("up") && a.get("up").getAsBoolean()));
				r.done(router.fullIfaceName(port) + " saved.");
			}
			case "router.route.add" -> {
				String network = str(a, "network"), next = str(a, "nextHop");
				int prefix = parsePrefix(str(a, "mask"));
				if (!Ipv4.isValid(network) || prefix < 0 || !Ipv4.isValid(next)) {
					r.fail("Enter a network, a mask and a next hop, e.g. 10.0.2.0, 255.255.255.0, 10.0.0.2.");
					return true;
				}
				network = Ipv4.format(Ipv4.network(Ipv4.parse(network), prefix));
				router.addStaticRoute(new RouterBlockEntity.StaticRoute(network, prefix, next));
				r.done("Route to " + network + "/" + prefix + " via " + next + " added.");
			}
			case "router.route.del" -> router.removeStaticRoute(new RouterBlockEntity.StaticRoute(str(a, "network"),
				a.has("prefix") ? a.get("prefix").getAsInt() : -1, str(a, "nextHop")));
			case "router.subif.add" -> {
				int port = a.has("port") ? a.get("port").getAsInt() : -1;
				int vlan = a.has("vlan") ? a.get("vlan").getAsInt() : -1;
				if (port < 0 || port >= RouterBlockEntity.GIG_PORTS || vlan < 1 || vlan > 4094) {
					r.fail("Pick a port and a VLAN from 1 to 4094.");
					return true;
				}
				if (router.parseInterface("g0/" + port + "." + vlan, false) >= 0) {
					r.fail("Gi0/" + port + "." + vlan + " already exists.");
					return true;
				}
				for (int i = RouterBlockEntity.PORTS; i < router.ifaceCount(); i++) {
					if (router.iface(i).port == port && router.iface(i).vlan == vlan) {
						r.fail("VLAN " + vlan + " is already used by " + router.ifaceName(i) + ".");
						return true;
					}
				}
				int index = router.parseInterface("g0/" + port + "." + vlan, true);
				router.setVlan(index, vlan);
				r.json.addProperty("created", index);
				r.done("Created Gi0/" + port + "." + vlan + " (802.1Q VLAN " + vlan + "). Give it an address, and make the switch port a trunk.");
			}
			case "router.subif.del" -> {
				int index = a.has("index") ? a.get("index").getAsInt() : -1;
				if (!router.removeSubInterface(index)) r.fail("That isn't a sub-interface.");
				else r.done("Sub-interface deleted.");
			}
			case "router.nat.pat" -> {
				String network = str(a, "network");
				int prefix = parsePrefix(str(a, "mask"));
				int out = router.parseInterface(str(a, "iface"));
				if (!Ipv4.isValid(network) || prefix < 0 || out < 0) {
					r.fail("Enter the inside network and mask (e.g. 192.168.1.0, 255.255.255.0) and pick the outside interface.");
					return true;
				}
				if (router.ipOn(out) == null) {
					r.fail(router.ifaceName(out) + " has no address yet: give it the public address from your ISP (the cloud) first.");
					return true;
				}
				network = Ipv4.format(Ipv4.network(Ipv4.parse(network), prefix));
				String wildcard = Ipv4.format(~Ipv4.maskOf(prefix));
				router.removeAcl(1);
				router.addAclEntry(1, new RouterBlockEntity.AclEntry(true, network, wildcard));
				router.addNatOverload(new RouterBlockEntity.NatOverload(1, router.ifaceName(out)));
				router.setNat(out, RouterBlockEntity.NatSide.OUTSIDE);
				List<String> inside = new ArrayList<>();
				for (int i = 0; i < router.ifaceCount(); i++) {
					RouterBlockEntity.Interface iface = router.iface(i);
					if (i != out && iface.hasAddress() && Ipv4.inSubnet(iface.ip, network, prefix)) {
						router.setNat(i, RouterBlockEntity.NatSide.INSIDE);
						inside.add(router.ifaceName(i));
					}
				}
				r.done("NAT overload on: " + network + "/" + prefix + " shares " + router.ipOn(out) + ". Inside: "
					+ (inside.isEmpty() ? "(none yet: set 'NAT: inside' on the LAN interface)" : String.join(", ", inside))
					+ ", outside: " + router.ifaceName(out) + ".");
			}
			case "router.nat.pat.del" -> {
				int acl = a.has("acl") ? a.get("acl").getAsInt() : -1;
				if (router.removeNatOverload(acl)) r.done("NAT overload removed.");
			}
			case "router.nat.static.add" -> {
				String local = str(a, "local"), global = str(a, "global");
				if (!Ipv4.isValid(local) || !Ipv4.isValid(global)) {
					r.fail("Enter the inside address and the public address, e.g. 192.168.1.10 and 203.0.113.10.");
					return true;
				}
				router.addStaticNat(new RouterBlockEntity.StaticNat(local, global));
				r.done(local + " is now reachable from the Internet as " + global + ".");
			}
			case "router.nat.static.del" -> router.removeStaticNat(new RouterBlockEntity.StaticNat(str(a, "local"), str(a, "global")));
			case "router.nat.clear" -> router.clearTranslations();
			default -> { return false; }
		}
		return true;
	}

	private static int intArg(JsonObject a, String key, int fallback) {
		try {
			return a.has(key) ? Integer.parseInt(str(a, key)) : fallback;
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private static boolean switchAction(SwitchBlockEntity sw, String action, JsonObject a, Reply r) {
		switch (action) {
			case "switch.port" -> {
				int port = intArg(a, "port", -1);
				if (port < 0 || port >= SwitchBlockEntity.PORTS) return true;
				boolean trunk = bool(a, "trunk");
				int access = intArg(a, "access", sw.getAccessVlan(port));
				int nativeVlan = intArg(a, "native", sw.getNativeVlan(port));
				int voice = intArg(a, "voice", sw.getVoiceVlan(port));
				if (voice < 0 || voice > SwitchBlockEntity.MAX_VLAN) {
					r.fail("Voice VLAN ids go from 1 to " + SwitchBlockEntity.MAX_VLAN + " (0 = none).");
					return true;
				}
				if (voice != sw.getVoiceVlan(port)) sw.setVoiceVlan(port, voice);
				if (access < 1 || access > SwitchBlockEntity.MAX_VLAN || nativeVlan < 1 || nativeVlan > SwitchBlockEntity.MAX_VLAN) {
					r.fail("VLAN ids go from 1 to " + SwitchBlockEntity.MAX_VLAN + ".");
					return true;
				}
				sw.setTrunk(port, trunk);
				if (access != sw.getAccessVlan(port)) sw.setAccessVlan(port, access);
				if (nativeVlan != sw.getNativeVlan(port)) sw.setNativeVlan(port, nativeVlan);
				r.done(sw.fullPortName(port) + (trunk ? ": trunk (native VLAN " + nativeVlan + ")" : ": access, VLAN " + access) + ".");
			}
			case "switch.vlan.add" -> {
				int id = intArg(a, "id", -1);
				String name = str(a, "name");
				if (id < 1 || id > SwitchBlockEntity.MAX_VLAN) {
					r.fail("VLAN ids go from 1 to " + SwitchBlockEntity.MAX_VLAN + ".");
					return true;
				}
				if (name.length() > 32 || (!name.isEmpty() && !name.matches("[A-Za-z0-9_.-]+"))) {
					r.fail("VLAN names use letters, digits, '-', '_' and '.', up to 32 characters.");
					return true;
				}
				sw.createVlan(id);
				if (!name.isEmpty()) sw.nameVlan(id, name);
				r.done("VLAN " + id + " (" + sw.getVlans().get(id) + ") saved.");
			}
			case "switch.vlan.del" -> {
				int id = intArg(a, "id", -1);
				if (id == 1) r.fail("VLAN 1 is the default VLAN and can't be deleted.");
				else if (sw.deleteVlan(id)) r.done("VLAN " + id + " deleted. Ports still assigned to it are inactive.");
			}
			default -> { return false; }
		}
		return true;
	}

	private static boolean bool(JsonObject a, String key) {
		JsonElement e = a.get(key);
		return e != null && !e.isJsonNull() && e.getAsBoolean();
	}

	private static boolean laptopAction(LaptopBlockEntity laptop, String action, JsonObject a, Reply r) {
		switch (action) {
			case "wifi.scan" -> {
				JsonArray list = new JsonArray();
				for (LaptopBlockEntity.ScanResult n : laptop.scan()) {
					JsonObject o = new JsonObject();
					o.addProperty("ssid", n.ssid());
					o.addProperty("secured", n.secured());
					o.addProperty("signal", n.signal());
					list.add(o);
				}
				r.json.add("networks", list);
				r.done(list.isEmpty() ? "No wireless networks in range (access points reach " + AccessPointBlockEntity.RANGE + " blocks)."
					: list.size() + " network" + (list.size() == 1 ? "" : "s") + " found.");
			}
			case "wifi.join" -> {
				String error = laptop.joinNetwork(str(a, "ssid"), text(a, "password"));
				if (error != null) {
					r.fail(error);
				} else if (laptop.hasAddress() && !laptop.isDynamic()) {
					r.done("Connected to " + str(a, "ssid") + ". Keeping the static address " + laptop.getIpAddress() + ".");
				} else if (LinuxShell.requestLease(laptop, new ArrayList<>())) {
					r.done("Connected to " + str(a, "ssid") + " and got " + laptop.getIpAddress() + " by DHCP.");
				} else {
					r.done("Connected to " + str(a, "ssid") + ", but no DHCP server answered. Set a static address or try Get IP again.");
				}
			}
			case "wifi.leave" -> {
				laptop.leaveNetwork();
				r.done("Disconnected.");
			}
			default -> { return false; }
		}
		return true;
	}

	private static boolean apAction(AccessPointBlockEntity ap, String action, JsonObject a, Reply r) {
		if (!action.equals("ap.wifi")) return false;
		String ssid = str(a, "ssid"), password = text(a, "password");
		if (ssid.isEmpty() || ssid.length() > 32) {
			r.fail("The SSID (network name) must be 1 to 32 characters.");
			return true;
		}
		if (!password.isEmpty() && (password.length() < 8 || password.length() > 63)) {
			r.fail("WPA2 passphrases are 8 to 63 characters (or leave it empty for an open network).");
			return true;
		}
		ap.setWireless(ssid, password);
		ap.setRadioEnabled(!a.has("radio") || bool(a, "radio"));
		r.done("Wireless settings saved. Laptops on the old settings have to join again.");
		return true;
	}

	private static boolean cloudAction(CloudBlockEntity cloud, String action, JsonObject a, Reply r) {
		switch (action) {
			case "cloud.dns.add" -> {
				String name = NetworkApps.normalizeName(str(a, "name")), ip = str(a, "ip");
				if (!name.matches("[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+") || !Ipv4.isValid(ip)) {
					r.fail("Enter a name like www.myoffice.com and a public IP address.");
					return true;
				}
				if (Ipv4.isPrivate(ip)) {
					r.fail(ip + " is a private address: nobody on the Internet could reach it. Use the public address from your router's static NAT.");
					return true;
				}
				cloud.putDnsRecord(name, ip);
				r.done(name + " -> " + ip + " added to the public DNS.");
			}
			case "cloud.dns.del" -> cloud.removeDnsRecord(str(a, "name"));
			default -> { return false; }
		}
		return true;
	}

	private static JsonObject map(Map<String, String> m) {
		JsonObject o = new JsonObject();
		m.forEach(o::addProperty);
		return o;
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

		if (device instanceof PcBlockEntity pc) {
			s.addProperty("ip", pc.getIpAddress());
			s.addProperty("mask", pc.hasAddress() ? Ipv4.format(Ipv4.maskOf(pc.getPrefixLength())) : "");
			s.addProperty("gateway", pc.getGateway());
			s.addProperty("dns", pc.getDnsServer());
			s.addProperty("dhcp", pc.isDynamic());
			s.addProperty("link", pc.isLinkUp(PcBlockEntity.ETH0));
			s.addProperty("portUp", pc.isPortEnabled(PcBlockEntity.ETH0));
			s.addProperty("cable", pc.link(PcBlockEntity.ETH0) != null);
			s.addProperty("speed", pc.linkSpeed(PcBlockEntity.ETH0));
			String cableProblem = pc.cableProblem(PcBlockEntity.ETH0);
			s.addProperty("cableProblem", cableProblem == null ? "" : cableProblem);
			s.addProperty("maxSpeed", pc.portSpeed(PcBlockEntity.ETH0));
			s.add("files", map(pc.getFiles()));
			MailSettings m = pc.getMailSettings();
			JsonObject mail = new JsonObject();
			mail.addProperty("name", m.name());
			mail.addProperty("address", m.address());
			mail.addProperty("incoming", m.incoming());
			mail.addProperty("outgoing", m.outgoing());
			mail.addProperty("user", m.user());
			mail.addProperty("password", m.password());
			s.add("mail", mail);
			JsonArray inbox = new JsonArray();
			for (Mail msg : pc.getInbox()) {
				JsonObject o = new JsonObject();
				o.addProperty("from", msg.from());
				o.addProperty("to", msg.to());
				o.addProperty("subject", msg.subject());
				o.addProperty("body", msg.body());
				o.addProperty("sent", msg.sent());
				inbox.add(o);
			}
			s.add("inbox", inbox);
		}

		if (device instanceof PrinterBlockEntity printer) {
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

		if (device instanceof IpPhoneBlockEntity phone) {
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

		if (device instanceof ServerBlockEntity server) {
			ServerServices svc = server.services();
			JsonObject services = new JsonObject();

			JsonObject dhcp = new JsonObject();
			dhcp.addProperty("running", server.isDhcpRunning());
			JsonArray pools = new JsonArray();
			for (ServerBlockEntity.DhcpPool p : server.getPools()) {
				JsonObject o = new JsonObject();
				o.addProperty("network", p.network());
				o.addProperty("prefix", p.prefix());
				o.addProperty("start", p.rangeStart());
				o.addProperty("end", p.rangeEnd());
				o.addProperty("gateway", p.router());
				o.addProperty("dns", p.dns());
				o.addProperty("leased", server.getLeases().values().stream().filter(l -> p.covers(l.ip())).count());
				pools.add(o);
			}
			dhcp.add("pools", pools);
			services.add("dhcp", dhcp);

			JsonObject dns = new JsonObject();
			dns.addProperty("running", svc.dnsRunning);
			dns.add("records", map(svc.dnsRecords));
			services.add("dns", dns);

			JsonObject http = new JsonObject();
			http.addProperty("running", svc.httpRunning);
			http.add("pages", map(svc.webPages));
			services.add("http", http);

			JsonObject mail = new JsonObject();
			mail.addProperty("running", svc.mailRunning);
			mail.addProperty("domain", svc.mailDomain);
			mail.add("users", map(svc.mailUsers));
			JsonObject waiting = new JsonObject();
			svc.mailboxes.forEach((u, list) -> waiting.addProperty(u, list.size()));
			mail.add("waiting", waiting);
			services.add("mail", mail);

			JsonObject ftp = new JsonObject();
			ftp.addProperty("running", svc.ftpRunning);
			ftp.add("users", map(svc.ftpUsers));
			JsonArray files = new JsonArray();
			svc.ftpFiles.keySet().forEach(files::add);
			ftp.add("files", files);
			services.add("ftp", ftp);

			s.add("services", services);
		}

		if (device instanceof SwitchBlockEntity sw) {
			JsonArray ports = new JsonArray();
			for (int port = 0; port < SwitchBlockEntity.PORTS; port++) {
				JsonObject o = new JsonObject();
				o.addProperty("port", port);
				o.addProperty("name", sw.fullPortName(port));
				o.addProperty("up", sw.isPortEnabled(port));
				o.addProperty("link", sw.isLinkUp(port));
				o.addProperty("cable", sw.link(port) != null);
				int finalPort = port;
				o.addProperty("macs", sw.getMacTable().values().stream().filter(e -> e.port() == finalPort).count());
				o.addProperty("trunk", sw.isTrunk(port));
				o.addProperty("access", sw.getAccessVlan(port));
				o.addProperty("native", sw.getNativeVlan(port));
				o.addProperty("inactive", sw.isInactive(port));
				o.addProperty("voice", sw.getVoiceVlan(port));
				o.addProperty("speed", sw.linkSpeed(port));
				String cableProblem = sw.cableProblem(port);
				o.addProperty("cableProblem", cableProblem == null ? "" : cableProblem);
				o.addProperty("gig", SwitchBlockEntity.isGigabit(port));
				o.addProperty("short", sw.portName(port));
				ports.add(o);
			}
			s.add("ports", ports);
			JsonArray vlans = new JsonArray();
			sw.getVlans().forEach((id, name) -> {
				JsonObject o = new JsonObject();
				o.addProperty("id", id);
				o.addProperty("name", name);
				int members = 0;
				for (int p = 0; p < SwitchBlockEntity.PORTS; p++) if (!sw.isTrunk(p) && sw.getAccessVlan(p) == id) members++;
				o.addProperty("ports", members);
				vlans.add(o);
			});
			s.add("vlans", vlans);
		}

		if (device instanceof RouterBlockEntity router) {
			JsonArray ifaces = new JsonArray();
			for (int index = 0; index < router.ifaceCount(); index++) {
				RouterBlockEntity.Interface i = router.iface(index);
				JsonObject o = new JsonObject();
				o.addProperty("port", index);
				o.addProperty("physical", i.port);
				o.addProperty("sub", i.sub);
				o.addProperty("vlan", i.vlan);
				o.addProperty("name", router.fullIfaceName(index));
				o.addProperty("short", router.ifaceName(index));
				o.addProperty("ip", i.ip);
				o.addProperty("mask", i.hasAddress() ? Ipv4.format(Ipv4.maskOf(i.prefix)) : "");
				o.addProperty("up", !i.shutdown);
				o.addProperty("parentUp", !router.iface(i.port).shutdown);
				o.addProperty("link", router.isLinkUp(i.port));
				o.addProperty("cable", router.link(i.port) != null);
				o.addProperty("speed", router.linkSpeed(i.port));
				o.addProperty("helper", i.helper);
				o.addProperty("nat", i.nat.name());
				o.addProperty("mac", router.macOn(index));
				if (RouterBlockEntity.isSerial(index)) {
					o.addProperty("serial", true);
					o.addProperty("role", router.serialRole(index));
					o.addProperty("clock", i.clockRate);
					o.addProperty("encap", i.encapsulation);
					String problem = router.physicalPeer(index) != null ? router.cableProblem(index) : null;
					o.addProperty("problem", problem == null ? "" : problem);
				}
				ifaces.add(o);
			}
			s.add("interfaces", ifaces);
			JsonObject nat = new JsonObject();
			JsonArray overloads = new JsonArray();
			for (RouterBlockEntity.NatOverload n : router.getNatOverloads()) {
				JsonObject o = new JsonObject();
				o.addProperty("acl", n.acl());
				o.addProperty("iface", n.iface());
				List<String> lines = new ArrayList<>();
				for (RouterBlockEntity.AclEntry e : router.getAccessLists().getOrDefault(n.acl(), List.of())) {
					lines.add((e.permit() ? "permit " : "deny ") + e.describe());
				}
				o.addProperty("acl_text", lines.isEmpty() ? "(access list " + n.acl() + " is empty)" : String.join(", ", lines));
				overloads.add(o);
			}
			nat.add("overload", overloads);
			JsonArray statics = new JsonArray();
			for (RouterBlockEntity.StaticNat n : router.getStaticNats()) {
				JsonObject o = new JsonObject();
				o.addProperty("local", n.local());
				o.addProperty("global", n.global());
				statics.add(o);
			}
			nat.add("static", statics);
			JsonArray translations = new JsonArray();
			for (RouterBlockEntity.NatEntry e : router.getTranslations().reversed()) {
				translations.add(e.local() + " -> " + e.global() + "  talking to " + e.outside() + (e.isStatic() ? "  (static)" : ""));
			}
			nat.add("translations", translations);
			s.add("nat", nat);
			JsonArray routes = new JsonArray();
			for (RouterBlockEntity.StaticRoute rt : router.getStaticRoutes()) {
				JsonObject o = new JsonObject();
				o.addProperty("network", rt.network());
				o.addProperty("prefix", rt.prefix());
				o.addProperty("mask", Ipv4.format(Ipv4.maskOf(rt.prefix())));
				o.addProperty("nextHop", rt.nextHop());
				o.addProperty("usable", router.isUsable(rt));
				routes.add(o);
			}
			s.add("routes", routes);
		}

		if (device instanceof LaptopBlockEntity laptop) {
			JsonObject wifi = new JsonObject();
			AccessPointBlockEntity ap = laptop.associatedAccessPoint();
			wifi.addProperty("ssid", laptop.getSsid());
			wifi.addProperty("joined", laptop.isJoined());
			wifi.addProperty("connected", ap != null);
			wifi.addProperty("signal", ap == null ? 0 : laptop.signalTo(ap));
			s.add("wifi", wifi);
		}

		if (device instanceof AccessPointBlockEntity ap) {
			JsonObject o = new JsonObject();
			o.addProperty("ssid", ap.getSsid());
			o.addProperty("password", ap.getPassword());
			o.addProperty("radio", ap.isRadioEnabled());
			o.addProperty("ethernetUp", ap.isPortEnabled(AccessPointBlockEntity.ETHERNET));
			o.addProperty("cable", ap.link(AccessPointBlockEntity.ETHERNET) != null);
			o.addProperty("link", ap.isLinkUp(AccessPointBlockEntity.ETHERNET));
			o.addProperty("range", AccessPointBlockEntity.RANGE);
			JsonArray clients = new JsonArray();
			for (LaptopBlockEntity laptop : ap.connectedClients()) {
				clients.add(laptop.getHostname() + (laptop.hasAddress() ? "  " + laptop.getIpAddress() : "  (no IP address)")
					+ "  signal " + laptop.signalTo(ap) + "%");
			}
			o.add("clients", clients);
			s.add("ap", o);
		}

		if (device instanceof CloudBlockEntity cloud) {
			JsonArray ports = new JsonArray();
			for (int port = 0; port < CloudBlockEntity.PORTS; port++) {
				JsonObject o = new JsonObject();
				o.addProperty("port", port);
				o.addProperty("gateway", CloudBlockEntity.gatewayOn(port));
				o.addProperty("customer", CloudBlockEntity.customerAddressOn(port));
				o.addProperty("cable", cloud.link(port) != null);
				o.addProperty("link", cloud.isLinkUp(port));
				NetworkDeviceBlockEntity peer = cloud.peerDevice(port);
				o.addProperty("peer", peer == null ? "" : peer.getHostname() + " " + peer.portName(cloud.link(port).peerPort()));
				ports.add(o);
			}
			s.add("cloudPorts", ports);
			s.add("builtIn", map(CloudBlockEntity.builtInRecords()));
			s.add("records", map(cloud.getDnsRecords()));
		}
		return s;
	}
}
