package com.redstonetracer.service;

import com.redstonetracer.block.entity.PcBlockEntity;
import com.redstonetracer.block.entity.ServerBlockEntity;
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.net.NetworkSimulator;
import com.redstonetracer.net.PacketTrace;
import com.redstonetracer.net.NetworkSimulator.Connection;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

public final class NetworkApps {
	private NetworkApps() {}

	public enum DnsStatus { OK, NO_SERVER, TIMEOUT, NXDOMAIN }

	public record Resolution(DnsStatus status, @Nullable String ip, String server) {
		public boolean ok() { return status == DnsStatus.OK; }
	}

	public static String normalizeName(String name) {
		String n = name.strip().toLowerCase(Locale.ROOT);
		return n.endsWith(".") ? n.substring(0, n.length() - 1) : n;
	}

	public static Resolution resolve(PcBlockEntity host, String name) {
		return resolve(host, name, host.getDnsServer());
	}

	public static Resolution resolve(PcBlockEntity host, String name, String dnsServer) {
		String n = normalizeName(name);
		if (Ipv4.isValid(n)) return new Resolution(DnsStatus.OK, n, "");
		if (n.equals("localhost")) return new Resolution(DnsStatus.OK, "127.0.0.1", "");
		if (n.equals(host.getHostname().toLowerCase(Locale.ROOT))) {
			return new Resolution(DnsStatus.OK, host.hasAddress() ? host.getIpAddress() : "127.0.1.1", "");
		}
		if (dnsServer.isEmpty()) return new Resolution(DnsStatus.NO_SERVER, null, "");

		Connection c = PacketTrace.force(PacketTrace.Protocol.DNS, () -> NetworkSimulator.connect(host, dnsServer));
		ServerServices svc = c.ok() && c.peer() instanceof ServiceHost h ? h.servicesAt(dnsServer) : null;
		if (svc == null || !svc.dnsRunning) {
			return new Resolution(DnsStatus.TIMEOUT, null, dnsServer);
		}
		String ip = svc.dnsRecords.get(n);
		return ip == null ? new Resolution(DnsStatus.NXDOMAIN, null, dnsServer) : new Resolution(DnsStatus.OK, ip, dnsServer);
	}

	public static String explain(Resolution r, String name) {
		return switch (r.status()) {
			case OK -> name + " is " + r.ip();
			case NO_SERVER -> "No DNS server is configured, so '" + name + "' can't be looked up.";
			case TIMEOUT -> "The DNS server " + r.server() + " didn't answer (is it reachable, and is its DNS service on?).";
			case NXDOMAIN -> "The DNS server " + r.server() + " has no record for '" + name + "'.";
		};
	}

	private record Reach(@Nullable ServiceHost server, @Nullable ServerServices svc, @Nullable String ip, @Nullable String error, boolean dnsFailed) {}

	private static Reach reach(PcBlockEntity host, String name, PacketTrace.Protocol protocol) {
		Resolution r = resolve(host, name);
		if (!r.ok()) return new Reach(null, null, null, explain(r, name), true);
		Connection c = PacketTrace.force(protocol, () -> NetworkSimulator.connect(host, r.ip()));
		return switch (c.status()) {
			case NO_ROUTE -> new Reach(null, null, r.ip(), "Network is unreachable: no route to " + r.ip() + " (check the IP address and default gateway)." + why(c), false);
			case UNREACHABLE, TIMEOUT -> new Reach(null, null, r.ip(), "Connection to " + r.ip() + " timed out." + why(c), false);
			case OK -> {
				ServerServices svc = c.peer() instanceof ServiceHost h ? h.servicesAt(r.ip()) : null;
				yield svc != null
					? new Reach((ServiceHost) c.peer(), svc, r.ip(), null, false)
					: new Reach(null, null, r.ip(), "Connection refused by " + r.ip() + " (it's not a server).", false);
			}
		};
	}

	private static String why(Connection c) {
		return c.reason() == null ? "" : " Why: " + c.reason();
	}

	public record WebPage(boolean ok, String url, String html) {}

	public static WebPage httpGet(PcBlockEntity host, String rawUrl) {
		String url = rawUrl.strip();
		String rest = url.replaceFirst("(?i)^https?://", "");
		int slash = rest.indexOf('/');
		String hostPart = slash < 0 ? rest : rest.substring(0, slash);
		String path = slash < 0 ? "" : rest.substring(slash + 1);
		int colon = hostPart.indexOf(':');
		if (colon >= 0) hostPart = hostPart.substring(0, colon);
		if (path.isEmpty()) path = "index.html";
		String display = "http://" + hostPart + "/" + (path.equals("index.html") ? "" : path);
		if (hostPart.isEmpty()) return new WebPage(false, url, errorPage("Invalid URL", "Type an address like http://192.168.1.10 or http://www.office.mc"));

		Reach reach = reach(host, hostPart, PacketTrace.Protocol.HTTP);
		if (reach.server() == null) {
			String title = reach.dnsFailed() ? "Host Name Unresolved" : "Request Timeout";
			return new WebPage(false, display, errorPage(title, reach.error()));
		}
		ServerServices svc = reach.svc();
		if (!svc.httpRunning) {
			return new WebPage(false, display, errorPage("Server Reset Connection", "The HTTP service on " + reach.ip() + " is turned off."));
		}
		String html = svc.webPages.get(path);
		if (html == null) {
			return new WebPage(false, display, errorPage("404 Not Found", "The page '" + path + "' doesn't exist on " + reach.server().serviceHostName(reach.ip()) + "."));
		}
		return new WebPage(true, display, html);
	}

