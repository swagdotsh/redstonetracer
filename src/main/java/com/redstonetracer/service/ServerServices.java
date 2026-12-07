package com.redstonetracer.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public final class ServerServices {
	public boolean dnsRunning = false;
	public final LinkedHashMap<String, String> dnsRecords = new LinkedHashMap<>();

	public boolean httpRunning = true;
	public final LinkedHashMap<String, String> webPages = new LinkedHashMap<>();

	public boolean mailRunning = false;
	public String mailDomain = "";
	public final LinkedHashMap<String, String> mailUsers = new LinkedHashMap<>();
	public final Map<String, List<Mail>> mailboxes = new LinkedHashMap<>();

	public boolean ftpRunning = true;
	public final LinkedHashMap<String, String> ftpUsers = new LinkedHashMap<>();
	public final LinkedHashMap<String, String> ftpFiles = new LinkedHashMap<>();

	public ServerServices(String hostname) {
		resetDefaults(hostname);
	}

	private void resetDefaults(String hostname) {
		resetWebPages(hostname);
		ftpUsers.clear();
		ftpUsers.put("redstone", "redstone");
		ftpFiles.clear();
		ftpFiles.put("readme.txt", "Files on this FTP server can be downloaded with the FTP Client app on any PC.");
	}

	private void resetWebPages(String hostname) {
		webPages.clear();
		webPages.put("index.html", INDEX.replace("{host}", hostname));
		webPages.put("about.html", ABOUT.replace("{host}", hostname));
		webPages.put("helloworld.html", HELLO);
	}

	private static final String STYLE = """
		<style>
		  body { background: #eef1f5; color: #24292f; margin: 0; }
		  .banner { background: #1f6feb; color: white; padding: 12px; text-align: center; }
		  .banner h1 { margin: 0; }
		  .banner p { margin: 2px 0 0 0; color: #dbe7ff; }
		  .nav { background: #d5dde8; padding: 4px; text-align: center; }
		  .page { max-width: 760px; margin: 0 auto; padding: 0 10px; }
		  .card { background: white; border: 1px solid #c8d1dc; padding: 8px 12px; margin: 10px 0; }
		  .ok { color: #1a7f37; font-weight: bold; }
		  .muted { color: #6e7781; }
		  code { background: #eaeef2; }
		  th { background: #d5dde8; }
		  .footer { color: #6e7781; font-size: 12px; text-align: center; padding: 6px; }
		</style>""";

	private static final String NAV = """
		<div class="nav"><a href="index.html">Home</a> &nbsp;|&nbsp; <a href="about.html">About this server</a> &nbsp;|&nbsp; <a href="helloworld.html">Hello World</a></div>""";

	private static final String INDEX = """
		<!DOCTYPE html>
		<html>
		<head>
		<title>Welcome to {host}</title>
		""" + STYLE + """
		</head>
		<body>
		<div class="banner">
		  <h1>It works!</h1>
		  <p>You're looking at the web server on <b>{host}</b></p>
		</div>
		""" + NAV + """
		<div class="page">
		<div class="card">
		  <h2>Your network is up</h2>
		  <p class="ok">&#10004; This page crossed your network to reach you.</p>
		  <p>For it to load, all of these had to work:</p>
		  <ol>
		    <li>The name in the address bar was looked up on a <b>DNS server</b> (skipped if you typed an IP address).</li>
		    <li>Your PC found the next hop with <b>ARP</b>, and the <b>switches</b> carried the frames.</li>
		    <li>Each <b>router</b> on the way forwarded the packet towards this server, and the reply found its way back.</li>
		    <li>The server's <b>HTTP</b> service answered with <code>index.html</code>.</li>
		  </ol>
		</div>
		<div class="card">
		  <h3>Make this site yours</h3>
		  <p>Open this server, go to the <b>Services</b> tab and pick <b>HTTP</b>. Edit any page there, or press
		  <i>New page</i> and link to it with <code>&lt;a href="mypage.html"&gt;</code>.</p>
		  <p class="muted">Pages are real HTML with simple CSS: colours, backgrounds, borders, fonts sizes, lists and tables.</p>
		</div>
		</div>
		<p class="footer">Served by {host} - Redstone Tracer HTTP server</p>
		</body>
		</html>""";

	private static final String ABOUT = """
		<!DOCTYPE html>
		<html>
		<head>
		<title>About {host}</title>
		""" + STYLE + """
		</head>
		<body>
		<div class="banner"><h1>About {host}</h1></div>
		""" + NAV + """
		<div class="page">
		<div class="card">
		  <h3>Services on this server</h3>
		  <table border="1" cellpadding="4">
		    <tr><th>Service</th><th>Starts</th><th>Used by</th></tr>
		    <tr><td>HTTP</td><td>on</td><td>Web Browser, <code>curl</code></td></tr>
		    <tr><td>FTP</td><td>on (user redstone / redstone)</td><td>FTP Client</td></tr>
		    <tr><td>DNS</td><td>off</td><td>every app that uses names, <code>nslookup</code></td></tr>
		    <tr><td>Email</td><td>off</td><td>Email app</td></tr>
		    <tr><td>DHCP</td><td>off</td><td>IP Configuration, <code>dhclient</code></td></tr>
		  </table>
		</div>
		<div class="card">
		  <h3>Give this server a name</h3>
		  <p>On a server running DNS, add a record like <code>www.office.mc</code> pointing at this server's IP.
		  Then set that DNS server on your PCs and browse to <b>http://www.office.mc</b>.</p>
		  <h3>HTML you can use</h3>
		  <pre>&lt;h1 style="color: crimson"&gt;Big red title&lt;/h1&gt;
		&lt;p&gt;Some &lt;b&gt;bold&lt;/b&gt; and &lt;mark&gt;highlighted&lt;/mark&gt; text.&lt;/p&gt;
		&lt;a href="index.html"&gt;A link home&lt;/a&gt;</pre>
		</div>
		</div>
		<p class="footer">Served by {host} - Redstone Tracer HTTP server</p>
		</body>
		</html>""";

	private static final String HELLO = """
		<html>
		<head><title>Hello World</title></head>
		<body bgcolor="#fffbe6">
		<center>
		<h1 style="color: #d4380d">Hello, world!</h1>
		<p>If you can read this, your network can carry <b>HTTP</b>.</p>
		<p><a href="index.html">&lt;- Back home</a></p>
		</center>
		</body>
		</html>""";

	public List<Mail> mailbox(String user) {
		return mailboxes.computeIfAbsent(user, u -> new ArrayList<>());
	}

	public void save(ValueOutput out) {
		out.putBoolean("DnsRunning", dnsRunning);
		out.store("DnsRecords", Codecs.ORDERED_MAP, dnsRecords);
		out.putBoolean("HttpRunning", httpRunning);
		out.store("WebPages", Codecs.ORDERED_MAP, webPages);
		out.putBoolean("MailRunning", mailRunning);
		out.putString("MailDomain", mailDomain);
		out.store("MailUsers", Codecs.ORDERED_MAP, mailUsers);
		List<Mail> all = new ArrayList<>();
		mailboxes.values().forEach(all::addAll);
		out.store("Mailboxes", Mail.CODEC.listOf(), all);
		out.putBoolean("FtpRunning", ftpRunning);
		out.store("FtpUsers", Codecs.ORDERED_MAP, ftpUsers);
		out.store("FtpFiles", Codecs.ORDERED_MAP, ftpFiles);
		out.putBoolean("ServicesInitialized", true);
	}

	public void load(ValueInput in, String hostname) {
		if (!in.getBooleanOr("ServicesInitialized", false)) {
			resetDefaults(hostname);
			return;
		}
		dnsRunning = in.getBooleanOr("DnsRunning", false);
		replace(dnsRecords, in.read("DnsRecords", Codecs.ORDERED_MAP).orElse(new LinkedHashMap<>()));
		httpRunning = in.getBooleanOr("HttpRunning", true);
		replace(webPages, in.read("WebPages", Codecs.ORDERED_MAP).orElse(new LinkedHashMap<>()));
		String index = webPages.getOrDefault("index.html", "");
		if (index.contains("Edit it in the server's Services tab, under HTTP.") && !index.contains("<style>") && webPages.size() == 2) {
			resetWebPages(hostname);
		}
		mailRunning = in.getBooleanOr("MailRunning", false);
		mailDomain = in.getStringOr("MailDomain", "");
		replace(mailUsers, in.read("MailUsers", Codecs.ORDERED_MAP).orElse(new LinkedHashMap<>()));
		mailboxes.clear();
		in.read("Mailboxes", Mail.CODEC.listOf()).ifPresent(list -> list.forEach(m -> mailbox(Mail.user(m.to())).add(m)));
		ftpRunning = in.getBooleanOr("FtpRunning", true);
		replace(ftpUsers, in.read("FtpUsers", Codecs.ORDERED_MAP).orElse(new LinkedHashMap<>()));
		replace(ftpFiles, in.read("FtpFiles", Codecs.ORDERED_MAP).orElse(new LinkedHashMap<>()));
		if ("cisco".equals(ftpUsers.get("cisco"))) {
			LinkedHashMap<String, String> renamed = new LinkedHashMap<>();
			ftpUsers.forEach((user, password) -> {
				if (user.equals("cisco")) renamed.put("redstone", "redstone");
				else renamed.put(user, password);
			});
			replace(ftpUsers, renamed);
		}
		webPages.replaceAll((page, html) -> html.replace("on (user cisco / cisco)", "on (user redstone / redstone)"));
	}

	private static void replace(Map<String, String> target, Map<String, String> source) {
		target.clear();
		target.putAll(source);
	}
}
