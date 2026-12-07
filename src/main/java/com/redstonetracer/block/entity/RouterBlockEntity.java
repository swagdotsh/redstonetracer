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

public class RouterBlockEntity extends NetworkDeviceBlockEntity implements IpDevice, IosCli.Device {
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

	public record AclEntry(boolean permit, String address, String wildcard) {
		static final Codec<AclEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.fieldOf("Permit").forGetter(AclEntry::permit),
			Codec.STRING.fieldOf("Address").forGetter(AclEntry::address),
			Codec.STRING.fieldOf("Wildcard").forGetter(AclEntry::wildcard)
		).apply(i, AclEntry::new));

		public boolean matches(String ip) {
			Integer a = Ipv4.parse(ip), net = Ipv4.parse(address), wc = Ipv4.parse(wildcard);
			if (a == null || net == null || wc == null) return false;
			return (a & ~wc) == (net & ~wc);
		}

		public String describe() {
			if (wildcard.equals("255.255.255.255")) return "any";
			if (wildcard.equals("0.0.0.0")) return "host " + address;
			return address + " " + wildcard;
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
								  int clock, String encap) {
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
			Codec.STRING.optionalFieldOf("Encapsulation", "hdlc").forGetter(SavedInterface::encap)
		).apply(i, SavedInterface::new));
	}

	private record SavedAcl(int number, List<AclEntry> entries) {
		static final Codec<SavedAcl> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("Number").forGetter(SavedAcl::number),
			AclEntry.CODEC.listOf().fieldOf("Entries").forGetter(SavedAcl::entries)
		).apply(i, SavedAcl::new));
	}

	public record ArpEntry(String mac, int port) {}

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
		int connected = connectedPortFor(destination);
		if (connected >= 0) {
			best = new Route(connected, destination);
			bestPrefix = interfaces.get(connected).prefix;
		}
		for (StaticRoute s : staticRoutes) {
			if (s.prefix() <= bestPrefix || !Ipv4.inSubnet(destination, s.network(), s.prefix())) continue;
			int exit = connectedPortFor(s.nextHop());
			if (exit < 0) continue;
			best = new Route(exit, s.nextHop());
			bestPrefix = s.prefix();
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
		return IosCli.prompt(getHostname(), mode);
	}

	@Override
	public List<String> banner() {
		return List.of("Redstone Tracer IOS Software, RT-1941 Router (4 GigabitEthernet interfaces)",
			"Interfaces start shut down: configure an address, then 'no shutdown'. Press ? for help.", "");
	}

	@Override
	public void onTerminalOpened() {
		mode = IosCli.Mode.USER;
	}

	@Override
	public ShellResult runCommand(String line) {
		return RouterCli.execute(this, line);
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
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putInt("PortLayout", 2);
		List<SavedInterface> saved = new ArrayList<>();
		for (Interface i : interfaces) {
			saved.add(new SavedInterface(i.port, i.sub, i.vlan, i.ip, i.prefix, i.shutdown, i.helper, i.nat.name(), i.clockRate, i.encapsulation));
		}
		output.store("Interfaces", SavedInterface.CODEC.listOf(), saved);
		output.store("StaticRoutes", StaticRoute.CODEC.listOf(), List.copyOf(staticRoutes));
		List<SavedAcl> acls = new ArrayList<>();
		accessLists.forEach((n, entries) -> acls.add(new SavedAcl(n, List.copyOf(entries))));
		output.store("AccessLists", SavedAcl.CODEC.listOf(), acls);
		output.store("NatOverload", NatOverload.CODEC.listOf(), List.copyOf(natOverloads));
		output.store("Telephony", Telephony.Saved.CODEC, telephony.save());
		output.store("StaticNat", StaticNat.CODEC.listOf(), List.copyOf(staticNats));
	}
}
