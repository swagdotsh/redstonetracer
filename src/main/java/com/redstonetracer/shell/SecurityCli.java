package com.redstonetracer.shell;

import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import com.redstonetracer.service.DeviceSecurity;
import com.redstonetracer.service.DeviceSecurity.Login;
import com.redstonetracer.shell.IosCli.Mode;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class SecurityCli {
	private SecurityCli() {}

	public static <D extends NetworkDeviceBlockEntity & IosCli.Device> void register(IosCli<D> cli) {
		cli.add(IosCli.CONFIGURE, "enable secret " + IosCli.ARG, "Password for 'enable', stored hashed", (c, out) -> {
			sec(c).enableSecret = c.args()[2];
			c.device().setChanged();
		});
		cli.add(IosCli.CONFIGURE, "enable password " + IosCli.ARG, "Password for 'enable', stored in plain text", (c, out) -> {
			sec(c).enablePassword = c.args()[2];
			if (!sec(c).enableSecret.isEmpty() && sec(c).enableSecret.equals(c.args()[2])) {
				out.add("The enable password you have chosen is the same as your enable secret.");
				out.add("This is not recommended.  Re-enter the enable password.");
				sec(c).enablePassword = "";
			}
			c.device().setChanged();
		});
		cli.add(IosCli.CONFIGURE, "no enable secret", "Remove the enable secret", (c, out) -> {
			sec(c).enableSecret = "";
			c.device().setChanged();
		});
		cli.add(IosCli.CONFIGURE, "no enable password", "Remove the enable password", (c, out) -> {
			sec(c).enablePassword = "";
			c.device().setChanged();
		});
		cli.add(IosCli.CONFIGURE, "service password-encryption", "Hide plain-text passwords in the running config", (c, out) -> {
			sec(c).encryptPasswords = true;
			c.device().setChanged();
		});
		cli.add(IosCli.CONFIGURE, "no service password-encryption", "Show plain-text passwords again", (c, out) -> {
			sec(c).encryptPasswords = false;
			c.device().setChanged();
		});
		cli.add(IosCli.CONFIGURE, "username " + IosCli.REST, "Local account: username <name> secret <password>",
			(c, out) -> username(c.device(), sec(c), c.args(), out));
		cli.add(IosCli.CONFIGURE, "no username " + IosCli.ARG, "Delete a local account", (c, out) -> {
			if (sec(c).users.remove(c.args()[2]) == null) out.add("% User " + c.args()[2] + " doesn't exist");
			c.device().setChanged();
		});
		cli.add(IosCli.CONFIGURE, "ip domain-name " + IosCli.ARG, "DNS domain (needed for SSH keys), e.g. ip domain-name office.mc", (c, out) -> {
			sec(c).domainName = c.args()[2];
			c.device().setChanged();
		});
		cli.add(IosCli.CONFIGURE, "no ip domain-name", "Remove the domain name", (c, out) -> {
			sec(c).domainName = "";
			c.device().setChanged();
		});
		cli.add(IosCli.CONFIGURE, "crypto key generate rsa", "Make the SSH host keys (1024-bit)", (c, out) -> generateKeys(c.device(), sec(c), 1024, out));
		cli.add(IosCli.CONFIGURE, "crypto key generate rsa general-keys modulus " + IosCli.ARG, "Make SSH host keys of a given size",
			(c, out) -> generateKeys(c.device(), sec(c), parse(c.args()[6]), out));
		cli.add(IosCli.CONFIGURE, "crypto key generate rsa modulus " + IosCli.ARG, "",
			(c, out) -> generateKeys(c.device(), sec(c), parse(c.args()[5]), out));
		cli.add(IosCli.CONFIGURE, "crypto key zeroize rsa", "Delete the SSH host keys (turns SSH off)", (c, out) -> {
			sec(c).rsaBits = 0;
			out.add("% All keys will be removed.");
			out.add("%SSH-5-DISABLED: SSH 1.99 has been disabled");
			c.device().setChanged();
		});
		cli.add(IosCli.CONFIGURE, "ip ssh version " + IosCli.ARG, "Only allow SSH version 1 or 2", (c, out) -> {
			int v = parse(c.args()[3]);
			if (v != 1 && v != 2) {
				out.add("% SSH version is 1 or 2");
				return;
			}
			sec(c).sshVersion = v;
			c.device().setChanged();
		});
		cli.add(IosCli.CONFIGURE, "banner motd " + IosCli.REST, "Message shown at login: banner motd #Authorized access only#", (c, out) -> {
			String text = String.join(" ", Arrays.copyOfRange(c.args(), 2, c.args().length));
			char delim = text.charAt(0);
			int end = text.indexOf(delim, 1);
			sec(c).motd = (end < 0 ? text.substring(1) : text.substring(1, end)).strip();
			c.device().setChanged();
		});
		cli.add(IosCli.CONFIGURE, "no banner motd", "Remove the login message", (c, out) -> {
			sec(c).motd = "";
			c.device().setChanged();
		});
		cli.add(IosCli.CONFIGURE, "line console " + IosCli.ARG, "Configure the console port: line console 0", (c, out) -> {
			if (!c.args()[2].equals("0")) {
				out.add("% There is only line console 0");
				return;
			}
			sec(c).editingLine = "console";
			c.device().setMode(Mode.CONFIG_LINE);
		});
		cli.add(IosCli.CONFIGURE, "line vty " + IosCli.ARG + " " + IosCli.ARG, "Configure remote logins: line vty 0 4 (or 0 15)", (c, out) -> {
			int from = parse(c.args()[2]), to = parse(c.args()[3]);
			if (from < 0 || to < from || to > 15) {
				out.add("% vty lines are numbered 0 to 15, e.g. line vty 0 4");
				return;
			}
			sec(c).editingLine = "vty";
			c.device().setMode(Mode.CONFIG_LINE);
		});
		cli.add(Mode.CONFIG_LINE, "password " + IosCli.ARG, "The line's password", (c, out) -> {
			if (vty(c)) sec(c).vtyPassword = c.args()[1];
			else sec(c).consolePassword = c.args()[1];
			c.device().setChanged();
		});
		cli.add(Mode.CONFIG_LINE, "no password", "Remove the line's password", (c, out) -> {
			if (vty(c)) sec(c).vtyPassword = "";
			else sec(c).consolePassword = "";
			c.device().setChanged();
		});
		cli.add(Mode.CONFIG_LINE, "login", "Ask for the line's password", (c, out) -> setLogin(c, Login.LINE, out));
		cli.add(Mode.CONFIG_LINE, "login local", "Ask for a username and password (see 'username')", (c, out) -> setLogin(c, Login.LOCAL, out));
		cli.add(Mode.CONFIG_LINE, "no login", "Don't ask for a password", (c, out) -> setLogin(c, Login.NONE, out));
		cli.add(Mode.CONFIG_LINE, "transport input " + IosCli.ARG, "Which remote logins work: telnet, ssh, all or none",
			(c, out) -> transport(c, List.of(c.args()[2]), out));
		cli.add(Mode.CONFIG_LINE, "transport input " + IosCli.ARG + " " + IosCli.ARG, "",
			(c, out) -> transport(c, List.of(c.args()[2], c.args()[3]), out));
		cli.add(Mode.CONFIG_LINE, "exec-timeout " + IosCli.ARG + " " + IosCli.ARG, "(Sessions here never time out)", (c, out) -> {});
		cli.add(Mode.CONFIG_LINE, "logging synchronous", "(Messages never interrupt your typing here)", (c, out) -> {});
		cli.add(IosCli.EXEC, "show ip ssh", "SSH status", (c, out) -> {
			DeviceSecurity s = sec(c);
			if (s.rsaBits == 0) {
				out.add("SSH Disabled - version 1.99");
				out.add("%Please create RSA keys to enable SSH (and of atleast 768 bits for SSH v2).");
			} else {
				out.add("SSH Enabled - version " + (s.sshVersion == 0 ? "1.99" : s.sshVersion + ".0"));
				out.add("Authentication timeout: 120 secs; Authentication retries: 3");
			}
		});
	}

	private static <D extends NetworkDeviceBlockEntity & IosCli.Device> DeviceSecurity sec(IosCli.Call<D> c) {
		return c.device().security();
	}

	private static <D extends NetworkDeviceBlockEntity & IosCli.Device> boolean vty(IosCli.Call<D> c) {
		return sec(c).editingLine.equals("vty");
	}

	private static int parse(String text) {
		try {
			return Integer.parseInt(text);
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private static <D extends NetworkDeviceBlockEntity & IosCli.Device> void setLogin(IosCli.Call<D> c, Login login, List<String> out) {
		DeviceSecurity s = sec(c);
		if (vty(c)) s.vtyLogin = login;
		else s.consoleLogin = login;
		if (login == Login.LINE && (vty(c) ? s.vtyPassword : s.consolePassword).isEmpty()) {
			out.add("% Login disabled on line, until 'password' is set");
		}
		if (login == Login.LOCAL && s.users.isEmpty()) out.add("% No local users yet: add one with 'username <name> secret <password>'");
		c.device().setChanged();
	}

	private static <D extends NetworkDeviceBlockEntity & IosCli.Device> void transport(IosCli.Call<D> c, List<String> words, List<String> out) {
		if (!vty(c)) {
			out.add("% transport input applies to vty lines (line vty 0 4)");
			return;
		}
		boolean telnet = false, ssh = false;
		for (String w : words) {
			String word = w.toLowerCase(Locale.ROOT);
			if ("telnet".startsWith(word)) telnet = true;
			else if ("ssh".startsWith(word)) ssh = true;
			else if ("all".startsWith(word)) telnet = ssh = true;
			else if (!"none".startsWith(word)) {
				out.add("% Use telnet, ssh, all or none");
				return;
			}
		}
		sec(c).allowTelnet = telnet;
		sec(c).allowSsh = ssh;
		c.device().setChanged();
	}

	private static void username(NetworkDeviceBlockEntity device, DeviceSecurity s, String[] args, List<String> out) {
		String name = args[1];
		int i = 2;
		if (i + 1 < args.length && "privilege".startsWith(args[i].toLowerCase(Locale.ROOT))) i += 2;
		if (i + 1 >= args.length) {
			out.add("% Usage: username <name> secret <password>   (or password <password>)");
			return;
		}
		String kind = args[i].toLowerCase(Locale.ROOT);
		String password = args[args.length - 1];
		boolean secret;
		if ("secret".startsWith(kind)) secret = true;
		else if ("password".startsWith(kind)) secret = false;
		else {
			out.add("% Usage: username <name> secret <password>   (or password <password>)");
			return;
		}
		s.users.put(name, new DeviceSecurity.User(password, secret));
		device.setChanged();
	}

	private static void generateKeys(NetworkDeviceBlockEntity device, DeviceSecurity s, int bits, List<String> out) {
		String host = device.getHostname();
		if (host.equals("Router") || host.equals("Switch")) {
			out.add("% Please define a hostname other than " + host + ".");
			return;
		}
		if (s.domainName.isEmpty()) {
			out.add("% Please define a domain-name first.");
			return;
		}
		if (bits < 360 || bits > 4096) {
			out.add("% Key size must be 360 to 4096 bits, e.g. 1024");
			return;
		}
		out.add("The name for the keys will be: " + host + "." + s.domainName);
		out.add("% The key modulus size is " + bits + " bits");
		out.add("% Generating " + bits + " bit RSA keys, keys will be non-exportable...[OK]");
		out.add("*Mar 1 00:12:31.443: %SSH-5-ENABLED: SSH 1.99 has been enabled");
		s.rsaBits = bits;
		device.setChanged();
	}
}
