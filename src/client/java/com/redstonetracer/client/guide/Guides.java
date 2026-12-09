package com.redstonetracer.client.guide;

import java.util.List;

public final class Guides {
	private Guides() {}

	public record Guide(String id, String title, String html) {}

	private static final String STYLE = """
		<style>
		body { background: #f6f7fa; color: #20242a; }
		h2 { color: #1d4f91; margin: 0 0 4px 0; }
		h3 { color: #1d4f91; }
		pre { background: #20252c; color: #b8f0b0; padding: 4px; }
		.tip { background: #fff6d6; border: 1px solid #e0c060; padding: 4px; }
		.note { color: #5a6170; }
		code { color: #8a2c2c; }
		td { padding: 2px 6px; }
		</style>""";

	private static Guide guide(String id, String title, String body) {
		return new Guide(id, title, "<html><head><title>" + title + "</title>" + STYLE + "</head><body>" + body + "</body></html>");
	}

	public static final List<Guide> ALL = List.of(
		guide("start", "Getting started", """
			<h2>Getting started</h2>
			<p>Redstone Tracer turns Minecraft into a network lab, a bit like a network simulator for the classroom. Everything is in the
			<b>Redstone Tracer</b> creative tab:</p>
			<table border="1">
			<tr><td><b>PC</b></td><td>a Linux desktop with apps and a terminal</td></tr>
			<tr><td><b>Laptop</b></td><td>the same, but with Wi-Fi instead of a cable</td></tr>
			<tr><td><b>Server</b></td><td>a PC that also runs DHCP, DNS, web, email and FTP services</td></tr>
			<tr><td><b>Printer</b></td><td>a network printer: PCs print to it, paper comes out</td></tr>
			<tr><td><b>IP Phone</b></td><td>a desk phone that registers with a router and makes calls</td></tr>
			<tr><td><b>Switch</b></td><td>24 FastEthernet ports + 2 Gigabit uplinks; supports VLANs</td></tr>
			<tr><td><b>Router</b></td><td>4 Gigabit ports; moves packets between networks; NAT; call manager</td></tr>
			<tr><td><b>Access Point</b></td><td>a Wi-Fi network for laptops</td></tr>
			<tr><td><b>Internet</b></td><td>the cloud: public websites and DNS, reached through NAT</td></tr>
			</table>
			<h3>Cables</h3>
			<p>Cables have their own creative tab. Hold one, right-click a device and <b>pick a port</b>, then right-click the
			other device and pick a port there. The <b>lightning bolt</b> (Automatically Choose Connection Type) picks the right
			cable for you. Crouch to cancel a half-made connection; sneak-right-click a device to unplug all its cables. See <a href="guide:cables">Cables</a>.</p>
			<h3>Lights</h3>
			<p>The LED on each device blinks <b>orange</b> while it boots (wait a few seconds before using it),
			<b>red</b> when it has no working link, and <b>green</b> when it is connected.</p>
			<h3>Windows</h3>
			<p>Right-click a device to open it. Tabs along the top: <b>Config</b> (settings, like Packet Tracer's Config tab),
			<b>Desktop</b> (apps), <b>Services</b> (servers), and <b>Terminal</b>/<b>CLI</b>.</p>
			<p><b>Undo</b> and <b>Redo</b> in the title bar (or Ctrl+Z and Ctrl+Y) take back changes made in the window or the
			CLI. They never unplug cables.</p>
			<h3>Survival and multiplayer</h3>
			<p>Everything can be crafted, mostly from <b>copper</b>, iron and redstone: open the recipe book once you have a copper
			ingot. Ethernet cables are string + copper + string; add redstone for a cross-over cable, light blue dye for a console
			cable, or a clock to turn a serial DTE cable into the DCE end.</p>
			<p>Whoever places a device owns it. Click <b>Lock</b> in the device window's title bar and only you (and operators)
			can open it, plug cables into it or break it. Telnet and SSH still work: protect those with passwords.
			A lab board's owner can always edit it.</p>
			<p>Next: <a href="guide:lan">build your first LAN -&gt;</a></p>"""),

		guide("lan", "Your first LAN", """
			<h2>Your first LAN</h2>
			<p>Place two PCs and a switch, and cable each PC to the switch. Wait for the lights to go green.</p>
			<h3>Give each PC an address</h3>
			<p>Open PC 1 -&gt; Desktop -&gt; <b>IP Configuration</b>, choose Static and enter 192.168.1.10 / 255.255.255.0.
			Give PC 2 192.168.1.11. Or use the terminal:</p>
			<pre>ip addr add 192.168.1.10/24 dev eth0</pre>
			<h3>Test it</h3>
			<pre>ping 192.168.1.11</pre>
			<p>Replies mean the two PCs can talk. Watch the cables: each packet runs along them as a coloured dot.</p>
			<div class="tip">Both PCs must be in the same subnet (192.168.1.x with mask 255.255.255.0) to talk directly.
			Different subnets need a router.</div>
			<p>Next: <a href="guide:dhcp">hand out addresses automatically with DHCP -&gt;</a></p>"""),

		guide("dhcp", "DHCP", """
			<h2>DHCP: automatic addresses</h2>
			<ol>
			<li>Add a server to the switch and give it a static address, e.g. 192.168.1.2/24.</li>
			<li>Server -&gt; <b>Services</b> -&gt; DHCP: add a pool (network 192.168.1.0, mask 255.255.255.0, range .100 to .200,
			gateway 192.168.1.1, DNS 192.168.1.2) and turn the service on.</li>
			<li>On each PC: IP Configuration -&gt; <b>DHCP</b>, or in the terminal:</li>
			</ol>
			<pre>dhclient eth0</pre>
			<p>The server's terminal shows who got what: <code>dhcp leases</code>.</p>
			<div class="tip">DHCP requests are broadcasts, so they stop at routers. For clients on another network, set
			<code>ip helper-address &lt;server-ip&gt;</code> on the router interface facing them.</div>
			<h3>Or let the router do it</h3>
			<p>A router can hand out addresses itself, no server needed:</p>
			<pre>ip dhcp excluded-address 192.168.1.1 192.168.1.10
			ip dhcp pool LAN
			 network 192.168.1.0 255.255.255.0
			 default-router 192.168.1.1
			 dns-server 8.8.8.8</pre>
			<p>Make one pool per network. Clients on a sub-interface or behind a helper address get an address from the
			pool that matches their network. Check with <code>show ip dhcp binding</code> and <code>show ip dhcp pool</code>;
			<code>clear ip dhcp binding *</code> forgets every lease.</p>"""),

		guide("dns", "DNS and the web", """
			<h2>DNS and the web</h2>
			<p>Every server hosts an example website and has HTTP turned on. Browse to it from a PC:
			Desktop -&gt; <b>Web Browser</b> -&gt; <code>http://192.168.1.2</code>.</p>
			<h3>Names instead of numbers</h3>
			<ol>
			<li>Server -&gt; Services -&gt; DNS: add a record <code>www.office.mc</code> -&gt; 192.168.1.2 and turn DNS on.</li>
			<li>Point the PCs at it (IP Configuration DNS field, the DHCP pool's DNS, or <code>resolvectl dns eth0 192.168.1.2</code>).</li>
			<li>Browse to <code>http://www.office.mc</code>, or try <code>nslookup www.office.mc</code>.</li>
			</ol>
			<p>Edit the pages under Services -&gt; HTTP. Real HTML and CSS work.</p>"""),

		guide("routing", "Routing between networks", """
			<h2>Routing between networks</h2>
			<p>A router joins networks. Each interface gets an address in the network it faces, and PCs use that address as
			their <b>default gateway</b>.</p>
			<pre>enable
			configure terminal
			interface g0/0
			 ip address 192.168.1.1 255.255.255.0
			 no shutdown
			interface g0/1
			 ip address 192.168.2.1 255.255.255.0
			 no shutdown
			end
			show ip interface brief</pre>
			<p>Router interfaces start <b>shut down</b>, like on a real router: don't forget <code>no shutdown</code>.</p>
			<h3>More than one router</h3>
			<p>Routers only know their own networks. Tell them about the others with static routes:</p>
			<pre>ip route 192.168.3.0 255.255.255.0 10.0.0.2
			ip route 0.0.0.0 0.0.0.0 10.0.0.2      (default route)</pre>
			<p>Check with <code>show ip route</code>, and test from a PC with <code>traceroute</code>.</p>
			<p>With lots of routers, static routes get tedious: let the routers work it out with
			<b>dynamic routing</b> (next guide).</p>"""),

		guide("dynamic", "Dynamic routing (RIP and OSPF)", """
			<h2>Dynamic routing</h2>
			<p>Routers running a routing protocol find each other and share the networks they know about. Pull a cable and
			they route around it.</p>
			<h3>RIP</h3>
			<p>Simple: picks the path with the fewest routers (hops), up to 15. On every router, list the networks it is
			directly connected to:</p>
			<pre>router rip
			 version 2
			 no auto-summary
			 network 192.168.1.0
			 network 10.0.0.0</pre>
			<p>RIP networks are classful: <code>network 10.0.0.0</code> covers every 10.x.x.x interface.</p>
			<h3>OSPF</h3>
			<p>Picks the fastest path (cost: Gigabit = 1, serial = 64). Neighbours must be in the same <b>area</b>:</p>
			<pre>router ospf 1
			 router-id 1.1.1.1
			 network 192.168.1.0 0.0.0.255 area 0
			 network 10.0.0.0 0.0.0.3 area 0</pre>
			<p>The wildcard is the mask flipped: 255.255.255.0 -&gt; 0.0.0.255.</p>
			<h3>Useful extras</h3>
			<pre>passive-interface g0/0          advertise the LAN but don't talk to it
			default-information originate   share this router's default route</pre>
			<p>Check with <code>show ip route</code> (R = RIP, O = OSPF), <code>show ip protocols</code> and
			<code>show ip ospf neighbor</code>. <code>show ip ospf interface brief</code> lists each OSPF interface with its
			area, cost and neighbour count.</p>
			<div class="tip">Routes compare like on a real router: longest match wins, then the lowest distance
			(connected 0, static 1, OSPF 110, RIP 120).</div>"""),

		guide("security", "Device security", """
			<h2>Securing routers and switches</h2>
			<h3>Passwords</h3>
			<pre>enable secret class            password for enable
			line console 0
			 password redstone
			 login
			service password-encryption    hide plain passwords in the config
			banner motd #Authorised users only#</pre>
			<p>Close the terminal and open it again to see the login prompt. Passwords are hidden as you type.</p>
			<h3>Remote access (Telnet and SSH)</h3>
			<p>Routers can be managed from a PC over the network. Telnet sends everything in plain text; SSH is encrypted
			and needs a user account:</p>
			<pre>hostname R1
			ip domain-name office.mc
			crypto key generate rsa general-keys modulus 1024
			ip ssh version 2
			username admin secret redstone
			line vty 0 4
			 login local
			 transport input ssh</pre>
			<p>Then from a PC: <code>ssh admin@192.168.1.1</code> (or <code>telnet 192.168.1.1</code> with
			<code>transport input telnet</code> and a line password). Type <code>exit</code> to leave.</p>
			<div class="tip">Switches here have no IP address of their own, so Telnet and SSH only reach routers.</div>
			<h3>Extended access lists</h3>
			<p>Standard lists (1-99) only look at the source. Extended lists (100-199) match protocol, source, destination
			and port, and filter traffic on an interface:</p>
			<pre>access-list 101 deny tcp 192.168.2.0 0.0.0.255 host 192.168.1.2 eq www
			access-list 101 permit ip any any
			interface g0/1
			 ip access-group 101 in</pre>
			<p>Ports: www, ftp, telnet, 22 (ssh), smtp, pop3, domain, or a number. Every list ends with a hidden
			<b>deny everything</b>, so finish with a permit. <code>show access-lists</code> counts the matches, and
			<code>show ip interface g0/1</code> shows which lists an interface uses.</p>
			<h3>Port security on switches</h3>
			<pre>interface fa0/1
			 switchport mode access
			 switchport port-security
			 switchport port-security maximum 1
			 switchport port-security mac-address sticky
			 switchport port-security violation shutdown</pre>
			<p>Plug a different PC into that port and it goes <b>err-disabled</b>. Bring it back with <code>shutdown</code>
			then <code>no shutdown</code>. Check with <code>show port-security</code>.</p>"""),

		guide("vlan", "VLANs", """
			<h2>VLANs</h2>
			<p>A VLAN splits one switch into separate networks: PCs in VLAN 10 can't reach PCs in VLAN 20, even on the same
			switch. Every port starts in VLAN 1.</p>
			<h3>Create VLANs and assign ports</h3>
			<pre>enable
			configure terminal
			vlan 10
			 name Sales
			vlan 20
			 name Office
			interface range fa0/1 - 8
			 switchport mode access
			 switchport access vlan 10
			interface range fa0/9 - 16
			 switchport access vlan 20
			end
			show vlan brief</pre>
			<p>Or use the switch's Config tab: the <b>VLAN Database</b> page, and the VLAN settings on each port's page.</p>
			<h3>Trunks: VLANs across switches</h3>
			<p>To carry several VLANs over one cable between switches, make the port at <b>both</b> ends a trunk.
			Frames are tagged with their VLAN number (802.1Q), except the native VLAN (1 by default).</p>
			<pre>interface fa0/24
			 switchport mode trunk
			show interfaces trunk</pre>
			<h3>Allowed VLANs</h3>
			<p>A trunk carries every VLAN unless you limit it. Pings across a trunk that doesn't allow their VLAN fail, and
			the <code>Why:</code> line says which trunk.</p>
			<pre>switchport trunk allowed vlan 10,20
			switchport trunk allowed vlan add 30
			switchport trunk allowed vlan remove 20
			switchport trunk allowed vlan all</pre>
			<h3>Native VLAN mismatch</h3>
			<p>Both ends of a trunk must use the same native VLAN. If they don't, untagged frames jump from one VLAN to the
			other. Switches warn about it through CDP: look in <code>show logging</code>, or in <code>show cdp neighbors detail</code>
			for each neighbor's native VLAN.</p>
			<pre>switchport trunk native vlan 99</pre>
			<p>Next: <a href="guide:stick">routing between VLANs -&gt;</a></p>"""),

		guide("save", "Saving configs", """
			<h2>Running and startup config</h2>
			<p>Routers and switches keep two configs, like real Cisco gear:</p>
			<table border="1">
			<tr><td><b>running-config</b></td><td>what the device is doing now. Every command changes it.</td></tr>
			<tr><td><b>startup-config</b></td><td>what it loads when it starts. Only changes when you save.</td></tr>
			</table>
			<pre>copy running-config startup-config
			write memory
			show startup-config</pre>
			<p><code>reload</code> restarts the device. Anything you didn't save is lost, so it asks first:</p>
			<pre>R1#reload
			System configuration has been modified. Save? [yes/no]: no
			Proceed with reload? [confirm]</pre>
			<p><code>erase startup-config</code> (or <code>write erase</code>) then <code>reload</code> puts a device back to a blank
			config. Cables stay plugged in.</p>
			<p>The Config tab's Settings page shows whether the startup config is saved, with <b>Save</b> and <b>Erase</b> buttons.</p>
			<p class="note">Your world still saves everything: unsaved changes are only lost when the device reloads. Devices
			from before this version start with their current config saved.</p>
			<h3>CDP: who's on the other end?</h3>
			<p>Cisco Discovery Protocol tells a router or switch about the Cisco devices cabled to it: switches, routers, IP phones
			and access points. PCs don't send CDP.</p>
			<pre>show cdp neighbors
			show cdp neighbors detail</pre>
			<p>The detail view shows each neighbor's IP address, which helps when you've forgotten how a lab is wired.
			<code>no cdp enable</code> on an interface (towards an ISP, say) or <code>no cdp run</code> turns it off.</p>"""),

		guide("stp", "Spanning tree (STP)", """
			<h2>Spanning tree</h2>
			<p>Two cables between switches give a spare path if one breaks, but they also make a <b>loop</b>. A broadcast
			(like ARP) would go round the loop forever: a <b>broadcast storm</b>. Spanning tree stops this by blocking one port
			in every loop. If a cable breaks, the blocked port takes over.</p>
			<p>Switches run spanning tree for every VLAN on their own (PVST+). A blocked port's end of the cable turns
			<b>amber</b>.</p>
			<h3>How it picks</h3>
			<ol>
			<li><b>Root bridge</b>: the switch with the lowest bridge ID (priority, then MAC address).</li>
			<li><b>Root port</b>: on every other switch, the port with the cheapest path to the root
			(100 Mb/s costs 19, 1 Gb/s costs 4).</li>
			<li><b>Designated port</b>: on each link, the end closer to the root forwards.</li>
			<li>Every other port <b>blocks</b>.</li>
			</ol>
			<h3>Try it</h3>
			<p>Cable three switches in a triangle, then on any of them:</p>
			<pre>show spanning-tree
			show spanning-tree vlan 1
			show spanning-tree summary</pre>
			<p>Pick the root yourself (lower priority wins, in steps of 4096):</p>
			<pre>configure terminal
			spanning-tree vlan 1 root primary
			spanning-tree vlan 1 priority 4096</pre>
			<h3>Edge ports</h3>
			<pre>interface fa0/1
			spanning-tree portfast
			spanning-tree bpduguard enable</pre>
			<p>With <b>BPDU guard</b>, plugging a switch into the port err-disables it. Unplug the switch, then
			<code>shutdown</code> and <code>no shutdown</code> to bring the port back.</p>
			<p class="tip"><code>no spanning-tree vlan 1</code> turns spanning tree off. With a loop, VLAN 1 then fills with a
			broadcast storm and nothing on it can ping.</p>
			<p class="note">Ports go straight to forwarding here: the 30-second listening and learning wait isn't simulated.</p>
			<h3>EtherChannel: use both cables</h3>
			<p>Two cables between the same switches make a loop, so STP blocks one. Bundle them into an <b>EtherChannel</b> and
			they act as one faster link that STP doesn't block. Do it on <b>both</b> switches:</p>
			<pre>interface range g0/1 - 2
			 channel-group 1 mode active
			interface port-channel 1
			 switchport mode trunk
			show etherchannel summary</pre>
			<table border="1">
			<tr><td><b>active</b> / <b>passive</b></td><td>LACP. At least one end must be active.</td></tr>
			<tr><td><b>desirable</b> / <b>auto</b></td><td>PAgP (Cisco only). At least one end must be desirable.</td></tr>
			<tr><td><b>on</b></td><td>No negotiation: both ends must be on.</td></tr>
			</table>
			<p>Every port in the bundle needs the same VLAN settings, so configure them through <code>interface port-channel 1</code>.
			A port that differs is <b>suspended</b> (s in the summary); one whose modes don't negotiate stays <b>stand-alone</b> (I).</p>"""),

		guide("stick", "Router on a stick", """
			<h2>Router on a stick</h2>
			<p>To let VLANs talk to each other you need a router. Instead of one cable per VLAN, use one trunk cable and a
			<b>sub-interface</b> per VLAN.</p>
			<h3>On the switch</h3>
			<pre>interface fa0/24
			 switchport mode trunk</pre>
			<h3>On the router (plugged into fa0/24 with g0/0)</h3>
			<pre>interface g0/0
			 no shutdown
			interface g0/0.10
			 encapsulation dot1Q 10
			 ip address 192.168.10.1 255.255.255.0
			interface g0/0.20
			 encapsulation dot1Q 20
			 ip address 192.168.20.1 255.255.255.0</pre>
			<p>PCs in VLAN 10 use gateway 192.168.10.1, PCs in VLAN 20 use 192.168.20.1. The router's Config tab can also add
			sub-interfaces: open Gi0/0, type the VLAN at the bottom and press <b>Add .VLAN</b>.</p>
			<div class="tip">DHCP for several VLANs: one server, one pool per VLAN, and <code>ip helper-address</code> on each
			sub-interface.</div>"""),

		guide("wifi", "Wi-Fi and laptops", """
			<h2>Wi-Fi and laptops</h2>
			<p>Laptops have no Ethernet port: they join an <b>Access Point</b>.</p>
			<ol>
			<li>Place an access point and cable its port to a switch.</li>
			<li>Open it -&gt; Config -&gt; <b>Wireless</b>: set an SSID (network name) and, optionally, a WPA2 password
			(8+ characters). Save.</li>
			<li>Place a laptop within 20 blocks. Open it -&gt; Desktop -&gt; <b>Wireless</b>, pick the network, type the
			password and press Connect. The laptop asks for an address by DHCP on its own (unless you gave it a static one).</li>
			</ol>
			<p>From the laptop's terminal:</p>
			<pre>nmcli dev wifi list
			nmcli dev wifi connect OfficeWiFi password secret123
			ip a</pre>
			<p>The access point is a simple bridge: laptops end up in the same network (and VLAN) as the switch port it's
			plugged into. Move the laptop too far away and it loses the connection.</p>
			<p>The light under a laptop's screen shows its state: <b>orange</b> blinking fast while it starts up,
			<b>red</b> blinking when it isn't connected to a network (or is out of range), and <b>green</b> flickering
			when it's connected.</p>
			<div class="tip">Look at an access point, or hold an access point or laptop, to see its 20-block range as a
			blue sphere (grey when the radio is off). Turn it off with <i>Show Wi-Fi range</i> in the mod settings.</div>"""),

		guide("nat", "NAT and the Internet", """
			<h2>NAT and the Internet</h2>
			<p>The <b>Internet</b> block is the outside world: public websites (www.example.com, www.packetpedia.org,
			www.redstonenews.net, www.blockbay.shop) and public DNS servers at 8.8.8.8 and 1.1.1.1.</p>
			<p>Private addresses (192.168.x.x, 10.x.x.x, 172.16-31.x.x) aren't allowed on the Internet: packets from them
			are dropped. A router doing <b>NAT</b> swaps them for its public address.</p>
			<h3>1. Connect to your ISP</h3>
			<p>Cable a router port to the Internet block. Its Config tab shows the address for each port, e.g. port Eth0:</p>
			<pre>interface g0/1
			 ip address 203.0.113.2 255.255.255.0
			 ip nat outside
			 no shutdown
			ip route 0.0.0.0 0.0.0.0 203.0.113.1</pre>
			<h3>2. Turn on NAT overload (PAT)</h3>
			<pre>interface g0/0
			 ip nat inside
			access-list 1 permit 192.168.1.0 0.0.0.255
			ip nat inside source list 1 interface g0/1 overload</pre>
			<p>Or the router's Config tab -&gt; <b>NAT</b>: enter the inside network, pick the outside interface and press
			Turn on PAT.</p>
			<h3>3. Use public DNS</h3>
			<p>Give the PCs DNS server 8.8.8.8 (or your own DNS server), then browse to <code>http://www.example.com</code>.
			<code>show ip nat translations</code> on the router lists who is talking to whom.</p>
			<h3>Hosting a public server</h3>
			<p>Static NAT maps one public address to an inside server, so the Internet can reach it:</p>
			<pre>ip nat inside source static 192.168.1.2 203.0.113.10</pre>
			<p>Then add a name for it on the Internet block's Config tab -&gt; Public DNS (e.g. www.myoffice.com -&gt;
			203.0.113.10). Another office on another Internet port can now browse to it.</p>"""),

		guide("mail", "Email and FTP", """
			<h2>Email and FTP</h2>
			<h3>Email</h3>
			<ol>
			<li>Server -&gt; Services -&gt; EMAIL: set a domain (e.g. office.mc), add users with passwords, turn it on.</li>
			<li>Add a DNS record for the mail server, e.g. mail.office.mc.</li>
			<li>On each PC: Desktop -&gt; Email -&gt; Settings: your name, address (bob@office.mc), incoming and outgoing
			server (mail.office.mc), user name and password.</li>
			</ol>
			<p>Mail to another domain is relayed: the sending server looks up the other domain in its own DNS server.</p>
			<h3>FTP</h3>
			<p>Servers run FTP with user <b>redstone</b> / password <b>redstone</b>. Use Desktop -&gt; FTP Client to log in,
			upload files from the Text Editor and download them on another PC.</p>"""),

		guide("cables", "Cables", """
			<h2>Cables</h2>
			<p>Like Packet Tracer's Connections, there are several kinds of cable:</p>
			<table border="1">
			<tr><td><b>Automatically Choose</b></td><td>the lightning bolt: becomes whichever cable the two ports need</td></tr>
			<tr><td><b>Copper Straight-Through</b> (blue)</td><td>between unlike devices: PC, server, printer, phone, router or AP to a switch; router to the Internet</td></tr>
			<tr><td><b>Copper Cross-Over</b> (red, dashed)</td><td>between like devices: switch to switch, PC to PC, PC to router, router to router</td></tr>
			<tr><td><b>Fiber</b> (orange)</td><td>between Gigabit fiber ports (switch Gi0/1-2, router, Internet); reaches 64 blocks instead of 24</td></tr>
			<tr><td><b>Console</b> (light blue)</td><td>from a PC's or laptop's RS232 port to a router's or switch's Console port</td></tr>
			<tr><td><b>Serial DCE / DTE</b> (dark red)</td><td>router to router over a WAN: between Serial0/0/0 and 0/0/1 ports</td></tr>
			</table>
			<h3>Picking ports</h3>
			<p>Right-clicking a device with a cable opens its port list. Grey ports are taken or don't fit the cable (fiber
			won't go into a FastEthernet port). <b>Gold</b> ports take the cable, but the link stays down because it's the
			wrong copper type, exactly like a red link in Packet Tracer. <b>Pick for me</b> chooses a good free port. Don't
			want the menu? Turn off <i>Choose cable ports</i> in the mod settings.</p>
			<h3>Console</h3>
			<p>Run a console cable from a PC's RS232 port to a router's Console port, then on the PC's terminal:</p>
			<pre>screen /dev/ttyS0 9600</pre>
			<p>You're now on the router's CLI, as if it were your own terminal. Type <code>~.</code> on its own line to
			go back to the PC.</p>
			<h3>Serial WAN links (DCE / DTE)</h3>
			<p>Each router has two T1 serial ports, Se0/0/0 and Se0/0/1. A serial cable has two different ends: the
			<b>DCE</b> end supplies the clock and the <b>DTE</b> end follows it. The router you click <i>first</i> gets the
			end named on the cable (with a Serial DCE cable, the first router is the DCE). The line stays
			<b>up / protocol down</b> until the DCE end has a clock rate:</p>
			<pre>R1(config)# interface s0/0/0
			R1(config-if)# ip address 10.0.0.1 255.255.255.252
			R1(config-if)# clock rate 64000
			R1(config-if)# no shutdown</pre>
			<p>Both ends must also use the same encapsulation: <code>hdlc</code> (the default) or <code>encapsulation ppp</code>
			on both. <code>show controllers serial 0/0/0</code> tells you which end you're on.</p>"""),

		guide("ethernet", "Fast & Gigabit Ethernet", """
			<h2>Fast and Gigabit Ethernet</h2>
			<p>Ports have a speed, and a link runs at the speed of its <b>slower</b> end:</p>
			<table border="1">
			<tr><td><b>Switch</b></td><td>Fa0/1 - Fa0/24 at 100 Mb/s, Gi0/1 - Gi0/2 at 1 Gb/s</td></tr>
			<tr><td><b>Router, Server, Internet</b></td><td>GigabitEthernet</td></tr>
			<tr><td><b>PC, Printer, IP Phone</b></td><td>FastEthernet</td></tr>
			<tr><td><b>Access Point</b></td><td>Gigabit Ethernet port, 802.11n radio</td></tr>
			</table>
			<p>When you cable a switch to a router, another switch, a server, an access point or the Internet, the cable goes
			into a free <b>Gigabit uplink</b> first. PCs, printers and phones take the FastEthernet ports.</p>
			<h3>See the speeds</h3>
			<pre>show interfaces status       (switch: a-100 / a-1000)
			interface gi0/1              (configure an uplink)
			interface range gi0/1 - 2
			ethtool eth0                 (PC: Speed: 100Mb/s)</pre>
			<p><code>show interfaces g0/1</code> (or <code>fa0/1</code>) shows one port in detail: its speed, duplex, MAC
			address and, if it's down, why.</p>"""),

		guide("print", "Network printers", """
			<h2>Network printers</h2>
			<p>A printer is an IP host like a PC. Give it an address in its <b>Config</b> tab (static, or DHCP), and cable it to
			your switch.</p>
			<h3>Print</h3>
			<p>On a PC, open Desktop -&gt; <b>Text Editor</b>, write something, type the printer's address (or a DNS name)
			next to <b>Printer</b> and press <b>Print</b>. Or in the terminal:</p>
			<pre>lp -h 192.168.1.50 notes.txt
			lp -h printer.office.mc -t "Meeting notes" notes.txt</pre>
			<p>The job travels to TCP port 9100 (grey packets), shows up in the printer's <b>Print Queue</b> tab, and a sheet of
			a signed book pops out of the printer with the document in it, signed by the sending device and its IP. For a page with the printer's own network settings, press <b>Test Page</b> or run <code>testpage</code> in its terminal. Turn <b>Paper</b> off if you only want the queue.</p>
			<p>It works across routers too, as long as the PC can reach the printer (try <code>ping</code> first).</p>"""),

		guide("phone", "IP phones (VoIP)", """
			<h2>IP phones</h2>
			<p>Phones get an address by DHCP on their own, then register with a <b>call manager</b>: a router running
			<code>telephony-service</code> (a small call manager). By default a phone registers with its default gateway.</p>
			<h3>1. The network</h3>
			<p>Server (DHCP) and phones on a switch, the switch's <b>Gi0/1</b> to the router's Gi0/0. Give the router
			<code>ip address 192.168.1.1 255.255.255.0</code> on Gi0/0 and a DHCP pool with gateway 192.168.1.1.</p>
			<h3>2. The call manager (router CLI)</h3>
			<pre>enable
			configure terminal
			telephony-service
			 max-ephones 10
			 max-dn 10
			 ip source-address 192.168.1.1 port 2000
			 auto assign 1 to 10
			 exit
			ephone-dn 1
			 number 1001
			ephone-dn 2
			 number 1002
			end
			show ephone</pre>
			<h3>3. Call</h3>
			<p>Within a few seconds each phone shows <b>Line 1001</b>, <b>Line 1002</b>... Open a phone, dial the other
			number and press <b>Call</b>. The other phone rings: open it and press <b>Answer</b>, then type in the
			Conversation box to talk. Pink packets are VoIP.</p>
			<h3>Voice VLAN</h3>
			<p>Real offices keep phones in their own VLAN. On the switch port a phone is plugged into:</p>
			<pre>interface fa0/5
			 switchport access vlan 10
			 switchport voice vlan 20</pre>
			<p>The phone then tags its traffic with VLAN 20, so it needs a DHCP server (or a router sub-interface with
			<code>ip helper-address</code>) and the call manager address in VLAN 20.</p>"""),

		guide("lab", "Lab Board (for teachers)", """
			<h2>Lab Board</h2>
			<p>A Lab Board checks students' networks for them. Build the lab, write down what should work, and the board
			ticks each goal off as students get it working.</p>
			<h3>Setting up a lab</h3>
			<ol>
			<li>Place a Lab Board near the lab (it finds devices up to 64 blocks away).</li>
			<li>Right-click it in creative mode (or as an operator) to edit. Give the lab a title and instructions.</li>
			<li>Add goals. Devices are found by their <b>hostname</b>, so tell students what to name things.</li>
			</ol>
			<table border="1">
			<tr><td><b>can ping</b></td><td>PC1 can ping 192.168.2.10 (or a hostname like Server1)</td></tr>
			<tr><td><b>can't ping</b></td><td>for ACL and VLAN labs: Guest1 must not reach Server1</td></tr>
			<tr><td><b>opens web page</b></td><td>PC1 can open http://www.office.mc</td></tr>
			<tr><td><b>looks up name</b></td><td>PC1's DNS can resolve www.office.mc</td></tr>
			<tr><td><b>gets DHCP address</b></td><td>Laptop1 got its address from DHCP</td></tr>
			<tr><td><b>command shows</b></td><td>on R1, <code>show ip ospf neighbor</code> contains <code>FULL</code></td></tr>
			<tr><td><b>has route to</b></td><td>R1 has a route to 10.0.2.1 (from any source: connected, static, RIP or OSPF)</td></tr>
			<tr><td><b>interface is up</b></td><td>S1 gi0/1 is up (cabled, right cable, not shut down)</td></tr>
			<tr><td><b>has VLAN</b></td><td>S1 has VLAN 10, optionally named Sales</td></tr>
			<tr><td><b>config has line</b></td><td>R1's running config has <code>service password-encryption</code></td></tr>
			<tr><td><b>is root bridge</b></td><td>S1 is the spanning tree root for VLAN 1 (or another VLAN)</td></tr>
			</table>
			<p>Give a goal more than one point by typing a number in the <b>pts</b> box. The board then shows a score.</p>
			<h3>For students</h3>
			<p>Right-click the board to see the checklist. Each goal shows why it fails, e.g. "Request timed out" or
			"No device named PC1". Goals are checked every 5 seconds; <b>Check now</b> also shows the packets.</p>
			<h3>Settings</h3>
			<ul>
			<li><b>Auto: Off</b> stops the 5-second checks. Students press <b>Submit</b> when they think they're done.</li>
			<li><b>Hints: Off</b> hides why a goal fails: students only see done or not done.</li>
			</ul>
			<h3>Extras</h3>
			<ul>
			<li>When every goal passes, the board turns green and gives off a <b>redstone signal</b>: open a door to the next room.</li>
			<li>A comparator reads how far along the lab is (0-15), by points.</li>
			<li><b>Copy lab</b> puts the lab on the clipboard; <b>Paste lab</b> loads it onto another board, even in another world.</li>
			<li>Checks don't add to ACL counters or trip port security.</li>
			</ul>"""),

		guide("anim", "Packets & simulation", """
			<h2>Packet animations</h2>
			<p>Every packet a command sends runs along the cables as a glowing dot, one after another. A packet that gets
			dropped (no route, no reply, private address on the Internet...) ends in a <b>red</b> puff where it died.</p>
			<table border="1">
			<tr><td><b>yellow</b></td><td>ping and traceroute (ICMP)</td></tr>
			<tr><td><b>green</b></td><td>DHCP</td></tr>
			<tr><td><b>purple</b></td><td>DNS lookups</td></tr>
			<tr><td><b>blue</b></td><td>web pages (HTTP)</td></tr>
			<tr><td><b>orange</b></td><td>email</td></tr>
			<tr><td><b>cyan</b></td><td>FTP</td></tr>
			<tr><td><b>grey</b></td><td>printing</td></tr>
			<tr><td><b>pink</b></td><td>IP phones (VoIP)</td></tr>
			<tr><td><b>lime</b></td><td>Telnet</td></tr>
			<tr><td><b>dark green</b></td><td>SSH</td></tr>
			<tr><td><b>white</b></td><td>other connections</td></tr>
			</table>
			<p>Turn them off in Mod Menu -&gt; Redstone Tracer -&gt; Configure.</p>
			<h3>Simulation mode</h3>
			<p>Press <b>K</b> to switch between realtime and simulation mode. In simulation mode packets don't fly straight away:
			each one waits at a device, and a panel in the top-left corner says what that device does with it (which port a
			switch sends it out of, which route a router picks, NAT, ARP) and, if it's dropped, <b>why</b>.</p>
			<table border="1">
			<tr><td><b>.</b></td><td>next event: the packet moves to the next device</td></tr>
			<tr><td><b>,</b></td><td>previous event</td></tr>
			<tr><td><b>J</b></td><td>Event List: every event, with Play, Back, Forward and Clear</td></tr>
			<tr><td><b>K</b></td><td>back to realtime</td></tr>
			</table>
			<p class="note">Change the keys in Options -&gt; Controls -&gt; Redstone Tracer. Commands still finish at once, so
			ping's output shows up before you've stepped through its packets.</p>
			<h3>Why did it fail?</h3>
			<p>When a ping or traceroute fails, the terminal ends with a <code>Why:</code> line, for example
			<code>Why: PC1 has no route to 10.0.0.5: it has no default gateway</code> or
			<code>Why: SW1 Fa0/3 is err-disabled by port security</code>. <code>tracert</code> works as well as <code>traceroute</code>.</p>"""),

		guide("cheat", "Command cheat sheet", """
			<h2>Command cheat sheet</h2>
			<h3>PC / laptop / server (Linux)</h3>
			<pre>ip a                     addresses
			ip addr add IP/24 dev eth0
			ip route add default via GATEWAY
			dhclient eth0            get an address by DHCP
			ping HOST   traceroute HOST
			nslookup NAME   curl URL
			ip neigh   arp -a        the ARP cache
			nmcli dev wifi list      (laptops)
			lp -h PRINTER FILE       print
			telnet IP   ssh USER@IP  manage a router</pre>
			<h3>Switch (IOS)</h3>
			<pre>show vlan brief   show interfaces status
			show interfaces trunk   show mac address-table
			vlan 10 / name Sales
			interface fa0/1 / switchport access vlan 10
			interface gi0/1 / switchport mode trunk
			interface fa0/5 / switchport voice vlan 20
			switchport port-security   show port-security
			switchport trunk allowed vlan add 30   switchport trunk native vlan 99
			show logging   show interfaces fa0/1   show interfaces fa0/1 switchport
			channel-group 1 mode active   show etherchannel summary
			show spanning-tree   spanning-tree vlan 1 root primary
			spanning-tree portfast   spanning-tree bpduguard enable</pre>
			<h3>Router (IOS)</h3>
			<pre>show ip interface brief   show ip route
			show ip nat translations   show running-config
			copy running-config startup-config   reload
			show cdp neighbors   show cdp neighbors detail
			show interfaces g0/0   show ip interface g0/0
			show ip ospf interface brief
			show ip arp   clear arp-cache
			interface g0/0 / ip address IP MASK / no shutdown
			interface g0/0.10 / encapsulation dot1Q 10
			ip route NETWORK MASK NEXT-HOP
			ip helper-address SERVER
			ip nat inside | ip nat outside
			access-list 1 permit NETWORK WILDCARD
			ip nat inside source list 1 interface g0/1 overload
			interface s0/0/0 / clock rate 64000   (DCE end)
			encapsulation ppp   show controllers serial 0/0/0
			ip dhcp pool LAN / network NET MASK / default-router IP
			router rip / version 2 / network NET
			router ospf 1 / network NET WILDCARD area 0
			show ip protocols   show ip ospf neighbor
			access-list 101 permit tcp any host IP eq www
			ip access-group 101 in
			enable secret PASS   username U secret PASS
			line vty 0 4 / login local / transport input ssh
			telephony-service / ephone-dn 1 / number 1001
			show ephone   show ephone-dn summary</pre>
			<p>On IOS you can shorten words (<code>sh ip int br</code>, <code>conf t</code>), press <code>?</code> for help,
			and run exec commands from config mode with <code>do</code>.</p>"""));

	public static Guide byId(String id) {
		for (Guide g : ALL) if (g.id().equals(id)) return g;
		return ALL.getFirst();
	}
}
