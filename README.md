<div align="center">

<img width="256" height="256" alt="rticon" src="https://github.com/user-attachments/assets/86d11c85-452f-4409-a6b5-b583dfb4bac0" />

# Redstone Tracer
[Homepage](https://rt.swagrelated.com/) / [Modrinth](https://modrinth.com/mod/redstone-tracer)

</div>

A Fabric mod for Minecraft that brings physical network simulation, like Packet Tracer, into 3D. Place PCs, routers,
switches and servers, connect them with cables, and configure or test them through in-game CLIs and apps.

Routers and switches have a Cisco IOS-style CLI. PCs and servers have a Linux-style shell (`ip a`, `dhclient`,
`nslookup`, `curl`, `ssh`...).<br>
Each device has a window with Packet Tracer-style tabs: Config, Desktop apps, Services, and a Terminal.<br>
Packets travel along the cables as coloured dots. Simulation mode lets you step through them one device at a time.<br>
Teachers can set goals on a Lab Board, which checks students' networks as they build them.

## Features

### Devices

Right-click a device to open its window. The tabs depend on the device:

- **PC / Laptop**: Config, Desktop (IP Configuration, Web Browser, Email, Text Editor with Print, FTP Client, Wireless on laptops) and Terminal
- **Server**: the PC tabs plus Services (DHCP, DNS, HTTP, EMAIL, FTP)
- **Printer**: Config and Print Queue (jobs arrive on TCP 9100 from `lp -h <printer> <file>` or the Text Editor)
- **IP Phone**: Config and Phone (registers with a router running `telephony-service`, dial, answer, talk)
- **Router**: Gi0/0-0/3 plus Serial0/0/0-0/0/1 (T1 WAN). Config (interfaces, sub-interfaces, static routes, NAT) and CLI (IOS, including CME telephony-service)
- **Switch**: Config (ports, VLANs, voice VLANs) and CLI; Fa0/1-24 at 100 Mb/s plus Gi0/1-2 Gigabit uplinks
- **Access Point**: Config (SSID, WPA2, clients). Its Wi-Fi range is drawn in the world (can be turned off).
- **Internet**: Config (ISP links, public DNS, websites)
- **Lab Board**: a checklist of goals for a lab (see [Lab Board](#lab-board))

Each device has a status light that shows whether it is booting, online or offline.

**Undo** and **Redo** in a device window's title bar (or Ctrl+Z / Ctrl+Y) take back changes made in the window or its
CLI. They never unplug cables. The Lab Board has its own Undo and Redo for goal edits.

### Cables

Cables have their own creative tab: copper straight-through, copper cross-over, fiber, console, serial DCE/DTE, and
"Automatically Choose Connection Type". Right-clicking a device with a cable opens a port picker; the wrong copper type
plugs in but the link stays down, as in Packet Tracer.

- A console cable from a PC's RS232 port lets you run `screen /dev/ttyS0` to reach a router's or switch's CLI.
- Routers have two serial WAN ports (Se0/0/0-0/0/1). The DCE end needs `clock rate 64000` before the line protocol
  comes up, and both ends must agree on `encapsulation hdlc|ppp`.

### Networking

- Static routing, plus dynamic routing with **RIP** (v2) and **OSPF**, including `passive-interface` and
  `default-information originate`
- DHCP from servers or from routers (`ip dhcp pool`, `ip dhcp excluded-address`)
- DNS, HTTP, email and FTP services on servers
- VLANs, trunks (allowed VLAN lists, native VLAN mismatch warnings) and router-on-a-stick
- Running and startup config: `copy running-config startup-config` / `write memory`, `show startup-config`,
  `erase startup-config`, and `reload`, which loses unsaved changes (it asks first)
- `show interfaces [if]` explains why a link is down; `show ip interface [if]` shows ACLs, helper and NAT;
  `show interfaces [if] switchport`; `show ip ospf`, `show ip ospf interface [brief]`
- CDP: `show cdp neighbors [detail]` lists the routers, switches, IP phones and access points cabled to a device
- EtherChannel: `channel-group N mode active|passive|desirable|auto|on`, `interface port-channel N`,
  `show etherchannel summary`; bundled links count as one link for STP
- Spanning tree (PVST+): root bridge election, blocked ports shown in amber, `root primary`, priorities, port cost,
  PortFast and BPDU guard. Turning it off with a loop in place causes a broadcast storm
- NAT and a simulated Internet
- Device security: enable/console passwords, `service password-encryption`, banners, Telnet and SSH, standard and
  extended ACLs, and switch port security (sticky MACs, err-disabled ports)
- VoIP with IP phones and CME `telephony-service`

When a ping or traceroute fails, the terminal ends with a `Why:` line, e.g.
`Why: PC1 has no route to 10.0.0.5: it has no default gateway`.

### Packet animations and simulation mode

Every packet a command sends runs along the cables as a glowing dot, coloured by protocol (yellow ICMP, green DHCP,
purple DNS, blue HTTP...). A dropped packet ends in a red puff where it died.

Press **K** to switch to simulation mode. Packets then wait at each device, and a panel explains what the device does
with them (which port a switch uses, which route a router picks, NAT, ARP) and, if a packet is dropped, why.

| Key | Action |
|-----|--------|
| `K` | Toggle realtime / simulation mode |
| `.` | Next event |
| `,` | Previous event |
| `J` | Event List (Play, Back, Forward, Clear) |

Keys can be changed in Options -> Controls -> Redstone Tracer.

### Lab Board

A Lab Board checks a lab for students. In creative mode (or as an operator), right-click it to set a title,
instructions and goals: *can ping*, *can't ping*, *opens web page*, *looks up name*, *gets DHCP address*,
*command shows*, *has route to*, *interface is up*, *has VLAN*, *config has line* and *is root bridge*. Devices are found
by hostname, up to 64 blocks away. Goals are rechecked every 5 seconds.

Goals can be worth more than one point. Teachers can turn off auto-checking, so students press **Submit** instead,
and can hide hints, so students see only whether each goal is done and not why it fails.

When every goal passes, the board turns green and gives off a redstone signal. A comparator reads the score (0-15).
Labs can be copied to the clipboard and pasted onto another board, even in another world.

### Ownership and locks

The player who places a device owns it. The owner can **Lock** it from its window, so other players can't open it,
cable it or break it. Operators can always manage locked devices.

### Crafting

Every device and cable has a crafting recipe (under Redstone in the recipe book), so the mod works in survival too.

## Guides and settings

In-game tutorials live in Mod Menu -> Redstone Tracer -> Guides. They cover everything from your first LAN to OSPF,
VLANs, NAT, IP phones, the Lab Board, and a command cheat sheet.

Client settings (packet animations, animation speed, terminal theme, Wi-Fi range, cable port picker...) are in
Mod Menu -> Redstone Tracer -> Configure, and are saved to `config/redstonetracer.json`.

## Quick test

1. Give a server a static IP, add a DNS record `www.office.mc` -> its IP, and turn DNS and HTTP on.
2. Cable a PC to the server through a switch, and set the server's IP as the PC's DNS server.
3. Browse to `http://www.office.mc`, or run `nslookup www.office.mc` / `curl www.office.mc` in the PC's terminal.

## Installing

1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft 26.3.
2. Put [Fabric API](https://modrinth.com/mod/fabric-api) and the Redstone Tracer `.jar` in your `mods` folder.
3. Optional: [Mod Menu](https://modrinth.com/mod/modmenu), for the Guides and settings screens.

Builds of every push are attached to the [GitHub Actions](https://github.com/swagdotsh/redstonetracer/actions) runs.

## Building from source

### Toolchain

| Thing          | Version        |
|----------------|----------------|
| Minecraft      | 26.3           |
| Fabric Loader  | 0.20.1         |
| Fabric API     | 0.169.0+26.3   |
| Fabric Loom    | 1.19 (Gradle)  |
| Mod Menu       | 21.0.2         |
| Java           | 25             |

`runClient` starts a development copy of Minecraft with the mod loaded. `build` puts the `.jar` in `build/libs/`.

### Windows

Install a JDK 25 (for example [Microsoft Build of OpenJDK](https://learn.microsoft.com/java/openjdk/download)), then
in PowerShell:

```powershell
$env:JAVA_HOME = "C:\Program Files\Microsoft\jdk-25"   # adjust to where your JDK is installed
.\gradlew.bat runClient
.\gradlew.bat build
```

### macOS

```bash
brew install openjdk@25
export JAVA_HOME=/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home
./gradlew runClient
./gradlew build
```

### Linux

Install JDK 25 from your package manager (e.g. `sudo apt install openjdk-25-jdk`), then:

```bash
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64   # adjust to your distro's path
./gradlew runClient
./gradlew build
```

## Project layout

```
src/main/java/com/redstonetracer/     common (server) code
  block/, block/entity/                device blocks and their state
  net/                                 the network simulator: cables, bridging, IPv4, DHCP, routing, packet traces
  service/                             server services, NAT/Internet, mail, printing, telephony, security, ownership
  shell/                               Linux shell and IOS CLIs for switches and routers
  lab/                                 Lab Board goals and checks
  network/                             client <-> server payloads
  network/app/                         device window actions and state, one file per device type
src/client/java/com/redstonetracer/client/
  screen/, screen/panel/               device windows, tabs and desktop apps
  render/                              cable rendering and packet animations
  sim/                                 simulation mode
  guide/, config/                      in-game guides and Mod Menu settings
```

## License

[MIT](LICENSE)
