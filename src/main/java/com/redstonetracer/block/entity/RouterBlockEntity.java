package com.redstonetracer.block.entity;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.redstonetracer.net.IpDevice;
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.registry.ModBlockEntities;
import com.redstonetracer.service.Telephony;
import com.redstonetracer.shell.IosCli;
import com.redstonetracer.shell.RouterCli;
import com.redstonetracer.shell.ShellResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

public class RouterBlockEntity extends NetworkDeviceBlockEntity implements IpDevice, IosCli.Device, com.redstonetracer.net.DhcpServer {
	public static final int GIG_PORTS = 4;
	public static final int SERIAL_PORTS = 2;
	public static final int PORTS = GIG_PORTS + SERIAL_PORTS;
	public static final int CONSOLE = PORTS;
	private static final int OLD_CONSOLE = 4;
	public static final String SERIAL_SPEED = "1.544 Mb/s";
	private static final Pattern INTERFACE_NAME = Pattern.compile("([a-z]+)\\s*(\\d+)/(\\d+)(?:\\.(\\d+))?");
	private static final Pattern SERIAL_NAME = Pattern.compile("([a-z]+)\\s*(\\d+)/(\\d+)/(\\d+)");

	public enum NatSide { NONE, INSIDE, OUTSIDE }

	public static final class Interface {
		public final int port;
		public final int sub;
		public int vlan = 0;
		public String ip = "";
		public int prefix = -1;
		public boolean shutdown;
		public String helper = "";
		public NatSide nat = NatSide.NONE;
		public int clockRate = 0;
		public String encapsulation = "hdlc";
		public int aclIn = 0;
		public int aclOut = 0;

		Interface(int port, int sub) {
			this.port = port;
			this.sub = sub;
			this.shutdown = sub == 0;
		}

		public boolean hasAddress() { return !ip.isEmpty() && prefix >= 0; }

		public boolean isSub() { return sub != 0; }
	}

