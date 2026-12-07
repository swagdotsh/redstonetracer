package com.redstonetracer.shell;

import com.redstonetracer.block.entity.ServerBlockEntity;
import com.redstonetracer.block.entity.ServerBlockEntity.DhcpPool;
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.net.Mac;
import com.redstonetracer.service.NetworkApps;
import com.redstonetracer.service.ServerServices;
import java.util.ArrayList;
import java.util.List;

public final class ServerShell {
	private ServerShell() {}

	private static final String SERVICE = "isc-dhcp-server";

	public static ShellResult execute(ServerBlockEntity server, String rawLine) {
		String line = rawLine.strip();
		String[] args = line.split("\\s+");
		List<String> out = new ArrayList<>();
		switch (args[0]) {
			case "dhcp" -> dhcp(server, args, out);
			case "dns" -> dns(server, args, out);
			case "systemctl" -> systemctl(server, args, out);
			case "help" -> {
				ShellResult base = LinuxShell.execute(server, line);
				out.addAll(base.lines());
				out.add("");
				out.add("Server commands:");
				out.add("  dhcp help                            configure the DHCP server");
				out.add("  dns help                             configure the DNS server");
				out.add("  systemctl start|stop|status <service>");
				out.add("      services: isc-dhcp-server, bind9, apache2, postfix, vsftpd");
				out.add("Web pages, email accounts and FTP users are set up in the Services tab.");
			}
			default -> {
				return LinuxShell.execute(server, line);
			}
		}
		return ShellResult.of(out);
	}

	private static void dhcp(ServerBlockEntity s, String[] args, List<String> out) {
		String sub = args.length > 1 ? args[1] : "show";
		switch (sub) {
			case "show" -> show(s, out);
			case "leases" -> leases(s, out);
			case "pool" -> pool(s, args, out);
			default -> dhcpHelp(out);
		}
	}

	private static void dhcpHelp(List<String> out) {
		out.add("Usage:");
		out.add("  dhcp                                         show service state and pools");
		out.add("  dhcp pool add <network>/<prefix> <first-ip> <last-ip> [gateway <ip>] [dns <ip>]");
		out.add("      e.g. dhcp pool add 192.168.1.0/24 192.168.1.100 192.168.1.199 gateway 192.168.1.1");
		out.add("  dhcp pool del <network>/<prefix>");
		out.add("  dhcp leases                                  addresses handed out so far");
		out.add("Then: systemctl start " + SERVICE);
		out.add("Clients on other subnets need 'ip helper-address <this-server>' on their router interface.");
	}

	private static void show(ServerBlockEntity s, List<String> out) {
		out.add(SERVICE + ": " + (s.isDhcpRunning() ? "active (running)" : "inactive (dead)"));
		if (s.getPools().isEmpty()) {
			out.add("No pools configured. See 'dhcp help'.");
			return;
		}
		out.add("Pools:");
		for (DhcpPool p : s.getPools()) {
			long used = s.getLeases().values().stream().filter(l -> p.covers(l.ip())).count();
			out.add(String.format("  subnet %s/%d  range %s - %s  gateway %s  dns %s  (%d leased)", p.network(), p.prefix(),
				p.rangeStart(), p.rangeEnd(), p.router().isEmpty() ? "none" : p.router(), p.dns().isEmpty() ? "none" : p.dns(), used));
		}
	}

	private static void leases(ServerBlockEntity s, List<String> out) {
		if (s.getLeases().isEmpty()) {
			out.add("No leases yet.");
			return;
		}
		out.add("IP address        MAC address        Hostname");
		for (ServerBlockEntity.Lease l : s.getLeases().values()) {
			out.add(String.format("%-17s %-18s %s", l.ip(), Mac.linux(l.mac()), l.hostname()));
		}
	}

