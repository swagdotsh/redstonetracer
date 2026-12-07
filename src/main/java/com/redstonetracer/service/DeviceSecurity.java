package com.redstonetracer.service;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

public final class DeviceSecurity {
	public enum Login { NONE, LINE, LOCAL }

	public enum Stage { NONE, USERNAME, PASSWORD }

	public record User(String password, boolean secret) {}

	public String enableSecret = "";
	public String enablePassword = "";
	public String consolePassword = "";
	public Login consoleLogin = Login.NONE;
	public String vtyPassword = "";
	public Login vtyLogin = Login.LINE;
	public boolean allowTelnet = true;
	public boolean allowSsh = true;
	public final LinkedHashMap<String, User> users = new LinkedHashMap<>();
	public String domainName = "";
	public int rsaBits = 0;
	public int sshVersion = 0;
	public boolean encryptPasswords = false;
	public String motd = "";

	public String editingLine = "console";
	public int enableTries = 0;
	public Stage consoleStage = Stage.NONE;
	public String consoleUser = "";
	public int consoleTries = 0;

	public boolean hasEnablePassword() {
		return !enableSecret.isEmpty() || !enablePassword.isEmpty();
	}

	public boolean checkEnable(String attempt) {
		if (!enableSecret.isEmpty()) return enableSecret.equals(attempt);
		return enablePassword.equals(attempt);
	}

	public boolean checkUser(String user, String password) {
		User u = users.get(user);
		return u != null && u.password().equals(password);
	}

	public boolean lockConsole() {
		consoleTries = 0;
		consoleUser = "";
		if (consoleLogin == Login.LINE && !consolePassword.isEmpty()) consoleStage = Stage.PASSWORD;
		else if (consoleLogin == Login.LOCAL && !users.isEmpty()) consoleStage = Stage.USERNAME;
		else consoleStage = Stage.NONE;
		enableTries = 0;
		return consoleStage != Stage.NONE;
	}

	public String transportText() {
		if (allowTelnet && allowSsh) return "all";
		if (allowTelnet) return "telnet";
		if (allowSsh) return "ssh";
		return "none";
	}

	public void reset() {
		enableSecret = "";
		enablePassword = "";
		consolePassword = "";
		consoleLogin = Login.NONE;
		vtyPassword = "";
		vtyLogin = Login.LINE;
		allowTelnet = true;
		allowSsh = true;
		users.clear();
		domainName = "";
		rsaBits = 0;
		sshVersion = 0;
		encryptPasswords = false;
		motd = "";
		consoleStage = Stage.NONE;
		enableTries = 0;
	}

