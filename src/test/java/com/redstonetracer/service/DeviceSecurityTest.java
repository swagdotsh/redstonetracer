package com.redstonetracer.service;

import static org.junit.jupiter.api.Assertions.*;

import com.redstonetracer.CodecTestUtil;
import com.redstonetracer.service.DeviceSecurity.Login;
import com.redstonetracer.service.DeviceSecurity.Stage;
import com.redstonetracer.service.DeviceSecurity.User;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

class DeviceSecurityTest {
	@Test
	void enableSecretBeatsEnablePassword() {
		DeviceSecurity s = new DeviceSecurity();
		assertFalse(s.hasEnablePassword());
		s.enablePassword = "cisco";
		assertTrue(s.checkEnable("cisco"));
		s.enableSecret = "class";
		assertTrue(s.hasEnablePassword());
		assertTrue(s.checkEnable("class"));
		assertFalse(s.checkEnable("cisco"), "once a secret is set the plain password no longer works");
	}

	@Test
	void localUsers() {
		DeviceSecurity s = new DeviceSecurity();
		s.users.put("admin", new User("redstone", true));
		assertTrue(s.checkUser("admin", "redstone"));
		assertFalse(s.checkUser("admin", "Redstone"));
		assertFalse(s.checkUser("root", "redstone"));
	}

	@Test
	void consoleLoginStages() {
		DeviceSecurity s = new DeviceSecurity();
		assertFalse(s.lockConsole(), "no login configured");

		s.consoleLogin = Login.LINE;
		assertFalse(s.lockConsole(), "'login' without a password doesn't lock");
		s.consolePassword = "redstone";
		assertTrue(s.lockConsole());
		assertEquals(Stage.PASSWORD, s.consoleStage);

		s.consoleLogin = Login.LOCAL;
		assertFalse(s.lockConsole(), "'login local' with no users doesn't lock");
		s.users.put("admin", new User("pw", false));
		assertTrue(s.lockConsole());
		assertEquals(Stage.USERNAME, s.consoleStage);
	}

	@Test
	void transportInput() {
		DeviceSecurity s = new DeviceSecurity();
		assertEquals("all", s.transportText());
		s.allowTelnet = false;
		assertEquals("ssh", s.transportText());
		s.allowSsh = false;
		assertEquals("none", s.transportText());
		s.allowTelnet = true;
		assertEquals("telnet", s.transportText());
	}

	@Test
	void type7PasswordsHideButDontProtect() {
		String obscured = DeviceSecurity.obscure("cisco");
		assertTrue(obscured.startsWith("08"));
		assertEquals(2 + 2 * "cisco".length(), obscured.length());
		assertFalse(obscured.contains("cisco"));
		assertEquals(obscured, DeviceSecurity.obscure("cisco"), "same output every time");

		byte[] bytes = HexFormat.of().parseHex(obscured.substring(2));
		byte[] key = "redstone".getBytes(StandardCharsets.UTF_8);
		for (int i = 0; i < bytes.length; i++) bytes[i] ^= key[i % key.length];
		assertEquals("cisco", new String(bytes, StandardCharsets.UTF_8), "anyone can reverse it, like real type 7");
	}

	@Test
	void secretHashes() {
		String hash = DeviceSecurity.secretHash("class");
		assertTrue(hash.matches("\\$1\\$rt[A-Za-z0-9.]{4}\\$[A-Za-z0-9.]{22}"), hash);
		assertEquals(hash, DeviceSecurity.secretHash("class"));
		assertNotEquals(hash, DeviceSecurity.secretHash("Class"));
		assertFalse(hash.contains("class"));
	}

	@Test
	void runningConfigHonoursPasswordEncryption() {
		DeviceSecurity s = new DeviceSecurity();
		s.enableSecret = "class";
		s.enablePassword = "cisco";
		s.users.put("admin", new User("redstone", true));
		s.users.put("guest", new User("guest", false));
		s.domainName = "office.mc";
		s.sshVersion = 2;

		var plain = s.globalConfig();
		assertEquals("enable secret 5 " + DeviceSecurity.secretHash("class"), plain.get(0));
		assertEquals("enable password cisco", plain.get(1));
		assertEquals("username admin secret 5 " + DeviceSecurity.secretHash("redstone"), plain.get(2));
		assertEquals("username guest password guest", plain.get(3));
		assertTrue(plain.contains("ip domain-name office.mc"));
		assertTrue(plain.contains("ip ssh version 2"));

		s.encryptPasswords = true;
		var hidden = s.globalConfig();
		assertEquals("enable password 7 " + DeviceSecurity.obscure("cisco"), hidden.get(1));
		assertEquals("username guest password 7 " + DeviceSecurity.obscure("guest"), hidden.get(3));
	}

	@Test
	void lineConfig() {
		DeviceSecurity s = new DeviceSecurity();
		s.motd = "Authorised users only";
		s.consolePassword = "redstone";
		s.consoleLogin = Login.LINE;
		s.vtyLogin = Login.LOCAL;
		s.allowTelnet = false;
		var lines = s.lineConfig();
		assertEquals("banner motd ^CAuthorised users only^C", lines.get(0));
		int con = lines.indexOf("line con 0"), vty = lines.indexOf("line vty 0 4");
		assertTrue(con >= 0 && vty > con);
		assertEquals(" password redstone", lines.get(con + 1));
		assertEquals(" login", lines.get(con + 2));
		assertEquals(" login local", lines.get(vty + 1));
		assertEquals(" transport input ssh", lines.get(vty + 2));
	}

	@Test
	void resetForgetsEverything() {
		DeviceSecurity s = new DeviceSecurity();
		s.enableSecret = "x";
		s.users.put("a", new User("b", false));
		s.allowSsh = false;
		s.reset();
		assertEquals(new DeviceSecurity().save(), s.save());
	}

	@Test
	void savesAndLoads() {
		DeviceSecurity s = new DeviceSecurity();
		s.enableSecret = "class";
		s.consolePassword = "con";
		s.consoleLogin = Login.LOCAL;
		s.vtyPassword = "vty";
		s.vtyLogin = Login.NONE;
		s.allowTelnet = false;
		s.users.put("admin", new User("redstone", true));
		s.users.put("guest", new User("guest", false));
		s.domainName = "office.mc";
		s.rsaBits = 1024;
		s.sshVersion = 2;
		s.encryptPasswords = true;
		s.motd = "hi";

		DeviceSecurity loaded = new DeviceSecurity();
		loaded.load(CodecTestUtil.roundTrip(DeviceSecurity.Saved.CODEC, s.save()));
		assertEquals(s.save(), loaded.save());
		assertEquals(s.globalConfig(), loaded.globalConfig());
		assertEquals(s.lineConfig(), loaded.lineConfig());
	}

	@Test
	void unknownLoginModesFallBack() {
		DeviceSecurity s = new DeviceSecurity();
		s.load(CodecTestUtil.parse(DeviceSecurity.Saved.CODEC, "{\"ConsoleLogin\":\"MAGIC\",\"VtyLogin\":\"MAGIC\"}"));
		assertEquals(Login.NONE, s.consoleLogin);
		assertEquals(Login.LINE, s.vtyLogin);
	}
}
