package com.redstonetracer.network.app;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.redstonetracer.block.entity.LaptopBlockEntity;
import com.redstonetracer.block.entity.PcBlockEntity;
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.service.Mail;
import com.redstonetracer.service.MailSettings;
import com.redstonetracer.service.NetworkApps;
import com.redstonetracer.service.Printing;
import com.redstonetracer.service.ServerServices;
import com.redstonetracer.service.ServiceHost;
import com.redstonetracer.shell.LinuxShell;
import java.util.ArrayList;
import java.util.List;
import static com.redstonetracer.network.app.Args.*;

final class PcApp {
	private PcApp() {}

	static boolean handle(PcBlockEntity pc, String action, JsonObject a, Reply r) {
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

	static void state(PcBlockEntity pc, JsonObject s) {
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
}