	private static void pool(ServerBlockEntity s, String[] args, List<String> out) {
		if (args.length < 4) {
			dhcpHelp(out);
			return;
		}
		int[] net = Ipv4.parseCidr(args[3]);
		if (net == null || net[1] == 0 || net[1] > 30) {
			out.add("dhcp: '" + args[3] + "' isn't a subnet like 192.168.1.0/24");
			return;
		}
		if (Ipv4.network(net[0], net[1]) != net[0]) {
			out.add("dhcp: " + args[3] + " has host bits set; did you mean "
				+ Ipv4.format(Ipv4.network(net[0], net[1])) + "/" + net[1] + "?");
			return;
		}
		String network = Ipv4.format(net[0]);

		if (args[2].equals("del")) {
			if (!s.removePool(network, net[1])) out.add("dhcp: no pool for " + args[3]);
			return;
		}
		if (!args[2].equals("add") || args.length < 6) {
			dhcpHelp(out);
			return;
		}

		String first = args[4], last = args[5];
		String gateway = "", dns = "";
		for (int i = 6; i < args.length; i += 2) {
			if (i + 1 >= args.length) {
				dhcpHelp(out);
				return;
			}
			if (args[i].equals("gateway")) gateway = args[i + 1];
			else if (args[i].equals("dns")) dns = args[i + 1];
			else {
				dhcpHelp(out);
				return;
			}
		}
		if (!dns.isEmpty() && !Ipv4.isValid(dns)) {
			out.add("dhcp: '" + dns + "' isn't an IP address");
			return;
		}
		String error = validatePool(network, net[1], first, last, gateway);
		if (error != null) {
			out.add("dhcp: " + error);
			return;
		}
		s.putPool(new DhcpPool(network, net[1], first, last, gateway, dns));
		out.add("Pool for " + network + "/" + net[1] + " saved." + (s.isDhcpRunning() ? "" : " Start the service with: systemctl start " + SERVICE));
	}

	public static String validatePool(String network, int prefix, String first, String last, String gateway) {
		for (String ip : gateway.isEmpty() ? new String[] {first, last} : new String[] {first, last, gateway}) {
			if (!Ipv4.isValid(ip)) return "'" + ip + "' isn't an IP address";
			if (!Ipv4.inSubnet(ip, network, prefix)) return ip + " isn't inside " + network + "/" + prefix;
			if (!Ipv4.isHostAddress(Ipv4.parse(ip), prefix)) return ip + " is the network or broadcast address";
		}
		if (Integer.compareUnsigned(Ipv4.parse(first), Ipv4.parse(last)) > 0) {
			return "the range is backwards (" + first + " comes after " + last + ")";
		}
		return null;
	}

	private static void dns(ServerBlockEntity s, String[] args, List<String> out) {
		ServerServices svc = s.services();
		String sub = args.length > 1 ? args[1] : "show";
		switch (sub) {
			case "show" -> {
				out.add("bind9: " + (svc.dnsRunning ? "active (running)" : "inactive (dead)"));
				if (svc.dnsRecords.isEmpty()) out.add("No records. Add one with: dns add <name> <ip>");
				svc.dnsRecords.forEach((name, ip) -> out.add(String.format("  %-28s A   %s", name, ip)));
			}
			case "add" -> {
				if (args.length != 4) {
					out.add("Usage: dns add <name> <ip>   e.g. dns add www.office.mc 192.168.1.10");
					return;
				}
				String error = addDnsRecord(s, args[2], args[3]);
				if (error != null) out.add("dns: " + error);
				else if (!svc.dnsRunning) out.add("Record saved. Start the service with: systemctl start bind9");
			}
			case "del" -> {
				if (args.length != 3 || svc.dnsRecords.remove(NetworkApps.normalizeName(args[2])) == null) {
					out.add("dns: no record for " + (args.length > 2 ? args[2] : "?"));
					return;
				}
				s.setChanged();
			}
			default -> {
				out.add("Usage:");
				out.add("  dns                     show the service state and records");
				out.add("  dns add <name> <ip>     add an A record, e.g. dns add www.office.mc 192.168.1.10");
				out.add("  dns del <name>          remove it");
				out.add("Then: systemctl start bind9, and point clients at this server (resolvectl dns eth0 <ip>, or the DHCP pool's dns).");
			}
		}
	}

	public static String addDnsRecord(ServerBlockEntity s, String rawName, String ip) {
		String name = NetworkApps.normalizeName(rawName);
		if (!name.matches("[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*") || name.length() > 253) {
			return "'" + rawName + "' isn't a valid host name";
		}
		if (!Ipv4.isValid(ip)) return "'" + ip + "' isn't an IP address";
		s.services().dnsRecords.put(name, ip);
		s.setChanged();
		return null;
	}