	private static String errorPage(String title, String detail) {
		return "<html><head><title>" + title + "</title></head><body><h2>" + title + "</h2><p>" + escape(detail) + "</p></body></html>";
	}

	private static String escape(String s) {
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	public record Outcome(boolean ok, String message) {
		static Outcome fail(String message) { return new Outcome(false, message); }
	}

	private static String timestamp(PcBlockEntity host) {
		long t = host.getLevel() == null ? 0 : host.getLevel().getGameTime();
		long day = t / 24000 + 1;
		long inDay = t % 24000;
		long hours = (inDay / 1000 + 6) % 24;
		long minutes = (inDay % 1000) * 60 / 1000;
		return String.format("Day %d %02d:%02d", day, hours, minutes);
	}

	public static Outcome sendMail(PcBlockEntity host, String to, String subject, String body) {
		MailSettings m = host.getMailSettings();
		if (!m.isComplete()) return Outcome.fail("Set up your email account first (Settings).");
		if (!Mail.isAddress(to)) return Outcome.fail("'" + to + "' isn't an email address like bob@office.mc");

		Reach reach = reach(host, m.outgoing(), PacketTrace.Protocol.MAIL);
		if (reach.server() == null) return Outcome.fail("Outgoing server: " + reach.error());
		if (!(reach.server() instanceof ServerBlockEntity smtp)) return Outcome.fail("Outgoing server " + m.outgoing() + " has no email service running.");
		ServerServices svc = smtp.services();
		if (!svc.mailRunning) return Outcome.fail("Outgoing server " + m.outgoing() + " has no email service running.");
		if (!m.password().equals(svc.mailUsers.get(m.user()))) return Outcome.fail("The outgoing server rejected user '" + m.user() + "' (wrong user or password).");

		String from = m.name().isEmpty() ? m.address() : m.name() + " <" + m.address() + ">";
		Mail mail = new Mail(from, to, subject.isEmpty() ? "(no subject)" : subject, body, timestamp(host));
		String domain = Mail.domain(to).toLowerCase(Locale.ROOT);
		String user = Mail.user(to);

		ServerBlockEntity destination;
		if (domain.equalsIgnoreCase(svc.mailDomain)) {
			destination = smtp;
		} else {
			Reach relay = reach(smtp, domain, PacketTrace.Protocol.MAIL);
			if (relay.server() == null) return Outcome.fail("The mail server couldn't deliver to " + domain + ": " + relay.error());
			if (!(relay.server() instanceof ServerBlockEntity dest)) return Outcome.fail("The server at " + relay.ip() + " doesn't accept mail for " + domain + ".");
			destination = dest;
			ServerServices dst = destination.services();
			if (!dst.mailRunning || !domain.equalsIgnoreCase(dst.mailDomain)) {
				return Outcome.fail("The server at " + relay.ip() + " doesn't accept mail for " + domain + ".");
			}
		}
		if (!destination.services().mailUsers.containsKey(user)) return Outcome.fail("Recipient unknown: there's no user '" + user + "' on " + domain + ".");
		destination.services().mailbox(user).add(mail);
		destination.setChanged();
		return new Outcome(true, "Send Success.");
	}

	public static Outcome receiveMail(PcBlockEntity host) {
		MailSettings m = host.getMailSettings();
		if (!m.isComplete()) return Outcome.fail("Set up your email account first (Settings).");
		Reach reach = reach(host, m.incoming(), PacketTrace.Protocol.MAIL);
		if (reach.server() == null) return Outcome.fail("Incoming server: " + reach.error());
		ServerServices svc = reach.svc();
		if (!svc.mailRunning) return Outcome.fail("Incoming server " + m.incoming() + " has no email service running.");
		if (!m.password().equals(svc.mailUsers.get(m.user()))) return Outcome.fail("The incoming server rejected user '" + m.user() + "' (wrong user or password).");
		List<Mail> waiting = svc.mailbox(m.user());
		int count = waiting.size();
		host.getInbox().addAll(0, waiting.reversed());
		waiting.clear();
		reach.server().servicesChanged();
		host.setChanged();
		return new Outcome(true, count == 0 ? "Receive Mail Success. No new mail." : "Receive Mail Success. " + count + " new message" + (count == 1 ? "." : "s."));
	}

	public record FtpLogin(@Nullable ServiceHost server, @Nullable ServerServices svc, String error) {}

	public static FtpLogin ftpLogin(PcBlockEntity host, String serverName, String user, String password) {
		Reach reach = reach(host, serverName, PacketTrace.Protocol.FTP);
		if (reach.server() == null) return new FtpLogin(null, null, reach.error());
		ServerServices svc = reach.svc();
		if (!svc.ftpRunning) return new FtpLogin(null, null, "ftp: connect: Connection refused (FTP is off on " + reach.ip() + ").");
		if (!password.equals(svc.ftpUsers.get(user))) return new FtpLogin(null, null, "530 Login incorrect.");
		return new FtpLogin(reach.server(), svc, "");
	}
}
