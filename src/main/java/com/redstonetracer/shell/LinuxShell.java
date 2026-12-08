package com.redstonetracer.shell;

import com.redstonetracer.service.Printing;
import com.redstonetracer.block.entity.AccessPointBlockEntity;
import com.redstonetracer.block.entity.LaptopBlockEntity;
import com.redstonetracer.block.entity.PcBlockEntity;
import com.redstonetracer.block.entity.PrinterBlockEntity;
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.net.Mac;
import com.redstonetracer.net.NetworkSimulator;
import com.redstonetracer.service.NetworkApps;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public final class LinuxShell {
	private LinuxShell() {}

	private static String nic = "eth0";

	public static ShellResult execute(PcBlockEntity pc, String rawLine) {
		String line = rawLine.strip();
		if (line.isEmpty()) return ShellResult.of(List.of());

		nic = pc.portName(PcBlockEntity.ETH0);
		String[] args = line.split("\\s+");
		List<String> out = new ArrayList<>();
		switch (args[0]) {
			case "help" -> help(pc, out);
			case "nmcli" -> nmcli(pc, args, out);
			case "iwconfig" -> iwconfig(pc, out);
			case "clear" -> { return ShellResult.cleared(); }
			case "ip" -> ip(pc, Arrays.copyOfRange(args, 1, args.length), out);
			case "ping" -> ping(pc, args, out);
			case "traceroute", "tracepath", "tracert" -> traceroute(pc, args, out);
			case "dhclient" -> dhclient(pc, args, out);
			case "hostname" -> hostname(pc, args, out);
			case "hostnamectl" -> hostnamectl(pc, args, out);
			case "nslookup" -> nslookup(pc, args, out);
			case "host" -> host(pc, args, out);
			case "dig" -> dig(pc, args, out);
			case "resolvectl" -> resolvectl(pc, args, out);
			case "curl", "wget" -> curl(pc, args, out);
			case "lp", "lpr" -> lp(pc, args, out);
			case "arp" -> arp(pc, args, out);
			case "telnet" -> remoteLogin(pc, args, false, out);
			case "ssh" -> remoteLogin(pc, args, true, out);
			case "testpage" -> {
				if (pc instanceof PrinterBlockEntity printer) {
					int id = printer.printTestPage();
					out.add("Printed test page (job " + id + ")" + (printer.isPaperOutput() ? "." : ". Paper output is off, so it's only in the queue."));
				} else {
					out.add("bash: testpage: command not found");
				}
			}
			case "screen", "minicom", "cu", "putty" -> console(pc, args, out);
			case "ethtool" -> ethtool(pc, args, out);
			case "ls" -> ls(pc, out);
			case "cat" -> cat(pc, args, out);
			case "rm" -> rm(pc, args, out);
			case "echo" -> out.add(line.length() > 4 ? line.substring(5) : "");
			case "whoami" -> out.add("admin");
			case "pwd" -> out.add("/home/admin");
			case "uname" -> out.add(args.length > 1 && args[1].equals("-a")
				? "Linux " + pc.getHostname() + " 6.8.0-redstone #1 SMP PREEMPT_DYNAMIC x86_64 GNU/Linux"
				: "Linux");
			case "ifconfig", "ipconfig" -> {
				out.add("bash: " + args[0] + ": command not found");
				out.add("Use 'ip a' to show addresses (see 'help').");
			}
			default -> out.add("bash: " + args[0] + ": command not found");
		}
		return ShellResult.of(out);
	}

	private static void help(PcBlockEntity pc, List<String> out) {
		out.add("Commands:");
		if (pc instanceof LaptopBlockEntity) {
			out.add("  nmcli dev wifi list                  scan for wireless networks");
			out.add("  nmcli dev wifi connect <ssid> [password <pw>]   join one");
			out.add("  nmcli dev disconnect wlan0           leave it");
			out.add("  nmcli dev status / iwconfig          show the wireless connection");
		}
		if (pc instanceof PrinterBlockEntity) out.add("  testpage                             print a page with this printer's network settings");
		out.add("  ip a                                 show interfaces and addresses");
		out.add("  ip -br a                             ...as a one-line-per-interface summary");
		out.add("  ip addr add <ip>/<prefix> dev " + nic + "   set " + nic + "'s address, e.g. 192.168.1.10/24");
		out.add("  ip addr del <ip>/<prefix> dev " + nic + "   remove it");
		out.add("  ip addr flush dev " + nic + "               remove all addresses from " + nic);
		out.add("  ip link                              show link state (is a cable plugged in?)");
		out.add("  ip link set " + nic + " up|down             turn the network port on or off");
		out.add("  ip route                             show the routing table");
		out.add("  ip route add default via <ip>        set the default gateway");
		out.add("  ip route del default                 remove it");
		out.add("  ip neigh                             show the ARP cache");
		out.add("  arp -a | arp -n | arp -d <ip>        show the ARP cache, or forget one entry");
		out.add("  telnet <router-ip>                   log in to a router's CLI over the network");
		out.add("  ssh -l <user> <router-ip>            the same, encrypted (needs 'username' and RSA keys)");
		out.add("  ping [-c count] <host>               send ICMP echo requests (default 4)");
		out.add("  traceroute <host>                    show each router on the way to <host> (also: tracert)");
		out.add("  nslookup <name> [server]             ask the DNS server for a name (also: host, dig +short)");
		out.add("  resolvectl dns " + nic + " <ip>             set the DNS server (see: cat /etc/resolv.conf)");
		out.add("  curl <url>                           fetch a web page, e.g. curl http://www.office.mc");
		out.add("  ls, cat <file>, rm <file>            your files (edit them in the Text Editor app)");
		out.add("  lp -h <printer> [-t title] <file>    print a file on a network printer (also: lpr -H)");
		out.add("  ethtool " + nic + "                         link speed and duplex");
		if (pc.portCount() > PcBlockEntity.RS232) {
			out.add("  screen /dev/ttyS0 9600               open a router's/switch's console over the console cable (~. to leave)");
		}
		out.add("  dhclient " + nic + "                        get an address from a DHCP server");
		out.add("  dhclient -r " + nic + "                     release it");
		out.add("  hostname [name]                      show or set the hostname");
		out.add("  hostnamectl set-hostname <name>      set the hostname");
		out.add("  clear, echo, whoami, pwd, uname -a");
		out.add("Apps (browser, email, FTP, IP configuration) are on the Desktop tab.");
	}

	private static void ip(PcBlockEntity pc, String[] args, List<String> out) {
		boolean brief = false;
		int i = 0;
		while (i < args.length && args[i].startsWith("-")) {
			if (matches(args[i], "-brief", 3) || args[i].equals("-br")) {
				brief = true;
			} else {
				out.add("Option \"" + args[i] + "\" is unknown, try \"ip -help\".");
				return;
			}
			i++;
		}
		if (i >= args.length) {
			out.add("Usage: ip [ OPTIONS ] OBJECT { COMMAND | help }");
			out.add("where  OBJECT := { address | link | neighbour | route }");
			return;
		}
		String object = args[i];
		String[] rest = Arrays.copyOfRange(args, i + 1, args.length);

		if (matches(object, "address", 1)) ipAddress(pc, rest, brief, out);
		else if (matches(object, "link", 1)) ipLink(pc, rest, brief, out);
		else if (matches(object, "route", 1)) ipRoute(pc, rest, out);
		else if (matches(object, "neighbour", 1) || matches(object, "neighbor", 1)) ipNeigh(pc, rest, out);
		else out.add("Object \"" + object + "\" is unknown, try \"ip help\".");
	}

	private static void ipAddress(PcBlockEntity pc, String[] args, boolean brief, List<String> out) {
		if (args.length == 0 || matches(args[0], "show", 1) || matches(args[0], "list", 1)) {
			String only = args.length >= 2 ? args[args.length - 1] : null;
			if (only != null && !only.equals("lo") && !only.equals(nic)) {
				out.add("Device \"" + only + "\" does not exist.");
				return;
			}
			showInterfaces(pc, true, brief, only, out);
			return;
		}

		String cmd = args[0];
		if (matches(cmd, "flush", 1)) {
			if (!deviceIsEth0(args, 1, out)) return;
			pc.clearAddress();
			return;
		}

		boolean add = matches(cmd, "add", 1);
		boolean del = matches(cmd, "delete", 1);
		if (!add && !del) {
			out.add("Command \"" + cmd + "\" is unknown, try \"ip address help\".");
			return;
		}
		if (args.length < 2) {
			out.add("Usage: ip address {add|del} <ip>/<prefix> dev " + nic);
			return;
		}
		int[] cidr = Ipv4.parseCidr(args[1]);
		if (cidr == null) {
			if (Ipv4.isValid(args[1])) {
				out.add("Error: missing prefix length. Try " + args[1] + "/24");
			} else {
				out.add("Error: any valid prefix is expected rather than \"" + args[1] + "\".");
			}
			return;
		}
		if (!deviceIsEth0(args, 2, out)) return;
		String ip = Ipv4.format(cidr[0]);

		if (del) {
			if (!pc.hasAddress() || !pc.getIpAddress().equals(ip) || pc.getPrefixLength() != cidr[1]) {
				out.add("RTNETLINK answers: Cannot assign requested address");
				return;
			}
			pc.clearAddress();
			return;
		}

		if (pc.hasAddress()) {
			out.add("RTNETLINK answers: File exists");
			out.add("(" + nic + " already has " + pc.getIpAddress() + "/" + pc.getPrefixLength() + "; remove it first with 'ip addr flush dev " + nic + "')");
			return;
		}
		if (cidr[1] == 0 || !Ipv4.isHostAddress(cidr[0], cidr[1])) {
			out.add("Error: " + ip + "/" + cidr[1] + " is a network or broadcast address, not a host address.");
			return;
		}
		pc.setAddress(ip, cidr[1]);
	}

	private static boolean deviceIsEth0(String[] args, int from, List<String> out) {
		if (args.length < from + 2 || !args[from].equals("dev")) {
			out.add("Error: missing \"dev\". Add: dev " + nic);
			return false;
		}
		if (!args[from + 1].equals(nic)) {
			out.add("Cannot find device \"" + args[from + 1] + "\"");
			return false;
		}
		return true;
	}

	private static void ipLink(PcBlockEntity pc, String[] args, boolean brief, List<String> out) {
		if (args.length > 0 && args[0].equals("set")) {
			String dev = args.length > 2 && args[1].equals("dev") ? args[2] : args.length > 1 ? args[1] : "";
			String updown = args[args.length - 1];
			if (!dev.equals(nic)) {
				out.add("Cannot find device \"" + dev + "\"");
			} else if (updown.equals("up") || updown.equals("down")) {
				pc.setPortEnabled(updown.equals("up"));
			} else {
				out.add("Usage: ip link set " + nic + " up|down");
			}
			return;
		}
		if (args.length == 0 || matches(args[0], "show", 1) || matches(args[0], "list", 1)) {
			showInterfaces(pc, false, brief, args.length >= 2 ? args[args.length - 1] : null, out);
		} else {
			out.add("Command \"" + args[0] + "\" is unknown, try \"ip link help\".");
		}
	}

	private static void showInterfaces(PcBlockEntity pc, boolean withAddresses, boolean brief, String only, List<String> out) {
		boolean up = pc.isLinkUp(PcBlockEntity.ETH0);
		boolean adminUp = pc.isPortEnabled(PcBlockEntity.ETH0);
		String mac = Mac.linux(pc.getMac());

		if (brief) {
			if (only == null || only.equals("lo")) {
				out.add(withAddresses ? "lo               UNKNOWN        127.0.0.1/8" : "lo               UNKNOWN        00:00:00:00:00:00 <LOOPBACK,UP,LOWER_UP>");
			}
			if (only == null || only.equals(nic)) {
				String state = up ? "UP  " : "DOWN";
				out.add(withAddresses
					? nic + "             " + state + "           " + (pc.hasAddress() ? pc.getIpAddress() + "/" + pc.getPrefixLength() : "")
					: nic + "             " + state + "           " + mac + " " + flags(up, adminUp));
			}
			return;
		}

		if (only == null || only.equals("lo")) {
			out.add("1: lo: <LOOPBACK,UP,LOWER_UP> mtu 65536 qdisc noqueue state UNKNOWN mode DEFAULT");
			out.add("    link/loopback 00:00:00:00:00:00 brd 00:00:00:00:00:00");
			if (withAddresses) out.add("    inet 127.0.0.1/8 scope host lo");
		}
		if (only == null || only.equals(nic)) {
			out.add("2: " + nic + ": " + flags(up, adminUp) + " mtu 1500 qdisc fq_codel state " + (up ? "UP" : "DOWN") + " mode DEFAULT");
			out.add("    link/ether " + mac + " brd ff:ff:ff:ff:ff:ff");
			if (withAddresses && pc.hasAddress()) {
				int addr = Ipv4.parse(pc.getIpAddress());
				out.add("    inet " + pc.getIpAddress() + "/" + pc.getPrefixLength()
					+ " brd " + Ipv4.format(Ipv4.broadcast(addr, pc.getPrefixLength())) + " scope global " + (pc.isDynamic() ? "dynamic " : "") + nic);
			}
		}
	}

	private static String flags(boolean up, boolean adminUp) {
		if (!adminUp) return "<BROADCAST,MULTICAST>";
		return up ? "<BROADCAST,MULTICAST,UP,LOWER_UP>" : "<NO-CARRIER,BROADCAST,MULTICAST,UP>";
	}

	private static void ipRoute(PcBlockEntity pc, String[] args, List<String> out) {
		if (args.length == 0 || matches(args[0], "show", 1) || matches(args[0], "list", 1)) {
			String linkdown = pc.isLinkUp(PcBlockEntity.ETH0) ? "" : " linkdown";
			if (!pc.getGateway().isEmpty()) out.add("default via " + pc.getGateway() + " dev " + nic + linkdown);
			if (pc.hasAddress()) {
				int net = Ipv4.network(Ipv4.parse(pc.getIpAddress()), pc.getPrefixLength());
				out.add(Ipv4.format(net) + "/" + pc.getPrefixLength() + " dev " + nic + " proto kernel scope link src " + pc.getIpAddress() + linkdown);
			}
			return;
		}

		boolean add = matches(args[0], "add", 1);
		boolean del = matches(args[0], "delete", 1);
		if (!add && !del) {
			out.add("Command \"" + args[0] + "\" is unknown, try \"ip route help\".");
			return;
		}
		if (args.length < 2 || !(args[1].equals("default") || args[1].equals("0.0.0.0/0"))) {
			out.add("Only the default route can be changed for now: ip route " + (add ? "add default via <ip>" : "del default"));
			return;
		}

		if (del) {
			if (pc.getGateway().isEmpty()) {
				out.add("RTNETLINK answers: No such process");
				return;
			}
			pc.setGateway("");
			return;
		}

		if (args.length < 4 || !args[2].equals("via")) {
			out.add("Usage: ip route add default via <gateway-ip>");
			return;
		}
		String gw = args[3];
		if (!Ipv4.isValid(gw)) {
			out.add("Error: inet address is expected rather than \"" + gw + "\".");
			return;
		}
		if (!pc.getGateway().isEmpty()) {
			out.add("RTNETLINK answers: File exists");
			return;
		}
		if (!pc.isOnLink(gw)) {
			out.add("Error: Nexthop has invalid gateway.");
			out.add("(" + gw + " isn't on " + nic + "'s subnet" + (pc.hasAddress() ? "" : " — " + nic + " has no address yet") + ")");
			return;
		}
		pc.setGateway(gw);
	}

	private static void ipNeigh(PcBlockEntity pc, String[] args, List<String> out) {
		if (args.length > 0 && matches(args[0], "flush", 1)) {
			pc.getNeighbors().clear();
			return;
		}
		for (Map.Entry<String, String> e : pc.getNeighbors().entrySet()) {
			out.add(e.getKey() + " dev " + nic + " lladdr " + Mac.linux(e.getValue()) + " REACHABLE");
		}
	}

	private static void arp(PcBlockEntity pc, String[] args, List<String> out) {
		String dev = pc.portName(PcBlockEntity.ETH0);
		Map<String, String> cache = pc.getNeighbors();
		String flag = args.length > 1 ? args[1] : "-n";
		switch (flag) {
			case "-a" -> {
				if (cache.isEmpty()) out.add("arp: no entries (ping something first)");
				for (Map.Entry<String, String> e : cache.entrySet()) {
					out.add("? (" + e.getKey() + ") at " + Mac.linux(e.getValue()) + " [ether] on " + dev);
				}
			}
			case "-n", "-e", "-v" -> {
				out.add(String.format("%-24s %-7s %-19s %-6s %s", "Address", "HWtype", "HWaddress", "Flags", "Iface"));
				for (Map.Entry<String, String> e : cache.entrySet()) {
					out.add(String.format("%-24s %-7s %-19s %-6s %s", e.getKey(), "ether", Mac.linux(e.getValue()), "C", dev));
				}
			}
			case "-d" -> {
				if (args.length < 3) out.add("arp: need host name");
				else if (cache.remove(args[2]) == null) out.add("No ARP entry for " + args[2]);
			}
			default -> out.add("Usage: arp -a | arp -n | arp -d <ip>");
		}
	}

	private static void remoteLogin(PcBlockEntity pc, String[] args, boolean ssh, List<String> out) {
		String user = "admin";
		String host = null;
		for (int i = 1; i < args.length; i++) {
			if (ssh && args[i].equals("-l") && i + 1 < args.length) user = args[++i];
			else if (args[i].startsWith("-")) continue;
			else if (host == null) host = args[i];
		}
		if (host == null) {
			out.add(ssh ? "usage: ssh [-l login_name] [user@]hostname" : "usage: telnet <host>");
			return;
		}
		if (ssh && host.contains("@")) {
			user = host.substring(0, host.indexOf('@'));
			host = host.substring(host.indexOf('@') + 1);
		}
		var resolved = com.redstonetracer.service.NetworkApps.resolve(pc, host);
		if (!resolved.ok() || resolved.ip() == null) {
			out.add(ssh ? "ssh: Could not resolve hostname " + host + ": Name or service not known" : "telnet: could not resolve " + host + "/telnet: Name or service not known");
			return;
		}
		String ip = resolved.ip();
		if (!ssh) out.add("Trying " + ip + "...");
		NetworkSimulator.Connection c = com.redstonetracer.net.PacketTrace.force(ssh ? com.redstonetracer.net.PacketTrace.Protocol.SSH
			: com.redstonetracer.net.PacketTrace.Protocol.TELNET, () -> NetworkSimulator.connect(pc, ip));
		String port = ssh ? "22" : "23";
		if (!c.ok()) {
			String why = c.status() == NetworkSimulator.ConnectStatus.NO_ROUTE ? "No route to host" : "Connection timed out";
			out.add(ssh ? "ssh: connect to host " + ip + " port " + port + ": " + why : "telnet: Unable to connect to remote host: " + why);
			return;
		}
		if (!(c.peer() instanceof com.redstonetracer.block.entity.NetworkDeviceBlockEntity target)
			|| !(target instanceof IosCli.Device device) || device.security() == null) {
			out.add(ssh ? "ssh: connect to host " + ip + " port " + port + ": Connection refused"
				: "telnet: Unable to connect to remote host: Connection refused");
			return;
		}
		com.redstonetracer.service.DeviceSecurity sec = device.security();
		if (ssh ? !sec.allowSsh || sec.rsaBits == 0 : !sec.allowTelnet) {
			out.add(ssh ? "ssh: connect to host " + ip + " port " + port + ": Connection refused"
				: "telnet: Unable to connect to remote host: Connection refused");
			if (ssh && sec.rsaBits == 0) out.add("(The router has no SSH keys yet: hostname, ip domain-name, then crypto key generate rsa)");
			else out.add("(The router's vty lines don't allow " + (ssh ? "SSH" : "Telnet") + ": see 'transport input' under line vty 0 4)");
			return;
		}
		if (!ssh) {
			out.add("Connected to " + ip + ".");
			out.add("Escape character is '^]'.");
		}
		out.add("");
		if (!sec.motd.isEmpty()) {
			out.add(sec.motd);
			out.add("");
		}
		com.redstonetracer.service.DeviceSecurity.Stage stage;
		if (ssh) {
			if (sec.vtyLogin != com.redstonetracer.service.DeviceSecurity.Login.LOCAL) {
				out.add("Connection closed by " + ip + " port 22");
				out.add("(SSH logins need 'login local' under line vty 0 4, and a 'username')");
				return;
			}
			stage = com.redstonetracer.service.DeviceSecurity.Stage.PASSWORD;
		} else if (sec.vtyLogin == com.redstonetracer.service.DeviceSecurity.Login.NONE) {
			stage = com.redstonetracer.service.DeviceSecurity.Stage.NONE;
		} else if (sec.vtyLogin == com.redstonetracer.service.DeviceSecurity.Login.LINE && sec.vtyPassword.isEmpty()) {
			out.add("Password required, but none set");
			out.add("");
			out.add("[Connection to " + ip + " closed by foreign host]");
			return;
		} else {
			out.add("User Access Verification");
			out.add("");
			stage = sec.vtyLogin == com.redstonetracer.service.DeviceSecurity.Login.LOCAL
				? com.redstonetracer.service.DeviceSecurity.Stage.USERNAME : com.redstonetracer.service.DeviceSecurity.Stage.PASSWORD;
		}
		pc.startRemote(target, ip, ssh, stage, user);
	}

	private static void ping(PcBlockEntity pc, String[] args, List<String> out) {
		int count = 4;
		String target = null;
		for (int i = 1; i < args.length; i++) {
			if (args[i].equals("-c")) {
				if (i + 1 >= args.length || !args[i + 1].matches("\\d{1,3}") || Integer.parseInt(args[i + 1]) == 0) {
					out.add("ping: invalid argument: '" + (i + 1 < args.length ? args[i + 1] : "") + "'");
					return;
				}
				count = Math.min(Integer.parseInt(args[++i]), 20);
			} else if (args[i].startsWith("-")) {
				out.add("ping: invalid option -- '" + args[i].substring(1) + "'");
				return;
			} else {
				target = args[i];
			}
		}
		if (target == null) {
			out.add("ping: usage error: Destination address required");
			return;
		}
		String ip = resolveForCommand(pc, target, "ping: ", out);
		if (ip == null) return;
		runPing(pc, target, ip, count, out);
	}

	private static String resolveForCommand(PcBlockEntity pc, String target, String prefix, List<String> out) {
		NetworkApps.Resolution r = NetworkApps.resolve(pc, target);
		switch (r.status()) {
			case OK -> { return r.ip(); }
			case NXDOMAIN -> out.add(prefix + target + ": Name or service not known");
			default -> out.add(prefix + target + ": Temporary failure in name resolution");
		}
		return null;
	}

	private static void runPing(PcBlockEntity pc, String name, String target, int count, List<String> out) {
		List<String> lines = new ArrayList<>();
		List<Double> times = new ArrayList<>();
		int errors = 0;
		String why = null;
		for (int seq = 1; seq <= count; seq++) {
			NetworkSimulator.Echo echo = NetworkSimulator.echo(pc, target);
			if (why == null) why = echo.reason();
			switch (echo.status()) {
				case NO_ROUTE -> {
					out.add("ping: connect: Network is unreachable");
					explain(echo.reason(), out);
					return;
				}
				case REPLY -> {
					times.add(echo.timeMs());
					lines.add(String.format("64 bytes from %s: icmp_seq=%d ttl=%d time=%.3f ms", target, seq, echo.ttl(), echo.timeMs()));
				}
				case HOST_UNREACHABLE -> {
					errors++;
					lines.add("From " + echo.from() + " icmp_seq=" + seq + " Destination Host Unreachable");
				}
				case NET_UNREACHABLE -> {
					errors++;
					lines.add("From " + echo.from() + " icmp_seq=" + seq + " Destination Net Unreachable");
				}
				case TTL_EXCEEDED -> {
					errors++;
					lines.add("From " + echo.from() + " icmp_seq=" + seq + " Time to live exceeded");
				}
				case TIMEOUT -> {}
			}
		}

		out.add("PING " + name + " (" + target + ") 56(84) bytes of data.");
		out.addAll(lines);
		out.add("");
		out.add("--- " + name + " ping statistics ---");
		int received = times.size();
		out.add(count + " packets transmitted, " + received + " received, " + (errors > 0 ? "+" + errors + " errors, " : "")
			+ ((count - received) * 100 / count) + "% packet loss, time " + ((count - 1) * 1000 + 3) + "ms");
		if (!times.isEmpty()) {
			double min = times.stream().mapToDouble(d -> d).min().orElse(0);
			double max = times.stream().mapToDouble(d -> d).max().orElse(0);
			double avg = times.stream().mapToDouble(d -> d).average().orElse(0);
			double mdev = Math.sqrt(times.stream().mapToDouble(d -> (d - avg) * (d - avg)).average().orElse(0));
			out.add(String.format("rtt min/avg/max/mdev = %.3f/%.3f/%.3f/%.3f ms", min, avg, max, mdev));
		}
		if (received < count) explain(why, out);
	}

	static void explain(String reason, List<String> out) {
		if (reason == null || reason.isEmpty()) return;
		out.add("");
		out.add("Why: " + reason);
	}

	private static void traceroute(PcBlockEntity pc, String[] args, List<String> out) {
		if (args.length != 2) {
			out.add("Usage: " + args[0] + " <host>");
			return;
		}
		String name = args[1];
		String target = resolveForCommand(pc, name, "", out);
		if (target == null) return;
		List<NetworkSimulator.TraceHop> hops = NetworkSimulator.trace(pc, target);
		if (hops == null) {
			out.add("connect: Network is unreachable");
			explain(NetworkSimulator.noRoute(pc, target), out);
			return;
		}
		out.add("traceroute to " + name + " (" + target + "), 30 hops max, 60 byte packets");
		for (NetworkSimulator.TraceHop hop : hops) {
			double t = hop.timeMs();
			String text = switch (hop.kind()) {
				case HOP, DESTINATION -> String.format("%s (%s)  %.3f ms  %.3f ms  %.3f ms", hop.ip(), hop.ip(), t, t * 0.97, t * 0.95);
				case HOST_UNREACHABLE -> String.format("%s (%s)  %.3f ms !H  %.3f ms !H  %.3f ms !H", hop.ip(), hop.ip(), t, t, t);
				case NET_UNREACHABLE -> String.format("%s (%s)  %.3f ms !N  %.3f ms !N  %.3f ms !N", hop.ip(), hop.ip(), t, t, t);
				case TIMEOUT -> "* * *";
			};
			out.add(String.format("%2d  %s", hop.ttl(), text));
		}		NetworkSimulator.TraceHop last = hops.isEmpty() ? null : hops.getLast();
		if (last != null && last.kind() != NetworkSimulator.TraceKind.DESTINATION && last.kind() != NetworkSimulator.TraceKind.HOP) explain(last.reason(), out);
	}

	private static void dhclient(PcBlockEntity pc, String[] args, List<String> out) {
		boolean release = false;
		for (int i = 1; i < args.length; i++) {
			if (args[i].equals("-r")) release = true;
			else if (args[i].equals("-v")) continue;
			else if (!args[i].equals(nic)) {
				out.add("Cannot find device \"" + args[i] + "\"");
				return;
			}
		}
		String mac = Mac.linux(pc.getMac());
		List<NetworkSimulator.DhcpPath> servers = NetworkSimulator.findDhcpServers(pc);

		if (release) {
			if (!pc.isDynamic()) {
				out.add(nic + " has no DHCP lease to release.");
				return;
			}
			for (NetworkSimulator.DhcpPath path : servers) {
				if (path.server().hasLease(pc.getMac())) {
					out.add("DHCPRELEASE of " + pc.getIpAddress() + " on " + nic + " to " + path.from() + " port 67");
					path.server().releaseLease(pc.getMac());
				}
			}
			pc.clearAddress();
			return;
		}

		requestLease(pc, out);
	}

	public static boolean requestLease(PcBlockEntity pc, List<String> out) {
		nic = pc.portName(PcBlockEntity.ETH0);
		String mac = Mac.linux(pc.getMac());
		List<NetworkSimulator.DhcpPath> servers = NetworkSimulator.findDhcpServers(pc);
		out.add("Listening on LPF/" + nic + "/" + mac);
		out.add("Sending on   LPF/" + nic + "/" + mac);
		out.add("DHCPDISCOVER on " + nic + " to 255.255.255.255 port 67 interval 3");
		for (NetworkSimulator.DhcpPath path : servers) {
			var offer = path.server().offer(pc.getMac(), pc.getHostname(), path.subnetKey());
			if (offer == null) continue;
			String from = path.from();
			out.add("DHCPOFFER of " + offer.ip() + " from " + from);
			out.add("DHCPREQUEST for " + offer.ip() + " on " + nic + " to 255.255.255.255 port 67");
			out.add("DHCPACK of " + offer.ip() + " from " + from);
			pc.applyLease(offer.ip(), offer.prefix(), offer.router(), offer.dns());
			out.add("bound to " + offer.ip() + " -- renewal in 43200 seconds.");
			return true;
		}
		out.add("DHCPDISCOVER on " + nic + " to 255.255.255.255 port 67 interval 7");
		out.add("DHCPDISCOVER on " + nic + " to 255.255.255.255 port 67 interval 12");
		out.add("No DHCPOFFERS received.");
		if (!pc.isLinkUp(PcBlockEntity.ETH0)) {
			out.add(pc instanceof LaptopBlockEntity ? "(wlan0 isn't connected: join a network first with 'nmcli dev wifi connect <ssid>')"
				: "(" + nic + " has no link: is the cable plugged in, and the port up?)");
		}
		return false;
	}

	private static void console(PcBlockEntity pc, String[] args, List<String> out) {
		if (args[0].equals("screen") && args.length < 2) {
			out.add("Usage: screen /dev/ttyS0 9600");
			return;
		}
		if (pc.portCount() <= PcBlockEntity.RS232) {
			out.add("Cannot open line '/dev/ttyS0': No such file or directory (this device has no serial port)");
			return;
		}
		var target = pc.consoleDevice();
		if (target == null) {
			out.add(pc.link(PcBlockEntity.RS232) == null
				? "Cannot open line '/dev/ttyS0': nothing is plugged in (use a console cable to a router's or switch's console port)"
				: "Cannot open line '/dev/ttyS0': the other end isn't a console port");
			return;
		}
		pc.setConsoleAttached(true);
		out.add("Connected to " + target.getHostname() + " (/dev/ttyS0, 9600 8N1). Type ~. on its own line to disconnect.");
		out.add("");
		out.add("Press RETURN to get started!");
		out.add("");
	}

	private static void lp(PcBlockEntity pc, String[] args, List<String> out) {
		String host = "";
		String title = "";
		List<String> files = new ArrayList<>();
		for (int i = 1; i < args.length; i++) {
			String a = args[i];
			if ((a.equals("-h") || a.equals("-H") || a.equals("-d") || a.equals("-P")) && i + 1 < args.length) host = args[++i];
			else if ((a.equals("-t") || a.equals("-T") || a.equals("-J")) && i + 1 < args.length) title = args[++i];
			else if (a.startsWith("-")) {
				out.add(args[0] + ": unknown option '" + a + "'");
				return;
			} else files.add(a);
		}
		if (host.isEmpty() || files.isEmpty()) {
			out.add("Usage: lp -h <printer-address-or-name> [-t title] <file>");
			out.add("  e.g. lp -h 192.168.1.50 notes.txt");
			return;
		}
		for (String file : files) {
			String body = pc.getFiles().get(file);
			if (body == null) {
				out.add(args[0] + ": Error - unable to access \"" + file + "\" - No such file or directory");
				continue;
			}
			Printing.Result r = Printing.print(pc, host, title.isEmpty() ? file : title, body);
			out.add(r.ok() ? r.message() : args[0] + ": " + r.message());
		}
	}

	private static void ethtool(PcBlockEntity pc, String[] args, List<String> out) {
		if (args.length < 2 || !args[1].equals(nic)) {
			out.add("Usage: ethtool " + nic);
			return;
		}
		int speed = pc.linkSpeed(PcBlockEntity.ETH0);
		boolean wireless = pc instanceof LaptopBlockEntity;
		out.add("Settings for " + nic + ":");
		out.add("\tSupported link modes:   " + (wireless ? "802.11a/b/g/n" : pc.portSpeed(PcBlockEntity.ETH0) >= 1000
			? "10baseT/Full 100baseT/Full 1000baseT/Full" : "10baseT/Full 100baseT/Full"));
		out.add("\tSpeed: " + (speed > 0 ? speed + "Mb/s" : "Unknown!"));
		out.add("\tDuplex: " + (speed > 0 ? "Full" : "Unknown! (255)"));
		out.add("\tAuto-negotiation: on");
		out.add("\tPort: " + (wireless ? "Wireless" : "Twisted Pair"));
		out.add("\tLink detected: " + (pc.isLinkUp(PcBlockEntity.ETH0) ? "yes" : "no"));
	}

	private static void hostname(PcBlockEntity pc, String[] args, List<String> out) {
		if (args.length == 1) {
			out.add(pc.getHostname());
		} else {
			setHostname(pc, args[1], out);
		}
	}

	private static void hostnamectl(PcBlockEntity pc, String[] args, List<String> out) {
		if (args.length == 1 || args[1].equals("status")) {
			out.add(" Static hostname: " + pc.getHostname());
			out.add("Operating System: Redstone Tracer Linux 1.0");
			out.add("          Kernel: Linux 6.8.0-redstone");
		} else if (args[1].equals("set-hostname") && args.length == 3) {
			setHostname(pc, args[2], out);
		} else {
			out.add("Usage: hostnamectl [status | set-hostname <name>]");
		}
	}

	private static void setHostname(PcBlockEntity pc, String name, List<String> out) {
		if (name.length() > 32 || !name.matches("[A-Za-z0-9][A-Za-z0-9-]*")) {
			out.add("hostname: the specified hostname is invalid (letters, digits and '-', up to 32)");
			return;
		}
		pc.setHostname(name);
	}

	private static void nslookup(PcBlockEntity pc, String[] args, List<String> out) {
		if (args.length < 2) {
			out.add("Usage: nslookup <name> [server]");
			return;
		}
		String server = args.length > 2 ? args[2] : pc.getDnsServer();
		if (server.isEmpty()) {
			out.add(";; no servers could be reached (no DNS server configured: resolvectl dns " + nic + " <ip>)");
			return;
		}
		if (!Ipv4.isValid(server)) {
			out.add("nslookup: '" + server + "' isn't an IP address");
			return;
		}
		String name = args[1];
		NetworkApps.Resolution r = NetworkApps.resolve(pc, name, server);
		switch (r.status()) {
			case TIMEOUT, NO_SERVER -> {
				out.add(";; communications error to " + server + "#53: timed out");
				out.add(";; no servers could be reached");
			}
			case NXDOMAIN -> {
				out.add("Server:    " + server);
				out.add("Address:  " + server + "#53");
				out.add("");
				out.add("** server can't find " + name + ": NXDOMAIN");
			}
			case OK -> {
				out.add("Server:    " + (r.server().isEmpty() ? server : r.server()));
				out.add("Address:  " + (r.server().isEmpty() ? server : r.server()) + "#53");
				out.add("");
				out.add("Name:  " + NetworkApps.normalizeName(name));
				out.add("Address: " + r.ip());
			}
		}
	}

	private static void host(PcBlockEntity pc, String[] args, List<String> out) {
		if (args.length < 2) {
			out.add("Usage: host <name>");
			return;
		}
		NetworkApps.Resolution r = NetworkApps.resolve(pc, args[1]);
		switch (r.status()) {
			case OK -> out.add(NetworkApps.normalizeName(args[1]) + " has address " + r.ip());
			case NXDOMAIN -> out.add("Host " + args[1] + " not found: 3(NXDOMAIN)");
			default -> out.add(";; connection timed out; no servers could be reached");
		}
	}

	private static void dig(PcBlockEntity pc, String[] args, List<String> out) {
		boolean shortOut = false;
		String name = null;
		for (int i = 1; i < args.length; i++) {
			if (args[i].equals("+short")) shortOut = true;
			else if (!args[i].startsWith("@") && !args[i].equalsIgnoreCase("A")) name = args[i];
		}
		if (name == null) {
			out.add("Usage: dig [+short] <name>");
			return;
		}
		NetworkApps.Resolution r = NetworkApps.resolve(pc, name);
		if (r.status() == NetworkApps.DnsStatus.TIMEOUT || r.status() == NetworkApps.DnsStatus.NO_SERVER) {
			out.add(";; communications error: timed out");
			out.add(";; no servers could be reached");
			return;
		}
		if (shortOut) {
			if (r.ok()) out.add(r.ip());
			return;
		}
		String n = NetworkApps.normalizeName(name) + ".";
		out.add(";; ->>HEADER<<- opcode: QUERY, status: " + (r.ok() ? "NOERROR" : "NXDOMAIN"));
		out.add("");
		out.add(";; QUESTION SECTION:");
		out.add(";" + n + "    IN  A");
		if (r.ok()) {
			out.add("");
			out.add(";; ANSWER SECTION:");
			out.add(n + "  300  IN  A  " + r.ip());
		}
		out.add("");
		out.add(";; SERVER: " + pc.getDnsServer() + "#53(" + pc.getDnsServer() + ") (UDP)");
	}

	private static void resolvectl(PcBlockEntity pc, String[] args, List<String> out) {
		if (args.length == 1 || args[1].equals("status")) {
			out.add("Link 2 (" + nic + ")");
			out.add("    Current Scopes: " + (pc.getDnsServer().isEmpty() ? "none" : "DNS"));
			out.add("       DNS Servers: " + pc.getDnsServer());
			return;
		}
		if (args[1].equals("dns") && args.length >= 3) {
			if (!args[2].equals(nic)) {
				out.add("Failed to resolve interface \"" + args[2] + "\": No such device");
				return;
			}
			if (args.length == 3) {
				out.add("Link 2 (" + nic + "): " + pc.getDnsServer());
				return;
			}
			if (!Ipv4.isValid(args[3])) {
				out.add("Failed to parse DNS server address: " + args[3]);
				return;
			}
			pc.setDnsServer(args[3]);
			return;
		}
		out.add("Usage: resolvectl [status] | resolvectl dns " + nic + " [<server-ip>]");
	}

	private static void curl(PcBlockEntity pc, String[] args, List<String> out) {
		String url = null;
		for (int i = 1; i < args.length; i++) if (!args[i].startsWith("-")) url = args[i];
		if (url == null) {
			out.add(args[0] + ": try '" + args[0] + " http://<server>'");
			return;
		}
		NetworkApps.WebPage page = NetworkApps.httpGet(pc, url);
		if (!page.ok() && page.html().contains("<h2>Host Name Unresolved</h2>")) {
			out.add("curl: (6) Could not resolve host: " + url.replaceFirst("(?i)^https?://", "").split("[/:]")[0]);
			return;
		}
		if (!page.ok() && page.html().contains("<h2>Request Timeout</h2>")) {
			out.add("curl: (28) Failed to connect: Connection timed out");
			return;
		}
		if (!page.ok() && page.html().contains("<h2>Server Reset Connection</h2>")) {
			out.add("curl: (7) Failed to connect: Connection refused");
			return;
		}
		for (String l : page.html().split("\n")) out.add(l);
	}

	private static void ls(PcBlockEntity pc, List<String> out) {
		if (!pc.getFiles().isEmpty()) out.add(String.join("  ", pc.getFiles().keySet()));
	}

	private static void cat(PcBlockEntity pc, String[] args, List<String> out) {
		if (args.length < 2) return;
		String name = args[1];
		if (name.equals("/etc/resolv.conf")) {
			out.add("# Set with: resolvectl dns " + nic + " <ip> (or by DHCP)");
			if (!pc.getDnsServer().isEmpty()) out.add("nameserver " + pc.getDnsServer());
			return;
		}
		if (name.equals("/etc/hostname")) {
			out.add(pc.getHostname());
			return;
		}
		String content = pc.getFiles().get(name.replaceFirst("^(~/|/home/admin/)", ""));
		if (content == null) {
			out.add("cat: " + name + ": No such file or directory");
			return;
		}
		for (String l : content.split("\n")) out.add(l);
	}

	private static void rm(PcBlockEntity pc, String[] args, List<String> out) {
		if (args.length < 2) {
			out.add("rm: missing operand");
			return;
		}
		if (pc.getFiles().remove(args[1]) == null) out.add("rm: cannot remove '" + args[1] + "': No such file or directory");
		else pc.setChanged();
	}

	private static boolean matches(String input, String word, int min) {
		return input.length() >= min && word.startsWith(input);
	}

	private static void nmcli(PcBlockEntity pc, String[] args, List<String> out) {
		if (!(pc instanceof LaptopBlockEntity laptop)) {
			if (args.length == 1 || args[1].startsWith("dev") || args[1].equals("d")) {
				out.add("DEVICE  TYPE      STATE         CONNECTION");
				out.add(String.format("%-7s %-9s %-13s %s", nic, "ethernet", pc.isLinkUp(PcBlockEntity.ETH0) ? "connected" : "unavailable",
					pc.isLinkUp(PcBlockEntity.ETH0) ? "Wired connection 1" : "--"));
				if (args.length > 2 && args[2].equals("wifi")) out.add("Error: this computer has no Wi-Fi adapter (laptops do).");
				return;
			}
			out.add("Usage: nmcli dev status");
			return;
		}
		String sub = args.length > 2 ? args[2] : "status";
		if (args.length < 2 || !(args[1].startsWith("dev") || args[1].equals("d"))) {
			out.add("Usage: nmcli dev wifi list | nmcli dev wifi connect <ssid> [password <pw>] | nmcli dev disconnect wlan0 | nmcli dev status");
			return;
		}
		switch (sub) {
			case "status" -> {
				AccessPointBlockEntity ap = laptop.associatedAccessPoint();
				out.add("DEVICE  TYPE      STATE         CONNECTION");
				out.add(String.format("%-7s %-9s %-13s %s", "wlan0", "wifi", ap != null ? "connected" : laptop.isJoined() ? "connecting" : "disconnected",
					ap != null ? laptop.getSsid() : "--"));
			}
			case "wifi" -> {
				String verb = args.length > 3 ? args[3] : "list";
				if (verb.equals("list") || verb.equals("l")) {
					List<LaptopBlockEntity.ScanResult> found = laptop.scan();
					if (found.isEmpty()) {
						out.add("(no networks in range: access points reach " + AccessPointBlockEntity.RANGE + " blocks)");
						return;
					}
					out.add("IN-USE  SSID                             MODE   CHAN  SIGNAL  BARS  SECURITY");
					AccessPointBlockEntity current = laptop.associatedAccessPoint();
					for (LaptopBlockEntity.ScanResult n : found) {
						boolean inUse = current != null && current.getBlockPos().equals(n.pos());
						out.add(String.format("%-7s %-32s %-6s %-5d %-7d %-5s %s", inUse ? "*" : "", n.ssid(), "Infra", 6, n.signal(),
							bars(n.signal()), n.secured() ? "WPA2" : "--"));
					}
				} else if (verb.equals("connect") || verb.equals("c")) {
					if (args.length < 5) {
						out.add("Usage: nmcli dev wifi connect <ssid> [password <pw>]");
						return;
					}
					String ssid = args[4];
					String password = args.length >= 7 && args[5].equals("password") ? args[6] : "";
					String error = laptop.joinNetwork(ssid, password);
					if (error != null) {
						out.add("Error: " + error);
					} else {
						out.add("Device 'wlan0' successfully activated with '" + ssid + "'.");
						if (!laptop.hasAddress() || laptop.isDynamic()) {
							if (requestLease(laptop, new ArrayList<>())) out.add("wlan0: got " + laptop.getIpAddress() + " by DHCP.");
							else out.add("wlan0: no DHCP server answered. Try 'dhclient wlan0' or set a static address.");
						}
					}
				} else {
					out.add("Usage: nmcli dev wifi list | nmcli dev wifi connect <ssid> [password <pw>]");
				}
			}
			case "disconnect" -> {
				laptop.leaveNetwork();
				out.add("Device 'wlan0' successfully disconnected.");
			}
			default -> out.add("Usage: nmcli dev wifi list | nmcli dev wifi connect <ssid> [password <pw>] | nmcli dev disconnect wlan0");
		}
	}

	private static String bars(int signal) {
		return signal > 75 ? "▂▄▆█" : signal > 50 ? "▂▄▆_" : signal > 25 ? "▂▄__" : "▂___";
	}

	private static void iwconfig(PcBlockEntity pc, List<String> out) {
		out.add("lo        no wireless extensions.");
		if (!(pc instanceof LaptopBlockEntity laptop)) {
			out.add(nic + "      no wireless extensions.");
			return;
		}
		AccessPointBlockEntity ap = laptop.associatedAccessPoint();
		if (ap == null) {
			out.add("wlan0     IEEE 802.11  ESSID:off/any");
			out.add("          Access Point: Not-Associated");
		} else {
			out.add("wlan0     IEEE 802.11  ESSID:\"" + laptop.getSsid() + "\"");
			out.add("          Mode:Managed  Access Point: " + com.redstonetracer.net.Mac.linux(ap.getMac()).toUpperCase());
			out.add("          Link Quality=" + laptop.signalTo(ap) + "/100");
		}
	}
}