	public record StaticRoute(String network, int prefix, String nextHop) {
		static final Codec<StaticRoute> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("Network").forGetter(StaticRoute::network),
			Codec.INT.fieldOf("Prefix").forGetter(StaticRoute::prefix),
			Codec.STRING.fieldOf("NextHop").forGetter(StaticRoute::nextHop)
		).apply(i, StaticRoute::new));
	}

	public record AclEntry(boolean permit, String address, String wildcard, String proto, int srcPort, String dst, String dstWildcard,
						   int dstPort, boolean established) {
		static final Codec<AclEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.fieldOf("Permit").forGetter(AclEntry::permit),
			Codec.STRING.fieldOf("Address").forGetter(AclEntry::address),
			Codec.STRING.fieldOf("Wildcard").forGetter(AclEntry::wildcard),
			Codec.STRING.optionalFieldOf("Proto", "").forGetter(AclEntry::proto),
			Codec.INT.optionalFieldOf("SrcPort", -1).forGetter(AclEntry::srcPort),
			Codec.STRING.optionalFieldOf("Dst", "0.0.0.0").forGetter(AclEntry::dst),
			Codec.STRING.optionalFieldOf("DstWildcard", "255.255.255.255").forGetter(AclEntry::dstWildcard),
			Codec.INT.optionalFieldOf("DstPort", -1).forGetter(AclEntry::dstPort),
			Codec.BOOL.optionalFieldOf("Established", false).forGetter(AclEntry::established)
		).apply(i, AclEntry::new));

		public AclEntry(boolean permit, String address, String wildcard) {
			this(permit, address, wildcard, "", -1, "0.0.0.0", "255.255.255.255", -1, false);
		}

		public boolean extended() { return !proto.isEmpty(); }

		private static boolean match(String ip, String address, String wildcard) {
			Integer a = Ipv4.parse(ip), net = Ipv4.parse(address), wc = Ipv4.parse(wildcard);
			if (a == null || net == null || wc == null) return false;
			return (a & ~wc) == (net & ~wc);
		}

		public boolean matches(String ip) {
			return match(ip, address, wildcard);
		}

		public boolean matches(com.redstonetracer.net.Flow f) {
			if (!extended()) return matches(f.src());
			if (!proto.equals("ip") && !proto.equals(f.proto())) return false;
			if (!match(f.src(), address, wildcard) || !match(f.dst(), dst, dstWildcard)) return false;
			if (srcPort >= 0 && !(f.reply() && f.port() == srcPort)) return false;
			if (dstPort >= 0 && !(!f.reply() && f.port() == dstPort)) return false;
			return !established || (f.reply() && f.proto().equals("tcp"));
		}

		private static String spec(String address, String wildcard) {
			if (wildcard.equals("255.255.255.255")) return "any";
			if (wildcard.equals("0.0.0.0")) return "host " + address;
			return address + " " + wildcard;
		}

		public String describe() {
			if (!extended()) return spec(address, wildcard);
			StringBuilder b = new StringBuilder(proto).append(' ').append(spec(address, wildcard));
			if (srcPort >= 0) b.append(" eq ").append(portName(srcPort));
			b.append(' ').append(spec(dst, dstWildcard));
			if (dstPort >= 0) b.append(" eq ").append(portName(dstPort));
			if (established) b.append(" established");
			return b.toString();
		}

		public static String portName(int port) {
			return switch (port) {
				case 20 -> "ftp-data";
				case 21 -> "ftp";
				case 22 -> "22";
				case 23 -> "telnet";
				case 25 -> "smtp";
				case 53 -> "domain";
				case 67 -> "bootps";
				case 68 -> "bootpc";
				case 80 -> "www";
				case 110 -> "pop3";
				default -> Integer.toString(port);
			};
		}

		public static int portNumber(String name) {
			return switch (name.toLowerCase(java.util.Locale.ROOT)) {
				case "ftp-data" -> 20;
				case "ftp" -> 21;
				case "ssh" -> 22;
				case "telnet" -> 23;
				case "smtp" -> 25;
				case "domain", "dns" -> 53;
				case "bootps" -> 67;
				case "bootpc" -> 68;
				case "www", "http" -> 80;
				case "pop3" -> 110;
				default -> {
					try {
						int n = Integer.parseInt(name);
						yield n >= 0 && n <= 65535 ? n : -1;
					} catch (NumberFormatException e) {
						yield -1;
					}
				}
			};
		}
	}

	public record NatOverload(int acl, String iface) {
		static final Codec<NatOverload> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("Acl").forGetter(NatOverload::acl),
			Codec.STRING.fieldOf("Interface").forGetter(NatOverload::iface)
		).apply(i, NatOverload::new));
	}

	public record StaticNat(String local, String global) {
		static final Codec<StaticNat> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("Local").forGetter(StaticNat::local),
			Codec.STRING.fieldOf("Global").forGetter(StaticNat::global)
		).apply(i, StaticNat::new));
	}

	public record NatEntry(String local, String global, String outside, boolean isStatic) {}

	private record SavedInterface(int port, int sub, int vlan, String ip, int prefix, boolean shutdown, String helper, String nat,
								  int clock, String encap, int aclIn, int aclOut) {
		static final Codec<SavedInterface> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("Port").forGetter(SavedInterface::port),
			Codec.INT.optionalFieldOf("Sub", 0).forGetter(SavedInterface::sub),
			Codec.INT.optionalFieldOf("Vlan", 0).forGetter(SavedInterface::vlan),
			Codec.STRING.fieldOf("Ip").forGetter(SavedInterface::ip),
			Codec.INT.fieldOf("Prefix").forGetter(SavedInterface::prefix),
			Codec.BOOL.fieldOf("Shutdown").forGetter(SavedInterface::shutdown),
			Codec.STRING.optionalFieldOf("Helper", "").forGetter(SavedInterface::helper),
			Codec.STRING.optionalFieldOf("Nat", "NONE").forGetter(SavedInterface::nat),
			Codec.INT.optionalFieldOf("ClockRate", 0).forGetter(SavedInterface::clock),
			Codec.STRING.optionalFieldOf("Encapsulation", "hdlc").forGetter(SavedInterface::encap),
			Codec.INT.optionalFieldOf("AclIn", 0).forGetter(SavedInterface::aclIn),
			Codec.INT.optionalFieldOf("AclOut", 0).forGetter(SavedInterface::aclOut)
		).apply(i, SavedInterface::new));
	}

	private record SavedAcl(int number, List<AclEntry> entries) {
		static final Codec<SavedAcl> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("Number").forGetter(SavedAcl::number),
			AclEntry.CODEC.listOf().fieldOf("Entries").forGetter(SavedAcl::entries)
		).apply(i, SavedAcl::new));
	}

	public record ArpEntry(String mac, int port) {}

	public static final class DhcpPool {
		public final String name;
		public String network = "";
		public int prefix = -1;
		public String defaultRouter = "";
		public String dns = "";
		public String domain = "";

		public DhcpPool(String name) { this.name = name; }

		public boolean covers(String ip) {
			return prefix >= 0 && Ipv4.inSubnet(ip, network, prefix);
		}
	}

	private record SavedPool(String name, String network, int prefix, String router, String dns, String domain) {
		static final Codec<SavedPool> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("Name").forGetter(SavedPool::name),
			Codec.STRING.optionalFieldOf("Network", "").forGetter(SavedPool::network),
			Codec.INT.optionalFieldOf("Prefix", -1).forGetter(SavedPool::prefix),
			Codec.STRING.optionalFieldOf("Router", "").forGetter(SavedPool::router),
			Codec.STRING.optionalFieldOf("Dns", "").forGetter(SavedPool::dns),
			Codec.STRING.optionalFieldOf("Domain", "").forGetter(SavedPool::domain)
		).apply(i, SavedPool::new));
	}

	public record Excluded(String start, String end) {
		static final Codec<Excluded> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("Start").forGetter(Excluded::start),
			Codec.STRING.fieldOf("End").forGetter(Excluded::end)
		).apply(i, Excluded::new));

		public boolean contains(String ip) {
			long a = Integer.toUnsignedLong(Ipv4.parse(ip)), s = Integer.toUnsignedLong(Ipv4.parse(start)), e = Integer.toUnsignedLong(Ipv4.parse(end));
			return a >= s && a <= e;
		}
	}

	public record Binding(String mac, String ip, String hostname) {
		static final Codec<Binding> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("Mac").forGetter(Binding::mac),
			Codec.STRING.fieldOf("Ip").forGetter(Binding::ip),
			Codec.STRING.optionalFieldOf("Hostname", "").forGetter(Binding::hostname)
		).apply(i, Binding::new));
	}

	private final LinkedHashMap<String, DhcpPool> dhcpPools = new LinkedHashMap<>();
	private final List<Excluded> excludedAddresses = new ArrayList<>();
	private final LinkedHashMap<String, Binding> dhcpBindings = new LinkedHashMap<>();
	private boolean dhcpService = true;
	private String editingPool = "";

	public Map<String, DhcpPool> getDhcpPools() { return dhcpPools; }

	public List<Excluded> getExcludedAddresses() { return excludedAddresses; }

	public Map<String, Binding> getDhcpBindings() { return dhcpBindings; }

	public boolean isDhcpService() { return dhcpService; }

	public void setDhcpService(boolean on) {
		dhcpService = on;
		setChanged();
	}

	public DhcpPool editPool(String name) {
		editingPool = name;
		DhcpPool pool = dhcpPools.computeIfAbsent(name, DhcpPool::new);
		setChanged();
		return pool;
	}

	public @Nullable DhcpPool editingPool() { return dhcpPools.get(editingPool); }

	public boolean removePool(String name) {
		DhcpPool pool = dhcpPools.remove(name);
		if (pool == null) return false;
		dhcpBindings.values().removeIf(b -> pool.covers(b.ip()));
		setChanged();
		return true;
	}

	public void addExcluded(Excluded range) {
		if (!excludedAddresses.contains(range)) excludedAddresses.add(range);
		setChanged();
	}

	public boolean removeExcluded(Excluded range) {
		boolean removed = excludedAddresses.remove(range);
		if (removed) setChanged();
		return removed;
	}

	public void clearBindings() {
		dhcpBindings.clear();
		setChanged();
	}

	private @Nullable DhcpPool poolFor(String subnetKey) {
		for (DhcpPool p : dhcpPools.values()) if (p.covers(subnetKey)) return p;
		return null;
	}

	public boolean servesDhcp(String subnetKey) {
		return dhcpService && poolFor(subnetKey) != null;
	}

	public boolean excluded(String ip) {
		for (Excluded e : excludedAddresses) if (e.contains(ip)) return true;
		return false;
	}

	public int poolSize(DhcpPool pool) {
		return pool.prefix < 0 || pool.prefix > 30 ? 0 : (1 << (32 - pool.prefix)) - 2;
	}

	@Override
	public @Nullable Offer offer(String mac, String hostname, String subnetKey) {
		if (!dhcpService) return null;
		DhcpPool pool = poolFor(subnetKey);
		if (pool == null) return null;
		Binding existing = dhcpBindings.get(mac);
		if (existing != null && pool.covers(existing.ip())) {
			dhcpBindings.put(mac, new Binding(mac, existing.ip(), hostname));
			setChanged();
			return new Offer(existing.ip(), pool.prefix, pool.defaultRouter, pool.dns);
		}
		int net = Ipv4.network(Ipv4.parse(pool.network), pool.prefix);
		long first = Integer.toUnsignedLong(net) + 1, last = Integer.toUnsignedLong(Ipv4.broadcast(net, pool.prefix)) - 1;
		for (long a = first; a <= last; a++) {
			String candidate = Ipv4.format((int) a);
			if (excluded(candidate) || ownsIp(candidate) || candidate.equals(pool.defaultRouter)) continue;
			if (dhcpBindings.values().stream().anyMatch(b -> b.ip().equals(candidate))) continue;
			dhcpBindings.put(mac, new Binding(mac, candidate, hostname));
			setChanged();
			return new Offer(candidate, pool.prefix, pool.defaultRouter, pool.dns);
		}
		return null;
	}

	@Override
	public boolean hasLease(String mac) {
		return dhcpBindings.containsKey(mac);
	}

	@Override
	public void releaseLease(String mac) {
		if (dhcpBindings.remove(mac) != null) setChanged();
	}

	private static final int MAX_TRANSLATIONS = 64;

	private final List<Interface> interfaces = new ArrayList<>();
	private final List<StaticRoute> staticRoutes = new ArrayList<>();
	private final TreeMap<Integer, List<AclEntry>> accessLists = new TreeMap<>();
	private final List<NatOverload> natOverloads = new ArrayList<>();
	private final List<StaticNat> staticNats = new ArrayList<>();
	private final List<NatEntry> translations = new ArrayList<>();
	private final Map<String, ArpEntry> arp = new LinkedHashMap<>();

	private IosCli.Mode mode = IosCli.Mode.USER;
	private final Telephony telephony = new Telephony();
	private int editingIface = 0;

	public RouterBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.ROUTER, pos, state, PORTS + 1, "Router");
		resetInterfaces();
	}

	private void resetInterfaces() {
		interfaces.clear();
		for (int i = 0; i < PORTS; i++) interfaces.add(new Interface(i, 0));
	}

	@Override
	public int portSpeed(int port) {
		return isSerial(port) ? 1 : 1000;
	}

	@Override
	public com.redstonetracer.net.Cables.PortKind portKind(int port) {
		if (port == CONSOLE) return com.redstonetracer.net.Cables.PortKind.CONSOLE;
		return isSerial(port) ? com.redstonetracer.net.Cables.PortKind.SERIAL : com.redstonetracer.net.Cables.PortKind.ETHERNET;
	}

	public static boolean isSerial(int port) {
		return port >= GIG_PORTS && port < PORTS;
	}

	@Override
	public boolean fiberCapable(int port) {
		return port < GIG_PORTS;
	}

	@Override
	public String portName(int port) {
		if (port == CONSOLE) return "Console";
		if (isSerial(port)) return "Se0/0/" + (port - GIG_PORTS);
		return "Gi0/" + port;
	}

	public String fullPortName(int port) {
		if (port == CONSOLE) return "Console";
		if (isSerial(port)) return "Serial0/0/" + (port - GIG_PORTS);
		return "GigabitEthernet0/" + port;
	}

	@Override
	public String portDescription(int port) {
		return isSerial(port) ? "Serial (T1), " + SERIAL_SPEED : super.portDescription(port);
	}

	@Override
	public int clockRate(int port) {
		return isSerial(port) ? interfaces.get(port).clockRate : 0;
	}

	@Override
	public String serialEncapsulation(int port) {
		return isSerial(port) ? interfaces.get(port).encapsulation : "hdlc";
	}

	public void setClockRate(int port, int rate) {
		interfaces.get(port).clockRate = rate;
		sync();
	}

	public void setEncapsulation(int port, String encap) {
		interfaces.get(port).encapsulation = encap;
		arp.clear();
		sync();
	}

	public String serialRole(int port) {
		Link link = link(port);
		if (!isSerial(port) || link == null || link.cable() == null) return "";
		return link.cable() == com.redstonetracer.net.Cables.CableType.SERIAL_DCE ? "DCE" : "DTE";
	}

	public String ifaceName(int index) {
		Interface i = interfaces.get(index);
		return portName(i.port) + (i.isSub() ? "." + i.sub : "");
	}

	public String fullIfaceName(int index) {
		Interface i = interfaces.get(index);
		return fullPortName(i.port) + (i.isSub() ? "." + i.sub : "");
	}

	public int parseInterface(String name, boolean create) {
		String n = name.toLowerCase(Locale.ROOT).replace(" ", "");
		Matcher s = SERIAL_NAME.matcher(n);
		if (s.matches()) {
			if (!"serial".startsWith(s.group(1)) || !s.group(2).equals("0") || !s.group(3).equals("0")) return -1;
			int number = Integer.parseInt(s.group(4));
			return number < SERIAL_PORTS ? GIG_PORTS + number : -1;
		}
		Matcher m = INTERFACE_NAME.matcher(n);
		if (!m.matches() || !"gigabitethernet".startsWith(m.group(1)) || !m.group(2).equals("0")) return -1;
		int port = Integer.parseInt(m.group(3));
		if (port >= GIG_PORTS) return -1;
		if (m.group(4) == null) return port;
		int sub;
		try {
			sub = Integer.parseInt(m.group(4));
		} catch (NumberFormatException e) {
			return -1;
		}
		if (sub < 1 || sub > 4094) return -1;
		for (int i = PORTS; i < interfaces.size(); i++) {
			if (interfaces.get(i).port == port && interfaces.get(i).sub == sub) return i;
		}
		if (!create) return -2;
		interfaces.add(new Interface(port, sub));
		sortSubInterfaces();
		arp.clear();
		sync();
		return parseInterface(name, false);
	}

	public int parseInterface(String name) {
		int index = parseInterface(name, false);
		return index < 0 ? -1 : index;
	}

	private void sortSubInterfaces() {
		List<Interface> subs = new ArrayList<>(interfaces.subList(PORTS, interfaces.size()));
		subs.sort((a, b) -> a.port != b.port ? Integer.compare(a.port, b.port) : Integer.compare(a.sub, b.sub));
		interfaces.subList(PORTS, interfaces.size()).clear();
		interfaces.addAll(subs);
	}

	public boolean removeSubInterface(int index) {
		if (index < PORTS || index >= interfaces.size()) return false;
		interfaces.remove(index);
		arp.clear();
		translations.clear();
		editingIface = 0;
		sync();
		return true;
	}

	public int ifaceCount() { return interfaces.size(); }

	public Interface iface(int index) { return interfaces.get(index); }

	public List<StaticRoute> getStaticRoutes() { return staticRoutes; }

	public Map<String, ArpEntry> getArp() { return arp; }

	public int getEditingPort() { return editingIface; }

	public void setEditingPort(int index) { editingIface = index; }

	public void setAddress(int index, String ip, int prefix) {
		interfaces.get(index).ip = ip;
		interfaces.get(index).prefix = prefix;
		arp.values().removeIf(e -> e.port() == index);
		sync();
	}

	public void clearAddress(int index) {
		setAddress(index, "", -1);
	}

	public void setShutdown(int index, boolean shutdown) {
		interfaces.get(index).shutdown = shutdown;
		if (shutdown) arp.values().removeIf(e -> interfaces.get(e.port()).port == interfaces.get(index).port);
		sync();
	}

	public void setHelper(int index, String helper) {
		interfaces.get(index).helper = helper;
		sync();
	}

	public void setVlan(int index, int vlan) {
		interfaces.get(index).vlan = vlan;
		arp.values().removeIf(e -> e.port() == index);
		sync();
	}

	public void setNat(int index, NatSide side) {
		interfaces.get(index).nat = side;
		translations.clear();
		sync();
	}

	public void addStaticRoute(StaticRoute route) {
		if (!staticRoutes.contains(route)) staticRoutes.add(route);
		sync();
	}

	public boolean removeStaticRoute(StaticRoute route) {
		boolean removed = staticRoutes.remove(route);
		if (removed) sync();
		return removed;
	}

	public TreeMap<Integer, List<AclEntry>> getAccessLists() { return accessLists; }

	public void addAclEntry(int number, AclEntry entry) {
		List<AclEntry> list = accessLists.computeIfAbsent(number, n -> new ArrayList<>());
		if (!list.contains(entry)) list.add(entry);
		sync();
	}

	public boolean removeAcl(int number) {
		boolean removed = accessLists.remove(number) != null;
		if (removed) sync();
		return removed;
	}

	private final Map<String, Integer> aclHits = new java.util.HashMap<>();

	public int aclHits(int number, AclEntry entry) {
		return aclHits.getOrDefault(number + "|" + entry, 0);
	}

	public void clearAclCounters() {
		aclHits.clear();
	}

	public void setAccessGroup(int index, boolean inbound, int number) {
		if (inbound) interfaces.get(index).aclIn = number;
		else interfaces.get(index).aclOut = number;
		setChanged();
	}

	public boolean aclAllows(int index, boolean inbound, com.redstonetracer.net.Flow flow) {
		if (index < 0 || index >= interfaces.size()) return true;
		int number = inbound ? interfaces.get(index).aclIn : interfaces.get(index).aclOut;
		if (number == 0) return true;
		List<AclEntry> list = accessLists.get(number);
		if (list == null) return true;
		for (AclEntry e : list) {
			if (!e.matches(flow)) continue;
			if (!com.redstonetracer.net.NetworkSimulator.isProbe()) aclHits.merge(number + "|" + e, 1, Integer::sum);
			return e.permit();
		}
		return false;
	}

	public String aclDenial(int index, boolean inbound, com.redstonetracer.net.Flow flow) {
		int number = inbound ? interfaces.get(index).aclIn : interfaces.get(index).aclOut;
		String where = "access list " + number + " (" + (inbound ? "in" : "out") + " on " + ifaceName(index) + ")";
		List<AclEntry> list = accessLists.get(number);
		if (list != null) {
			for (AclEntry e : list) {
				if (e.matches(flow) && !e.permit()) return where + " denies it: deny " + e.describe();
			}
		}
		return where + " has no permit that matches " + flow.src() + " -> " + flow.dst() + ", so the implicit 'deny any' at the end drops it";
	}

	public boolean aclPermits(int number, String ip) {
		List<AclEntry> list = accessLists.get(number);
		if (list == null) return false;
		for (AclEntry e : list) if (e.matches(ip)) return e.permit();
		return false;
	}

	public List<NatOverload> getNatOverloads() { return natOverloads; }

	public List<StaticNat> getStaticNats() { return staticNats; }

	public List<NatEntry> getTranslations() { return translations; }

	public void addNatOverload(NatOverload rule) {
		natOverloads.removeIf(r -> r.acl() == rule.acl());
		natOverloads.add(rule);
		translations.clear();
		sync();
	}

	public boolean removeNatOverload(int acl) {
		boolean removed = natOverloads.removeIf(r -> r.acl() == acl);
		if (removed) {
			translations.clear();
			sync();
		}
		return removed;
	}

	public void addStaticNat(StaticNat nat) {
		staticNats.removeIf(s -> s.local().equals(nat.local()) || s.global().equals(nat.global()));
		staticNats.add(nat);
		translations.clear();
		sync();
	}

	public boolean removeStaticNat(StaticNat nat) {
		boolean removed = staticNats.remove(nat);
		if (removed) {
			translations.clear();
			sync();
		}
		return removed;
	}

	public void clearTranslations() {
		translations.clear();
	}

	private void record(NatEntry entry) {
		translations.remove(entry);
		translations.add(entry);
		while (translations.size() > MAX_TRANSLATIONS) translations.removeFirst();
	}

	public String translateOutbound(String src, String dst, int inIface, int outIface) {
		if (src == null || interfaces.get(inIface).nat != NatSide.INSIDE || interfaces.get(outIface).nat != NatSide.OUTSIDE) return src;
		for (StaticNat s : staticNats) {
			if (s.local().equals(src)) {
				record(new NatEntry(src, s.global(), dst, true));
				return s.global();
			}
		}
		for (NatOverload rule : natOverloads) {
			if (!aclPermits(rule.acl(), src)) continue;
			int out = parseInterface(rule.iface());
			if (out < 0 || interfaces.get(out).ip.isEmpty()) continue;
			String global = interfaces.get(out).ip;
			record(new NatEntry(src, global, dst, false));
			return global;
		}
		return src;
	}

	public @Nullable String translateInbound(String dst, String src, int inIface) {
		if (inIface < 0 || interfaces.get(inIface).nat != NatSide.OUTSIDE) return null;
		for (StaticNat s : staticNats) {
			if (s.global().equals(dst)) {
				record(new NatEntry(s.local(), s.global(), src, true));
				return s.local();
			}
		}
		for (int i = translations.size() - 1; i >= 0; i--) {
			NatEntry e = translations.get(i);
			if (!e.isStatic() && e.global().equals(dst) && e.outside().equals(src)) return e.local();
		}
		return null;
	}

	@Override
	public boolean answersArp(int iface, String ip) {
		if (ip.equals(ipOn(iface))) return true;
		Interface i = interfaces.get(iface);
		if (i.nat != NatSide.OUTSIDE || !i.hasAddress()) return false;
		for (StaticNat s : staticNats) {
			if (s.global().equals(ip) && Ipv4.inSubnet(ip, i.ip, i.prefix)) return true;
		}
		return false;
	}

	@Override
	public boolean isPortEnabled(int port) {
		return !interfaces.get(port).shutdown;
	}

	@Override
	protected void onPortDisconnected(int port) {
		arp.values().removeIf(e -> interfaces.get(e.port()).port == port);
	}

	@Override
	public NetworkDeviceBlockEntity asBlockEntity() { return this; }

	@Override
	public @Nullable String ipOn(int index) {
		if (index < 0 || index >= interfaces.size()) return null;
		Interface i = interfaces.get(index);
		if (i.isSub() && i.vlan == 0) return null;
		return i.hasAddress() ? i.ip : null;
	}

	@Override
	public int prefixOn(int index) { return interfaces.get(index).prefix; }

	@Override
	public String macOn(int index) {
		String base = getMac();
		int last = (Integer.parseInt(base.substring(10), 16) + interfaces.get(index).port) & 0xFF;
		return base.substring(0, 10) + String.format("%02x", last);
	}

	@Override
	public int physicalPort(int index) { return interfaces.get(index).port; }

	@Override
	public String ifaceLabel(int index) { return index < 0 || index >= interfaces.size() ? "?" : ifaceName(index); }

	@Override
	public int vlanTag(int index) { return interfaces.get(index).vlan; }

	@Override
	public int ifaceFor(int port, int tag) {
		if (tag == 0) return port;
		for (int i = PORTS; i < interfaces.size(); i++) {
			Interface sub = interfaces.get(i);
			if (sub.port == port && sub.vlan == tag) return i;
		}
		return -1;
	}

	@Override
	public boolean interfaceUp(int index) {
		return ipOn(index) != null && !interfaces.get(index).shutdown && isLinkUp(interfaces.get(index).port);
	}

	@Override
	public boolean ownsIp(String ip) {
		for (Interface i : interfaces) if (i.hasAddress() && i.ip.equals(ip)) return true;
		return false;
	}

	public int connectedPortFor(String ip) {
		int best = -1;
		for (int index = 0; index < interfaces.size(); index++) {
			if (!interfaceUp(index)) continue;
			Interface i = interfaces.get(index);
			if (Ipv4.inSubnet(ip, i.ip, i.prefix) && (best < 0 || i.prefix > interfaces.get(best).prefix)) best = index;
		}
		return best;
	}

	@Override
	public @Nullable Route route(String destination) {
		Route best = null;
		int bestPrefix = -1;
		int bestDistance = Integer.MAX_VALUE;
		int connected = connectedPortFor(destination);
		if (connected >= 0) {
			best = new Route(connected, destination);
			bestPrefix = interfaces.get(connected).prefix;
			bestDistance = 0;
		}
		for (StaticRoute s : staticRoutes) {
			if (!Ipv4.inSubnet(destination, s.network(), s.prefix())) continue;
			if (s.prefix() < bestPrefix || (s.prefix() == bestPrefix && bestDistance <= 1)) continue;
			int exit = connectedPortFor(s.nextHop());
			if (exit < 0) continue;
			best = new Route(exit, s.nextHop());
			bestPrefix = s.prefix();
			bestDistance = 1;
		}
		for (com.redstonetracer.net.DynamicRouting.Learned l : com.redstonetracer.net.DynamicRouting.routes(this)) {
			if (!Ipv4.inSubnet(destination, l.network(), l.prefix())) continue;
			if (l.prefix() < bestPrefix || (l.prefix() == bestPrefix && bestDistance <= l.distance())) continue;
			int exit = connectedPortFor(l.nextHop());
			if (exit < 0) continue;
			best = new Route(exit, l.nextHop());
			bestPrefix = l.prefix();
			bestDistance = l.distance();
		}
		return best;
	}

	public boolean isUsable(StaticRoute route) {
		return connectedPortFor(route.nextHop()) >= 0;
	}

	@Override
	public boolean forwards() { return true; }

	@Override
	public int initialTtl() { return 255; }

	@Override
	public void learnArp(int port, String ip, String mac) {
		arp.remove(ip);
		arp.put(ip, new ArpEntry(mac, port));
	}

	@Override
	public @Nullable String arpLookup(String ip) {
		ArpEntry e = arp.get(ip);
		return e == null ? null : e.mac();
	}

	@Override
	public IosCli.Mode getMode() { return mode; }

	public Telephony getTelephony() { return telephony; }

	public void telephonyChanged() { setChanged(); }

	@Override
	public void setMode(IosCli.Mode mode) { this.mode = mode; }

	@Override
	public String terminalTitle() {
		return getHostname() + " — Console";
	}

	@Override
	public String prompt() {
		return com.redstonetracer.shell.StartupCli.prompt(this, IosCli.gatedPrompt(this, IosCli.prompt(getHostname(), mode)));
	}

	private final com.redstonetracer.service.DeviceSecurity security = new com.redstonetracer.service.DeviceSecurity();
	private final com.redstonetracer.service.StartupConfig startup = new com.redstonetracer.service.StartupConfig();
	private final com.redstonetracer.service.Cdp cdp = new com.redstonetracer.service.Cdp();

	@Override
	public com.redstonetracer.service.Cdp cdp() { return cdp; }

	@Override
	public int[] editingPhysicalPorts() { return new int[] {interfaces.get(editingIface).port}; }

	@Override
	public com.redstonetracer.service.StartupConfig startup() { return startup; }

	@Override
	public List<String> runningConfig() {
		IosCli.Mode before = mode;
		mode = IosCli.Mode.PRIVILEGED;
		try {
			return com.redstonetracer.shell.StartupCli.stripHeader(RouterCli.execute(this, "show running-config").lines());
		} finally {
			mode = before;
		}
	}

	@Override
	public void reloaded() {
		mode = IosCli.Mode.USER;
		arp.clear();
		translations.clear();
		dhcpBindings.clear();
		sync();
	}

	@Override
	public com.redstonetracer.service.DeviceSecurity security() { return security; }

	private final com.redstonetracer.service.RoutingConfig routing = new com.redstonetracer.service.RoutingConfig();

	public com.redstonetracer.service.RoutingConfig routing() { return routing; }

	@Override
	public void setChanged() {
		super.setChanged();
		com.redstonetracer.net.DynamicRouting.invalidate();
	}

	public boolean speaks(com.redstonetracer.service.RoutingConfig.Protocol p, int iface) {
		if (!interfaceUp(iface)) return false;
		String ip = ipOn(iface);
		return p == com.redstonetracer.service.RoutingConfig.Protocol.RIP ? routing.ripCovers(ip) : routing.ospfArea(ip) >= 0;
	}

	public boolean passiveOn(com.redstonetracer.service.RoutingConfig.Protocol p, int iface) {
		return routing.passive(p).contains(fullIfaceName(iface));
	}

	public boolean connectedTo(String network, int prefix) {
		for (int index = 0; index < interfaces.size(); index++) {
			if (!interfaceUp(index) || interfaces.get(index).prefix != prefix) continue;
			if (Ipv4.inSubnet(interfaces.get(index).ip, network, prefix)) return true;
		}
		return false;
	}

	public boolean hasUsableDefault() {
		for (StaticRoute s : staticRoutes) if (s.prefix() == 0 && isUsable(s)) return true;
		return false;
	}

	public String ospfRouterId() {
		if (!routing.ospfRouterId.isEmpty()) return routing.ospfRouterId;
		long best = -1;
		for (Interface i : interfaces) {
			if (!i.hasAddress()) continue;
			long a = Integer.toUnsignedLong(Ipv4.parse(i.ip));
			if (a > best) best = a;
		}
		return best < 0 ? "0.0.0.0" : Ipv4.format((int) best);
	}

	@Override
	public List<String> banner() {
		return IosCli.loginBanner(this, List.of("Redstone Tracer IOS Software, RT-1941 Router (4 GigabitEthernet interfaces)",
			"Interfaces start shut down: configure an address, then 'no shutdown'. Press ? for help.", ""));
	}

	@Override
	public void onTerminalOpened() {
		mode = IosCli.Mode.USER;
		security.lockConsole();
	}

	@Override
	public ShellResult runCommand(String line) {
		ShellResult answered = com.redstonetracer.shell.StartupCli.answer(this, line);
		if (answered != null) return answered;
		ShellResult gated = IosCli.gate(this, line);
		return gated != null ? gated : RouterCli.execute(this, line);
	}

	private boolean relinkConsole = false;

	@Override
	public void serverTick(BlockState state) {
		super.serverTick(state);
		if (relinkConsole && level != null) {
			Link link = link(CONSOLE);
			if (link == null) {
				relinkConsole = false;
			} else if (level.isLoaded(link.peer()) && level.getBlockEntity(link.peer()) instanceof NetworkDeviceBlockEntity peer) {
				Link back = peer.link(link.peerPort());
				if (back != null && back.peer().equals(worldPosition) && back.peerPort() == OLD_CONSOLE) {
					peer.connect(link.peerPort(), worldPosition, CONSOLE, back.cable());
				}
				relinkConsole = false;
			}
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		input.read("Security", com.redstonetracer.service.DeviceSecurity.Saved.CODEC).ifPresentOrElse(security::load, security::reset);
		startup.load(input);
		input.read("Cdp", com.redstonetracer.service.Cdp.Saved.CODEC).ifPresentOrElse(cdp::load, cdp::reset);
		routing.resetRip();
		routing.resetOspf();
		input.read("Routing", com.redstonetracer.service.RoutingConfig.Saved.CODEC).ifPresent(routing::load);
		if (input.getIntOr("PortLayout", 1) < 2) {
			Link old = link(OLD_CONSOLE);
			if (old != null && old.cable() == com.redstonetracer.net.Cables.CableType.CONSOLE) {
				moveLink(OLD_CONSOLE, CONSOLE);
				relinkConsole = true;
			}
		}
		resetInterfaces();
		input.read("Interfaces", SavedInterface.CODEC.listOf()).ifPresent(list -> {
			for (SavedInterface s : list) {
				if (s.port() < 0 || s.port() >= PORTS) continue;
				Interface i;
				if (s.sub() == 0) {
					i = interfaces.get(s.port());
				} else {
					i = new Interface(s.port(), s.sub());
					interfaces.add(i);
				}
				i.vlan = s.vlan();
				i.ip = s.ip();
				i.prefix = s.prefix();
				i.shutdown = s.shutdown();
				i.helper = s.helper();
				i.clockRate = s.clock();
				i.aclIn = s.aclIn();
				i.aclOut = s.aclOut();
				i.encapsulation = s.encap().equals("ppp") ? "ppp" : "hdlc";
				try {
					i.nat = NatSide.valueOf(s.nat());
				} catch (IllegalArgumentException e) {
					i.nat = NatSide.NONE;
				}
			}
		});
		sortSubInterfaces();
		staticRoutes.clear();
		input.read("StaticRoutes", StaticRoute.CODEC.listOf()).ifPresent(staticRoutes::addAll);
		accessLists.clear();
		input.read("AccessLists", SavedAcl.CODEC.listOf()).ifPresent(list ->
			list.forEach(a -> accessLists.put(a.number(), new ArrayList<>(a.entries()))));
		natOverloads.clear();
		input.read("NatOverload", NatOverload.CODEC.listOf()).ifPresent(natOverloads::addAll);
		input.read("Telephony", Telephony.Saved.CODEC).ifPresentOrElse(telephony::load, () -> {
			telephony.reset();
			telephony.dns.clear();
		});
		staticNats.clear();
		input.read("StaticNat", StaticNat.CODEC.listOf()).ifPresent(staticNats::addAll);
		dhcpPools.clear();
		input.read("DhcpPools", SavedPool.CODEC.listOf()).ifPresent(list -> list.forEach(p -> {
			DhcpPool pool = new DhcpPool(p.name());
			pool.network = p.network();
			pool.prefix = p.prefix();
			pool.defaultRouter = p.router();
			pool.dns = p.dns();
			pool.domain = p.domain();
			dhcpPools.put(pool.name, pool);
		}));
		excludedAddresses.clear();
		input.read("DhcpExcluded", Excluded.CODEC.listOf()).ifPresent(excludedAddresses::addAll);
		dhcpBindings.clear();
		input.read("DhcpBindings", Binding.CODEC.listOf()).ifPresent(list -> list.forEach(b -> dhcpBindings.put(b.mac(), b)));
		dhcpService = input.getBooleanOr("DhcpService", true);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.store("Security", com.redstonetracer.service.DeviceSecurity.Saved.CODEC, security.save());
		startup.save(output);
		if (!cdp.isDefault()) output.store("Cdp", com.redstonetracer.service.Cdp.Saved.CODEC, cdp.save());
		output.store("Routing", com.redstonetracer.service.RoutingConfig.Saved.CODEC, routing.save());
		output.putInt("PortLayout", 2);
		List<SavedInterface> saved = new ArrayList<>();
		for (Interface i : interfaces) {
			saved.add(new SavedInterface(i.port, i.sub, i.vlan, i.ip, i.prefix, i.shutdown, i.helper, i.nat.name(), i.clockRate, i.encapsulation, i.aclIn, i.aclOut));
		}
		output.store("Interfaces", SavedInterface.CODEC.listOf(), saved);
		output.store("StaticRoutes", StaticRoute.CODEC.listOf(), List.copyOf(staticRoutes));
		List<SavedAcl> acls = new ArrayList<>();
		accessLists.forEach((n, entries) -> acls.add(new SavedAcl(n, List.copyOf(entries))));
		output.store("AccessLists", SavedAcl.CODEC.listOf(), acls);
		output.store("NatOverload", NatOverload.CODEC.listOf(), List.copyOf(natOverloads));
		output.store("Telephony", Telephony.Saved.CODEC, telephony.save());
		output.store("StaticNat", StaticNat.CODEC.listOf(), List.copyOf(staticNats));
		List<SavedPool> pools = new ArrayList<>();
		dhcpPools.values().forEach(p -> pools.add(new SavedPool(p.name, p.network, p.prefix, p.defaultRouter, p.dns, p.domain)));
		output.store("DhcpPools", SavedPool.CODEC.listOf(), pools);
		output.store("DhcpExcluded", Excluded.CODEC.listOf(), List.copyOf(excludedAddresses));
		output.store("DhcpBindings", Binding.CODEC.listOf(), List.copyOf(dhcpBindings.values()));
		output.putBoolean("DhcpService", dhcpService);
	}
}