	private enum Service {
		DHCP(SERVICE, "ISC DHCP IPv4 server", "isc-dhcp-server", "dhcpd", "dhcp"),
		DNS("bind9", "BIND Domain Name Server", "bind9", "named", "dns"),
		HTTP("apache2", "The Apache HTTP Server", "apache2", "httpd", "nginx", "http"),
		MAIL("postfix", "Postfix Mail Transport Agent (SMTP + POP3)", "postfix", "dovecot", "mail", "email"),
		FTP("vsftpd", "vsftpd FTP server", "vsftpd", "ftpd", "ftp");

		final String unit;
		final String description;
		final String[] names;

		Service(String unit, String description, String... names) {
			this.unit = unit;
			this.description = description;
			this.names = names;
		}

		static Service find(String name) {
			String n = name.endsWith(".service") ? name.substring(0, name.length() - 8) : name;
			for (Service s : values()) for (String alias : s.names) if (alias.equals(n)) return s;
			return null;
		}
	}

	private static boolean isRunning(ServerBlockEntity s, Service service) {
		ServerServices svc = s.services();
		return switch (service) {
			case DHCP -> s.isDhcpRunning();
			case DNS -> svc.dnsRunning;
			case HTTP -> svc.httpRunning;
			case MAIL -> svc.mailRunning;
			case FTP -> svc.ftpRunning;
		};
	}

	private static String startProblem(ServerBlockEntity s, Service service) {
		if (service == Service.DHCP) {
			if (!s.hasAddress()) return "eth0 has no IP address (a DHCP server needs a static one)";
			if (s.getPools().isEmpty()) return "no pools configured (see 'dhcp help')";
		}
		if (service == Service.MAIL && s.services().mailDomain.isEmpty()) return "no mail domain set (Services tab -> EMAIL)";
		return null;
	}

	public static String setRunning(ServerBlockEntity s, String serviceName, boolean running) {
		Service service = Service.find(serviceName);
		if (service == null) return "unknown service " + serviceName;
		if (running) {
			String problem = startProblem(s, service);
			if (problem != null) return problem;
		}
		ServerServices svc = s.services();
		switch (service) {
			case DHCP -> s.setDhcpRunning(running);
			case DNS -> svc.dnsRunning = running;
			case HTTP -> svc.httpRunning = running;
			case MAIL -> svc.mailRunning = running;
			case FTP -> svc.ftpRunning = running;
		}
		s.setChanged();
		return null;
	}

	private static void systemctl(ServerBlockEntity s, String[] args, List<String> out) {
		Service service = args.length >= 3 ? Service.find(args[2]) : null;
		if (service == null) {
			if (args.length >= 2 && (args[1].equals("list-units") || args[1].equals("status") && args.length == 2)) {
				for (Service sv : Service.values()) {
					out.add(String.format("  %-24s %s", sv.unit + ".service", isRunning(s, sv) ? "active running" : "inactive dead"));
				}
				return;
			}
			out.add("Usage: systemctl start|stop|restart|status <service>");
			out.add("Services: isc-dhcp-server, bind9, apache2, postfix, vsftpd   (or: systemctl list-units)");
			return;
		}
		switch (args[1]) {
			case "start", "restart", "enable" -> {
				String problem = setRunning(s, service.unit, true);
				if (problem != null) {
					out.add("Job for " + service.unit + ".service failed: " + problem + ".");
					return;
				}
				if (service == Service.DHCP && s.getPools().stream().noneMatch(p -> p.covers(s.getIpAddress()))) {
					out.add("Note: no pool covers this server's own subnet, so only relayed requests will be answered.");
				}
			}
			case "stop", "disable" -> setRunning(s, service.unit, false);
			case "status", "is-active" -> {
				out.add("● " + service.unit + ".service - " + service.description);
				out.add("     Loaded: loaded (/lib/systemd/system/" + service.unit + ".service)");
				out.add("     Active: " + (isRunning(s, service) ? "active (running)" : "inactive (dead)"));
				if (service == Service.DHCP) out.add("     Leases: " + s.getLeases().size() + " in " + s.getPools().size() + " pool(s)");
				if (service == Service.DNS) out.add("    Records: " + s.services().dnsRecords.size());
			}
			default -> out.add("Unknown command verb " + args[1] + ".");
		}
	}
}
