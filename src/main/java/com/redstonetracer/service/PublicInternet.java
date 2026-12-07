package com.redstonetracer.service;

import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public final class PublicInternet {
	private PublicInternet() {}

	public static final String DNS_PRIMARY = "8.8.8.8";
	public static final String DNS_SECONDARY = "1.1.1.1";

	public record Site(String ip, String title, String[] names, Map<String, String> pages) {}

	private static final String STYLE = """
		<style>
		body { background: #f4f6fb; color: #222; }
		.top { background: %s; color: white; padding: 8px; }
		.top a { color: white; }
		.box { background: white; border: 1px solid #ccd; padding: 8px; margin: 8px 0; }
		h1 { margin: 0; }
		small { color: #667; }
		</style>""";

	private static String page(String color, String title, String body) {
		return "<html><head><title>" + title + "</title>" + STYLE.formatted(color) + "</head><body>" + body + "</body></html>";
	}

	private static final Map<String, Site> SITES = new LinkedHashMap<>();

	private static void site(String ip, String title, String[] names, String... pages) {
		Map<String, String> map = new LinkedHashMap<>();
		for (int i = 0; i + 1 < pages.length; i += 2) map.put(pages[i], pages[i + 1]);
		SITES.put(ip, new Site(ip, title, names, map));
	}

	static {
		site("93.184.216.34", "Example Domain", new String[] {"example.com", "www.example.com"},
			"index.html", page("#555", "Example Domain", """
				<div class="top"><h1>Example Domain</h1></div>
				<div class="box"><p>This domain is for use in examples and tutorials. If you can read this, your office is
				connected to the Internet: DNS found the name, NAT translated your private address, and the reply found
				its way back.</p>
				<p><a href="http://www.packetpedia.org">Learn how that worked on Packetpedia -&gt;</a></p></div>"""));

		site("198.51.100.20", "Packetpedia", new String[] {"packetpedia.org", "www.packetpedia.org"},
			"index.html", page("#2a6fb0", "Packetpedia", """
				<div class="top"><h1>Packetpedia</h1><small>the free networking encyclopedia</small></div>
				<div class="box"><h3>Articles</h3><ul>
				<li><a href="nat.html">NAT</a> &mdash; how a whole office shares one public address</li>
				<li><a href="dns.html">DNS</a> &mdash; turning names into addresses</li>
				<li><a href="vlan.html">VLANs</a> &mdash; several networks on one switch</li>
				</ul></div>"""),
			"nat.html", page("#2a6fb0", "NAT - Packetpedia", """
				<div class="top"><h1>Network Address Translation</h1></div>
				<div class="box"><p>Addresses like 192.168.x.x, 10.x.x.x and 172.16-31.x.x are <b>private</b>: anyone can use
				them inside a building, so the Internet won't route them. A router doing <b>NAT</b> rewrites the source
				address of packets leaving the office to its own public address, remembers the translation, and rewrites
				replies back.</p>
				<p><b>PAT</b> (NAT overload) lets every inside host share the one public address:</p>
				<pre>access-list 1 permit 192.168.1.0 0.0.0.255
				ip nat inside source list 1 interface g0/1 overload</pre>
				<p><a href="index.html">&lt;- Back</a></p></div>"""),
			"dns.html", page("#2a6fb0", "DNS - Packetpedia", """
				<div class="top"><h1>Domain Name System</h1></div>
				<div class="box"><p>Your PC asks its DNS server "what is the address of www.example.com?" and gets back
				93.184.216.34. The public DNS servers at 8.8.8.8 and 1.1.1.1 know every site on this Internet.</p>
				<p><a href="index.html">&lt;- Back</a></p></div>"""),
			"vlan.html", page("#2a6fb0", "VLANs - Packetpedia", """
				<div class="top"><h1>Virtual LANs</h1></div>
				<div class="box"><p>A VLAN splits one switch into several separate networks. <b>Access</b> ports belong to one
				VLAN; <b>trunk</b> ports carry all of them, tagging each frame with its VLAN number (802.1Q). To move
				traffic between VLANs you need a router, for example one sub-interface per VLAN on a single trunk
				("router on a stick").</p>
				<p><a href="index.html">&lt;- Back</a></p></div>"""));

		site("198.51.100.10", "Redstone News", new String[] {"redstonenews.net", "www.redstonenews.net"},
			"index.html", page("#b03030", "Redstone News", """
				<div class="top"><h1>Redstone News</h1><small>all the news that fits in a chunk</small></div>
				<div class="box"><h3>Office finally connected to the Internet</h3><p>Local network admin reports that after
				configuring NAT, staff can browse the web. "I just had to mark the inside and outside interfaces," they said.</p></div>
				<div class="box"><h3>Creepers: a growing threat to cable runs</h3><p>Experts recommend keeping spare Ethernet
				cables in a chest near the server room.</p></div>"""));

		site("198.51.100.30", "BlockBay", new String[] {"blockbay.shop", "www.blockbay.shop"},
			"index.html", page("#2c9a52", "BlockBay", """
				<div class="top"><h1>BlockBay</h1><small>buy and sell blocks</small></div>
				<div class="box"><table border="1" cellpadding="4"><tr><th>Item</th><th>Price</th></tr>
				<tr><td>Router</td><td>12 emeralds</td></tr><tr><td>24-port switch</td><td>9 emeralds</td></tr>
				<tr><td>Ethernet cable (x16)</td><td>2 emeralds</td></tr></table></div>"""));
	}

	public static @Nullable Site site(String ip) {
		return SITES.get(ip);
	}

	public static Iterable<Site> sites() {
		return SITES.values();
	}

	public static boolean isHost(String ip) {
		return SITES.containsKey(ip) || ip.equals(DNS_PRIMARY) || ip.equals(DNS_SECONDARY);
	}

	public static Map<String, String> builtInRecords() {
		Map<String, String> records = new LinkedHashMap<>();
		for (Site s : SITES.values()) for (String name : s.names()) records.put(name, s.ip());
		return records;
	}

	public static @Nullable ServerServices services(String ip, Map<String, String> extraRecords) {
		ServerServices svc = new ServerServices("internet");
		svc.webPages.clear();
		svc.ftpRunning = false;
		svc.ftpUsers.clear();
		if (ip.equals(DNS_PRIMARY) || ip.equals(DNS_SECONDARY)) {
			svc.httpRunning = false;
			svc.dnsRunning = true;
			svc.dnsRecords.putAll(builtInRecords());
			svc.dnsRecords.putAll(extraRecords);
			return svc;
		}
		Site site = SITES.get(ip);
		if (site == null) return null;
		svc.webPages.putAll(site.pages());
		return svc;
	}

	public static String nameOf(String ip) {
		if (ip.equals(DNS_PRIMARY) || ip.equals(DNS_SECONDARY)) return "public DNS " + ip;
		Site site = SITES.get(ip);
		return site == null ? ip : site.names()[site.names().length - 1];
	}
}