	public static String secretHash(String password) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(("rt:" + password).getBytes(StandardCharsets.UTF_8));
			String text = Base64.getEncoder().withoutPadding().encodeToString(digest).replace('+', '.').replace('/', '.');
			return "$1$rt" + text.substring(0, 4) + "$" + text.substring(4, 26);
		} catch (NoSuchAlgorithmException e) {
			return "$1$rt$" + Integer.toHexString(password.hashCode());
		}
	}

	public static String obscure(String password) {
		byte[] key = "redstone".getBytes(StandardCharsets.UTF_8);
		byte[] bytes = password.getBytes(StandardCharsets.UTF_8);
		StringBuilder sb = new StringBuilder("08");
		for (int i = 0; i < bytes.length; i++) sb.append(String.format(Locale.ROOT, "%02X", (bytes[i] ^ key[i % key.length]) & 0xFF));
		return sb.toString();
	}

	public String passwordLine(String keyword, String password) {
		return encryptPasswords ? keyword + " 7 " + obscure(password) : keyword + " " + password;
	}

	public List<String> globalConfig() {
		List<String> out = new ArrayList<>();
		if (!enableSecret.isEmpty()) out.add("enable secret 5 " + secretHash(enableSecret));
		if (!enablePassword.isEmpty()) out.add(passwordLine("enable password", enablePassword));
		users.forEach((name, u) -> out.add(u.secret()
			? "username " + name + " secret 5 " + secretHash(u.password())
			: "username " + name + " " + passwordLine("password", u.password())));
		if (!domainName.isEmpty()) out.add("ip domain-name " + domainName);
		if (sshVersion > 0) out.add("ip ssh version " + sshVersion);
		return out;
	}

	public List<String> lineConfig() {
		List<String> out = new ArrayList<>();
		if (!motd.isEmpty()) {
			out.add("banner motd ^C" + motd + "^C");
			out.add("!");
		}
		out.add("line con 0");
		if (!consolePassword.isEmpty()) out.add(" " + passwordLine("password", consolePassword));
		if (consoleLogin == Login.LINE) out.add(" login");
		if (consoleLogin == Login.LOCAL) out.add(" login local");
		out.add("!");
		out.add("line vty 0 4");
		if (!vtyPassword.isEmpty()) out.add(" " + passwordLine("password", vtyPassword));
		if (vtyLogin == Login.LINE) out.add(" login");
		if (vtyLogin == Login.LOCAL) out.add(" login local");
		if (!transportText().equals("all")) out.add(" transport input " + transportText());
		out.add("!");
		return out;
	}

	private record SavedUser(String name, String password, boolean secret) {
		static final Codec<SavedUser> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("Name").forGetter(SavedUser::name),
			Codec.STRING.fieldOf("Password").forGetter(SavedUser::password),
			Codec.BOOL.optionalFieldOf("Secret", false).forGetter(SavedUser::secret)
		).apply(i, SavedUser::new));
	}

	public record Saved(String enableSecret, String enablePassword, String consolePassword, String consoleLogin, String vtyPassword,
						String vtyLogin, boolean telnet, boolean ssh, List<SavedUser> users, String domainName, int rsaBits, int sshVersion,
						boolean encrypt, String motd) {
		public static final Codec<Saved> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.optionalFieldOf("EnableSecret", "").forGetter(Saved::enableSecret),
			Codec.STRING.optionalFieldOf("EnablePassword", "").forGetter(Saved::enablePassword),
			Codec.STRING.optionalFieldOf("ConsolePassword", "").forGetter(Saved::consolePassword),
			Codec.STRING.optionalFieldOf("ConsoleLogin", "NONE").forGetter(Saved::consoleLogin),
			Codec.STRING.optionalFieldOf("VtyPassword", "").forGetter(Saved::vtyPassword),
			Codec.STRING.optionalFieldOf("VtyLogin", "LINE").forGetter(Saved::vtyLogin),
			Codec.BOOL.optionalFieldOf("Telnet", true).forGetter(Saved::telnet),
			Codec.BOOL.optionalFieldOf("Ssh", true).forGetter(Saved::ssh),
			SavedUser.CODEC.listOf().optionalFieldOf("Users", List.of()).forGetter(Saved::users),
			Codec.STRING.optionalFieldOf("DomainName", "").forGetter(Saved::domainName),
			Codec.INT.optionalFieldOf("RsaBits", 0).forGetter(Saved::rsaBits),
			Codec.INT.optionalFieldOf("SshVersion", 0).forGetter(Saved::sshVersion),
			Codec.BOOL.optionalFieldOf("Encrypt", false).forGetter(Saved::encrypt),
			Codec.STRING.optionalFieldOf("Motd", "").forGetter(Saved::motd)
		).apply(i, Saved::new));
	}

	public Saved save() {
		List<SavedUser> list = new ArrayList<>();
		users.forEach((name, u) -> list.add(new SavedUser(name, u.password(), u.secret())));
		return new Saved(enableSecret, enablePassword, consolePassword, consoleLogin.name(), vtyPassword, vtyLogin.name(), allowTelnet, allowSsh,
			list, domainName, rsaBits, sshVersion, encryptPasswords, motd);
	}

	public void load(Saved s) {
		reset();
		enableSecret = s.enableSecret();
		enablePassword = s.enablePassword();
		consolePassword = s.consolePassword();
		consoleLogin = parseLogin(s.consoleLogin(), Login.NONE);
		vtyPassword = s.vtyPassword();
		vtyLogin = parseLogin(s.vtyLogin(), Login.LINE);
		allowTelnet = s.telnet();
		allowSsh = s.ssh();
		s.users().forEach(u -> users.put(u.name(), new User(u.password(), u.secret())));
		domainName = s.domainName();
		rsaBits = s.rsaBits();
		sshVersion = s.sshVersion();
		encryptPasswords = s.encrypt();
		motd = s.motd();
	}

	private static Login parseLogin(String text, Login fallback) {
		try {
			return Login.valueOf(text);
		} catch (IllegalArgumentException e) {
			return fallback;
		}
	}
}
