package com.redstonetracer.network.app;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.redstonetracer.block.entity.ServerBlockEntity;
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.service.NetworkApps;
import com.redstonetracer.service.ServerServices;
import com.redstonetracer.shell.ServerShell;
import static com.redstonetracer.network.app.Args.*;

final class ServerApp {
	private ServerApp() {}

	static boolean handle(ServerBlockEntity s, String action, JsonObject a, Reply r) {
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

	static void state(ServerBlockEntity server, JsonObject s) {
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
}
