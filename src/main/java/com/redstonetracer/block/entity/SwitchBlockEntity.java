package com.redstonetracer.block.entity;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.redstonetracer.net.Bridge;
import com.redstonetracer.registry.ModBlockEntities;
import com.redstonetracer.shell.IosCli;
import com.redstonetracer.shell.ShellResult;
import com.redstonetracer.shell.SwitchCli;
import java.util.ArrayList;
import java.util.Arrays;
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

public class SwitchBlockEntity extends NetworkDeviceBlockEntity implements IosCli.Device, Bridge {
	public static final int FAST_PORTS = 24;
	public static final int GIG_PORTS = 2;
	public static final int PORTS = FAST_PORTS + GIG_PORTS;
	public static final int CONSOLE = PORTS;
	public static final int MAX_VLAN = 4094;

	public record MacEntry(int vlan, String mac, int port) {}

	private record SavedPort(int port, boolean trunk, int access, int nativeVlan, int voice, String allowed) {
		static final Codec<SavedPort> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("Port").forGetter(SavedPort::port),
			Codec.BOOL.fieldOf("Trunk").forGetter(SavedPort::trunk),
			Codec.INT.fieldOf("Access").forGetter(SavedPort::access),
			Codec.INT.fieldOf("Native").forGetter(SavedPort::nativeVlan),
			Codec.INT.optionalFieldOf("Voice", 0).forGetter(SavedPort::voice),
			Codec.STRING.optionalFieldOf("Allowed", "").forGetter(SavedPort::allowed)
		).apply(i, SavedPort::new));
	}

	private record SavedVlan(int id, String name) {
		static final Codec<SavedVlan> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("Id").forGetter(SavedVlan::id),
			Codec.STRING.fieldOf("Name").forGetter(SavedVlan::name)
		).apply(i, SavedVlan::new));
	}

	public record SavedStp(String mode, Map<Integer, Integer> priorities, List<Integer> disabled, List<Integer> portfast, List<Integer> bpduGuard,
						   List<Integer> tripped, Map<Integer, Integer> costs, Map<Integer, Integer> portPriorities) {
		private static final Codec<Map<Integer, Integer>> INT_MAP = Codec.unboundedMap(Codec.STRING.xmap(Integer::parseInt, String::valueOf), Codec.INT);
		public static final Codec<SavedStp> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.optionalFieldOf("Mode", "pvst").forGetter(SavedStp::mode),
			INT_MAP.optionalFieldOf("Priorities", Map.of()).forGetter(SavedStp::priorities),
			Codec.INT.listOf().optionalFieldOf("Disabled", List.of()).forGetter(SavedStp::disabled),
			Codec.INT.listOf().optionalFieldOf("Portfast", List.of()).forGetter(SavedStp::portfast),
			Codec.INT.listOf().optionalFieldOf("BpduGuard", List.of()).forGetter(SavedStp::bpduGuard),
			Codec.INT.listOf().optionalFieldOf("Tripped", List.of()).forGetter(SavedStp::tripped),
			INT_MAP.optionalFieldOf("Costs", Map.of()).forGetter(SavedStp::costs),
			INT_MAP.optionalFieldOf("PortPriorities", Map.of()).forGetter(SavedStp::portPriorities)
		).apply(i, SavedStp::new));
	}

	private final Map<String, MacEntry> macTable = new LinkedHashMap<>();
	private String stpMode = "pvst";
	private final TreeMap<Integer, Integer> stpPriority = new TreeMap<>();
	private final java.util.TreeSet<Integer> stpDisabled = new java.util.TreeSet<>();
	private final boolean[] portfast = new boolean[PORTS];
	private final boolean[] bpduGuard = new boolean[PORTS];
	private final boolean[] bpduTripped = new boolean[PORTS];
	private final int[] stpCost = new int[PORTS];
	private final int[] portPriority = new int[PORTS];
	private int blockedMask;
	private IosCli.Mode mode = IosCli.Mode.USER;
	private final boolean[] shutdown = new boolean[PORTS];
	private final boolean[] trunk = new boolean[PORTS];
	private final int[] accessVlan = new int[PORTS];
	private final int[] nativeVlan = new int[PORTS];
	private final int[] voiceVlan = new int[PORTS];
	private final java.util.BitSet[] allowedVlans = new java.util.BitSet[PORTS];
	private final int[] reportedNative = new int[PORTS];
	private final int[] channelGroup = new int[PORTS];
	private final com.redstonetracer.net.EtherChannel.@org.jspecify.annotations.Nullable Mode[] channelMode = new com.redstonetracer.net.EtherChannel.Mode[PORTS];
	private final com.redstonetracer.net.EtherChannel.Status[] reportedChannel = new com.redstonetracer.net.EtherChannel.Status[PORTS];

	private record SavedChannel(int port, int group, String mode) {
		static final Codec<SavedChannel> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("Port").forGetter(SavedChannel::port),
			Codec.INT.fieldOf("Group").forGetter(SavedChannel::group),
			Codec.STRING.fieldOf("Mode").forGetter(SavedChannel::mode)
		).apply(i, SavedChannel::new));
	}
	private final TreeMap<Integer, String> vlans = new TreeMap<>();
	private int[] editingPorts = {0};
	private int editingVlan = 1;

	private static final Pattern INTERFACE_NAME = Pattern.compile("([a-z]+)\\s*(\\d+)/(\\d+)");

	public SwitchBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.SWITCH, pos, state, PORTS + 1, "Switch");
		resetVlans();
		resetStp();
	}

	private void resetVlans() {
		Arrays.fill(trunk, false);
		Arrays.fill(accessVlan, 1);
		Arrays.fill(nativeVlan, 1);
		Arrays.fill(voiceVlan, 0);
		Arrays.fill(allowedVlans, null);
		Arrays.fill(channelGroup, 0);
		Arrays.fill(channelMode, null);
		vlans.clear();
		vlans.put(1, "default");
	}

	private void resetStp() {
		stpMode = "pvst";
		stpPriority.clear();
		stpDisabled.clear();
		Arrays.fill(portfast, false);
		Arrays.fill(bpduGuard, false);
		Arrays.fill(bpduTripped, false);
		Arrays.fill(stpCost, 0);
		Arrays.fill(portPriority, com.redstonetracer.net.SpanningTree.DEFAULT_PORT_PRIORITY);
	}

	public String getStpMode() { return stpMode; }

	public void setStpMode(String mode) {
		stpMode = mode;
		setChanged();
	}

	public boolean stpEnabled(int vlan) { return !stpDisabled.contains(vlan); }

	public void setStpEnabled(int vlan, boolean on) {
		if (on) stpDisabled.remove(vlan);
		else stpDisabled.add(vlan);
		setChanged();
	}

	public java.util.SortedSet<Integer> stpDisabledVlans() { return stpDisabled; }

	public int stpPriority(int vlan) { return stpPriority.getOrDefault(vlan, com.redstonetracer.net.SpanningTree.DEFAULT_PRIORITY); }

	public void setStpPriority(int vlan, int priority) {
		if (priority == com.redstonetracer.net.SpanningTree.DEFAULT_PRIORITY) stpPriority.remove(vlan);
		else stpPriority.put(vlan, priority);
		setChanged();
	}

	public Map<Integer, Integer> stpPriorities() { return stpPriority; }

	public com.redstonetracer.net.SpanningTree.BridgeId bridgeId(int vlan) {
		return new com.redstonetracer.net.SpanningTree.BridgeId(stpPriority(vlan) + vlan, getMac());
	}

	public com.redstonetracer.net.SpanningTree.PortId stpPortId(int port) {
		return new com.redstonetracer.net.SpanningTree.PortId(portPriority[port], port + 1);
	}

	public int getPortPriority(int port) { return portPriority[port]; }

	public void setPortPriority(int port, int priority) {
		portPriority[port] = priority;
		setChanged();
	}

	public int getStpCostSetting(int port) { return stpCost[port]; }

	public void setStpCost(int port, int cost) {
		stpCost[port] = cost;
		setChanged();
	}

	public int channelGroup(int port) { return port >= 0 && port < PORTS ? channelGroup[port] : 0; }

	public com.redstonetracer.net.EtherChannel.@org.jspecify.annotations.Nullable Mode channelMode(int port) { return channelMode[port]; }

	public void setChannel(int port, int group, com.redstonetracer.net.EtherChannel.@org.jspecify.annotations.Nullable Mode mode) {
		channelGroup[port] = mode == null ? 0 : group;
		channelMode[port] = mode == null ? null : mode;
		forgetPort(port);
		sync();
	}

	public int stpCost(int port) {
		if (stpCost[port] > 0) return stpCost[port];
		int speed = com.redstonetracer.net.EtherChannel.speed(this, port);
		return com.redstonetracer.net.SpanningTree.defaultCost(speed > 0 ? speed : portSpeed(port));
	}

	public boolean isPortfast(int port) { return portfast[port]; }

	public void setPortfast(int port, boolean on) {
		portfast[port] = on;
		setChanged();
	}

	public boolean hasBpduGuard(int port) { return bpduGuard[port]; }

	public void setBpduGuard(int port, boolean on) {
		bpduGuard[port] = on;
		setChanged();
	}

	public boolean isBpduGuardTripped(int port) { return port < PORTS && bpduTripped[port]; }

	public List<Integer> vlansOn(int port) {
		List<Integer> out = new ArrayList<>();
		for (int vlan : vlans.keySet()) if (egressTag(port, vlan) >= 0) out.add(vlan);
		return out;
	}

	public boolean isStpBlocked(int port) {
		return port >= 0 && port < PORTS && (blockedMask >> port & 1) != 0;
	}

	@Override
	public void serverTick(BlockState state) {
		super.serverTick(state);
		if (level == null || level.getGameTime() % 20 != 0) return;
		boolean changed = false;
		for (int port = 0; port < PORTS; port++) {
			if (!bpduGuard[port] || bpduTripped[port]) continue;
			if (activePeer(port) instanceof SwitchBlockEntity peer && peer.sendsBpdus(link(port).peerPort())) {
				bpduTripped[port] = true;
				forgetPort(port);
				changed = true;
				log("%SPANTREE-2-BLOCK_BPDUGUARD: Received BPDU on port " + fullPortName(port) + " with BPDU Guard enabled. Disabling port.");
				log("%PM-4-ERR_DISABLE: bpduguard error detected on " + portName(port) + ", putting " + portName(port) + " in err-disable state");
			}
		}
		checkNativeVlans();
		checkChannels();
		int mask = 0;
		for (int vlan : vlans.keySet()) {
			if (!stpEnabled(vlan)) continue;
			com.redstonetracer.net.SpanningTree<SwitchBlockEntity> tree = null;
			for (int port = 0; port < PORTS; port++) {
				if (!isLinkUp(port) || egressTag(port, vlan) < 0) continue;
				if (tree == null) tree = com.redstonetracer.net.Stp.tree(this, vlan);
				if (!tree.forwards(this, com.redstonetracer.net.EtherChannel.carrier(this, port))) mask |= 1 << port;
			}
		}
		if (mask != blockedMask) {
			blockedMask = mask;
			changed = true;
		}
		if (changed) sync();
	}

	private void checkChannels() {
		for (int port = 0; port < PORTS; port++) {
			com.redstonetracer.net.EtherChannel.Status now = com.redstonetracer.net.EtherChannel.status(this, port);
			com.redstonetracer.net.EtherChannel.Status was = reportedChannel[port];
			reportedChannel[port] = now;
			if (was == null || was == now) continue;
			String po = "Port-channel" + channelGroup[port];
			if (now == com.redstonetracer.net.EtherChannel.Status.BUNDLED) log("%EC-5-BUNDLE: Interface " + portName(port) + " joined port-channel " + po);
			else if (was == com.redstonetracer.net.EtherChannel.Status.BUNDLED) log("%EC-5-UNBUNDLE: Interface " + portName(port) + " left the port-channel " + po);
			if (now == com.redstonetracer.net.EtherChannel.Status.SUSPENDED) {
				log("%EC-5-CANNOT_BUNDLE2: " + portName(port) + " is not compatible with " + portName(com.redstonetracer.net.EtherChannel.reference(this, channelGroup[port]))
					+ " and will be suspended (VLAN settings differ)");
			}
		}
	}

	public int nativeMismatchWith(int port) {
		if (!trunk[port] || !isLinkUp(port)) return 0;
		if (!(activePeer(port) instanceof SwitchBlockEntity peer)) return 0;
		int peerPort = link(port).peerPort();
		if (peerPort >= PORTS || !peer.isTrunk(peerPort)) return 0;
		return peer.getNativeVlan(peerPort) != nativeVlan[port] ? peer.getNativeVlan(peerPort) : 0;
	}

	private void checkNativeVlans() {
		for (int port = 0; port < PORTS; port++) {
			int theirs = nativeMismatchWith(port);
			boolean seen = theirs != 0 && cdp.enabledOn(port) && activePeer(port) instanceof SwitchBlockEntity peer
				&& peer.cdp().enabledOn(link(port).peerPort());
			int key = seen ? nativeVlan[port] * 10000 + theirs : 0;
			if (key == reportedNative[port]) continue;
			reportedNative[port] = key;
			if (seen) {
				SwitchBlockEntity peer = (SwitchBlockEntity) activePeer(port);
				log("%CDP-4-NATIVE_VLAN_MISMATCH: Native VLAN mismatch discovered on " + fullPortName(port) + " (" + nativeVlan[port] + "), with "
					+ peer.getHostname() + " " + peer.fullPortName(link(port).peerPort()) + " (" + theirs + ").");
			}
		}
	}

	public boolean sendsBpdus(int port) {
		if (port >= PORTS || !isPortEnabled(port)) return false;
		for (int vlan : vlansOn(port)) if (stpEnabled(vlan)) return true;
		return false;
	}

	public static boolean isGigabit(int port) {
		return port >= FAST_PORTS && port < PORTS;
	}

	@Override
	public com.redstonetracer.net.Cables.PortKind portKind(int port) {
		return port == CONSOLE ? com.redstonetracer.net.Cables.PortKind.CONSOLE : com.redstonetracer.net.Cables.PortKind.ETHERNET;
	}

	@Override
	public boolean fiberCapable(int port) {
		return isGigabit(port);
	}

	@Override
	public boolean isMdix() {
		return true;
	}

	@Override
	public String portName(int port) {
		if (port == CONSOLE) return "Console";
		return isGigabit(port) ? "Gi0/" + (port - FAST_PORTS + 1) : "Fa0/" + (port + 1);
	}

	public String fullPortName(int port) {
		if (port == CONSOLE) return "Console";
		return isGigabit(port) ? "GigabitEthernet0/" + (port - FAST_PORTS + 1) : "FastEthernet0/" + (port + 1);
	}

	@Override
	public int portSpeed(int port) {
		return isGigabit(port) ? 1000 : 100;
	}

	@Override
	public int freePortFor(NetworkDeviceBlockEntity other, com.redstonetracer.net.Cables.CableType cable) {
		boolean infrastructure = other instanceof SwitchBlockEntity || other instanceof RouterBlockEntity
			|| other instanceof ServerBlockEntity || other instanceof AccessPointBlockEntity || other instanceof CloudBlockEntity;
		if (infrastructure && cable != com.redstonetracer.net.Cables.CableType.CONSOLE) {
			for (int port = FAST_PORTS; port < PORTS; port++) if (link(port) == null) return port;
		}
		return freePort(cable);
	}

	public int parseInterface(String name) {
		Matcher m = INTERFACE_NAME.matcher(name.toLowerCase(Locale.ROOT).strip());
		if (!m.matches() || !m.group(2).equals("0")) return -1;
		int number = Integer.parseInt(m.group(3));
		if ("fastethernet".startsWith(m.group(1))) return number >= 1 && number <= FAST_PORTS ? number - 1 : -1;
		if ("gigabitethernet".startsWith(m.group(1))) return number >= 1 && number <= GIG_PORTS ? FAST_PORTS + number - 1 : -1;
		return -1;
	}

	public int[] getEditingPorts() { return editingPorts; }

	public void setEditingPorts(int... ports) { editingPorts = ports; }

	public int getEditingVlan() { return editingVlan; }

	public void setEditingVlan(int vlan) { editingVlan = vlan; }

	public boolean isShutdown(int port) { return shutdown[port]; }

	public void setShutdown(int port, boolean off) {
		shutdown[port] = off;
		if (off) forgetPort(port);
		else {
			portSecurity[port].errDisabled = false;
			bpduTripped[port] = false;
		}
		sync();
	}

	@Override
	public boolean isPortEnabled(int port) {
		return port >= PORTS || (!shutdown[port] && !portSecurity[port].errDisabled && !bpduTripped[port]);
	}

	@Override
	public @org.jspecify.annotations.Nullable String portDownReason(int port) {
		if (port >= PORTS) return null;
		if (portSecurity[port].errDisabled) return "is err-disabled by port security (shutdown, then no shutdown, to bring it back)";
		if (bpduTripped[port]) return "is err-disabled by BPDU guard: a switch is plugged into it (unplug it, then shutdown and no shutdown)";
		return shutdown[port] ? "is shut down (no shutdown to enable it)" : null;
	}

	@Override
	public String ingressProblem(int port, int tag) {
		if (port < 0 || port >= PORTS) return Bridge.super.ingressProblem(port, tag);
		int vlan;
		if (trunk[port]) vlan = tag == 0 ? nativeVlan[port] : tag;
		else if (tag == 0) vlan = accessVlan[port];
		else if (voiceVlan[port] > 0 && tag == voiceVlan[port]) vlan = tag;
		else return "access port in VLAN " + accessVlan[port] + " got a frame tagged VLAN " + tag
			+ " (the other end is a trunk or subinterface: make this port a trunk too)";
		if (trunk[port] && !allows(port, vlan)) {
			return "the trunk doesn't allow VLAN " + vlan + " (switchport trunk allowed vlan add " + vlan + ")";
		}
		return "VLAN " + vlan + " doesn't exist on " + getHostname() + " (create it with: vlan " + vlan + ")";
	}

	private final com.redstonetracer.service.PortSecurity[] portSecurity = new com.redstonetracer.service.PortSecurity[PORTS];

	{
		for (int p = 0; p < PORTS; p++) portSecurity[p] = new com.redstonetracer.service.PortSecurity();
	}

	public com.redstonetracer.service.PortSecurity portSecurity(int port) { return portSecurity[port]; }

	public boolean isErrDisabled(int port) { return port < PORTS && (portSecurity[port].errDisabled || bpduTripped[port]); }

	public void portSecurityChanged(int port) {
		if (!portSecurity[port].errDisabled && !portSecurity[port].enabled) forgetPort(port);
		sync();
	}

	@Override
	public boolean admit(int port, String mac) {
		if (port < 0 || port >= PORTS || trunk[port] || mac == null || mac.isEmpty()) return true;
		if (com.redstonetracer.net.NetworkSimulator.isProbe()) return portSecurity[port].wouldAdmit(mac);
		switch (portSecurity[port].admit(mac)) {
			case ALLOW -> { return true; }
			case LEARNED -> {
				setChanged();
				return true;
			}
			case SHUTDOWN -> {
				forgetPort(port);
				log("%PM-4-ERR_DISABLE: psecure-violation error detected on " + portName(port) + ", putting " + portName(port) + " in err-disable state");
				log("%PORT_SECURITY-2-PSECURE_VIOLATION: Security violation occurred, caused by MAC address "
					+ com.redstonetracer.net.Mac.dotted(mac) + " on port " + fullPortName(port) + ".");
				sync();
				return false;
			}
			default -> { return false; }
		}
	}

	public TreeMap<Integer, String> getVlans() { return vlans; }

	public static String defaultVlanName(int id) {
		return String.format("VLAN%04d", id);
	}

	public void createVlan(int id) {
		if (!vlans.containsKey(id)) {
			vlans.put(id, defaultVlanName(id));
			sync();
		}
	}

	public void nameVlan(int id, String name) {
		vlans.put(id, name);
		sync();
	}

	public boolean deleteVlan(int id) {
		if (id == 1 || vlans.remove(id) == null) return false;
		macTable.values().removeIf(e -> e.vlan() == id);
		sync();
		return true;
	}

	public boolean isTrunk(int port) { return trunk[port]; }

	public int getAccessVlan(int port) { return accessVlan[port]; }

	public int getNativeVlan(int port) { return nativeVlan[port]; }

	public void setTrunk(int port, boolean isTrunk) {
		trunk[port] = isTrunk;
		forgetPort(port);
		sync();
	}

	public void setAccessVlan(int port, int vlan) {
		createVlan(vlan);
		accessVlan[port] = vlan;
		forgetPort(port);
		sync();
	}

	public void setNativeVlan(int port, int vlan) {
		createVlan(vlan);
		nativeVlan[port] = vlan;
		forgetPort(port);
		sync();
	}

	public boolean isInactive(int port) {
		return !trunk[port] && !vlans.containsKey(accessVlan[port]);
	}

	public int getVoiceVlan(int port) { return voiceVlan[port]; }

	public void setVoiceVlan(int port, int vlan) {
		if (vlan > 0) createVlan(vlan);
		voiceVlan[port] = vlan;
		forgetPort(port);
		setChanged();
	}

	public boolean allows(int port, int vlan) {
		return allowedVlans[port] == null || allowedVlans[port].get(vlan);
	}

	public java.util.BitSet allowedVlans(int port) {
		if (allowedVlans[port] != null) return (java.util.BitSet) allowedVlans[port].clone();
		java.util.BitSet all = new java.util.BitSet();
		all.set(1, MAX_VLAN + 1);
		return all;
	}

	public boolean allowsAll(int port) { return allowedVlans[port] == null; }

	public String allowedText(int port) {
		return allowedVlans[port] == null ? "1-" + MAX_VLAN : com.redstonetracer.net.VlanList.format(allowedVlans[port]);
	}

	public void setAllowedVlans(int port, java.util.@org.jspecify.annotations.Nullable BitSet set) {
		allowedVlans[port] = set == null || com.redstonetracer.net.VlanList.isAll(set) ? null : (java.util.BitSet) set.clone();
		forgetPort(port);
		sync();
	}

	@Override
	public @org.jspecify.annotations.Nullable String egressProblem(int port, int vlan) {
		if (port < 0 || port >= PORTS || !trunk[port] || allows(port, vlan) || link(port) == null) return null;
		return getHostname() + " " + portName(port) + ": the trunk doesn't carry VLAN " + vlan
			+ " (switchport trunk allowed vlan add " + vlan + ")";
	}

	@Override
	public int ingressVlan(int port, int tag) {
		int vlan;
		if (trunk[port]) vlan = tag == 0 ? nativeVlan[port] : tag;
		else if (tag == 0) vlan = accessVlan[port];
		else if (voiceVlan[port] > 0 && tag == voiceVlan[port]) vlan = tag;
		else return -1;
		if (trunk[port] && !allows(port, vlan)) return -1;
		return vlans.containsKey(vlan) ? vlan : -1;
	}

	@Override
	public int egressTag(int port, int vlan) {
		if (trunk[port]) return !allows(port, vlan) ? -1 : vlan == nativeVlan[port] ? 0 : vlan;
		if (accessVlan[port] == vlan) return 0;
		return voiceVlan[port] > 0 && voiceVlan[port] == vlan ? vlan : -1;
	}

	public Map<String, MacEntry> getMacTable() { return macTable; }

	@Override
	public void learn(String mac, int vlan, int port) {
		String key = vlan + "/" + mac;
		macTable.remove(key);
		macTable.put(key, new MacEntry(vlan, mac, port));
	}

	private void forgetPort(int port) {
		macTable.values().removeIf(e -> e.port() == port);
	}

	@Override
	protected void onPortDisconnected(int port) {
		forgetPort(port);
	}

	@Override
	public IosCli.Mode getMode() { return mode; }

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
	public int[] editingPhysicalPorts() { return editingPorts.clone(); }

	@Override
	public com.redstonetracer.service.StartupConfig startup() { return startup; }

	@Override
	public List<String> runningConfig() {
		IosCli.Mode before = mode;
		mode = IosCli.Mode.PRIVILEGED;
		try {
			return com.redstonetracer.shell.StartupCli.stripHeader(SwitchCli.execute(this, "show running-config").lines());
		} finally {
			mode = before;
		}
	}

	@Override
	public void reloaded() {
		mode = IosCli.Mode.USER;
		macTable.clear();
		sync();
	}

	@Override
	public com.redstonetracer.service.DeviceSecurity security() { return security; }

	@Override
	public List<String> banner() {
		return IosCli.loginBanner(this, List.of("Redstone Tracer IOS Software, RT-2960 (24 ports)", "Press ? for help.", ""));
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
		return gated != null ? gated : SwitchCli.execute(this, line);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		input.read("Security", com.redstonetracer.service.DeviceSecurity.Saved.CODEC).ifPresentOrElse(security::load, security::reset);
		startup.load(input);
		input.read("Cdp", com.redstonetracer.service.Cdp.Saved.CODEC).ifPresentOrElse(cdp::load, cdp::reset);
		Arrays.fill(shutdown, false);
		for (com.redstonetracer.service.PortSecurity ps : portSecurity) ps.load(new com.redstonetracer.service.PortSecurity().save(0));
		input.read("PortSecurity", com.redstonetracer.service.PortSecurity.Saved.CODEC.listOf()).ifPresent(list -> list.forEach(s -> {
			if (s.port() >= 0 && s.port() < PORTS) portSecurity[s.port()].load(s);
		}));
		input.read("ShutdownPorts", Codec.INT.listOf()).ifPresent(list -> list.forEach(p -> {
			if (p >= 0 && p < PORTS) shutdown[p] = true;
		}));
		resetVlans();
		resetStp();
		input.read("Stp", SavedStp.CODEC).ifPresent(this::loadStp);
		blockedMask = input.getIntOr("StpBlocked", 0);
		input.read("Vlans", SavedVlan.CODEC.listOf()).ifPresent(list -> list.forEach(v -> vlans.put(v.id(), v.name())));
		input.read("Ports", SavedPort.CODEC.listOf()).ifPresent(list -> list.forEach(p -> {
			if (p.port() < 0 || p.port() >= PORTS) return;
			trunk[p.port()] = p.trunk();
			accessVlan[p.port()] = p.access();
			nativeVlan[p.port()] = p.nativeVlan();
			voiceVlan[p.port()] = p.voice();
			allowedVlans[p.port()] = p.allowed().isEmpty() ? null : com.redstonetracer.net.VlanList.parse(p.allowed());
		}));
		input.read("Channels", SavedChannel.CODEC.listOf()).ifPresent(list -> list.forEach(c -> {
			com.redstonetracer.net.EtherChannel.Mode m = com.redstonetracer.net.EtherChannel.Mode.parse(c.mode());
			if (c.port() < 0 || c.port() >= PORTS || m == null || c.group() < 1 || c.group() > com.redstonetracer.net.EtherChannel.MAX_GROUP) return;
			channelGroup[c.port()] = c.group();
			channelMode[c.port()] = m;
		}));
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.store("Security", com.redstonetracer.service.DeviceSecurity.Saved.CODEC, security.save());
		startup.save(output);
		if (!cdp.isDefault()) output.store("Cdp", com.redstonetracer.service.Cdp.Saved.CODEC, cdp.save());
		List<Integer> off = new ArrayList<>();
		for (int p = 0; p < PORTS; p++) if (shutdown[p]) off.add(p);
		output.store("ShutdownPorts", Codec.INT.listOf(), off);
		List<com.redstonetracer.service.PortSecurity.Saved> secure = new ArrayList<>();
		for (int p = 0; p < PORTS; p++) {
			if (!portSecurity[p].isDefault() || portSecurity[p].errDisabled) secure.add(portSecurity[p].save(p));
		}
		output.store("PortSecurity", com.redstonetracer.service.PortSecurity.Saved.CODEC.listOf(), secure);
		List<SavedVlan> savedVlans = new ArrayList<>();
		vlans.forEach((id, name) -> savedVlans.add(new SavedVlan(id, name)));
		output.store("Vlans", SavedVlan.CODEC.listOf(), savedVlans);
		List<SavedPort> ports = new ArrayList<>();
		for (int p = 0; p < PORTS; p++) {
			if (trunk[p] || accessVlan[p] != 1 || nativeVlan[p] != 1 || voiceVlan[p] != 0 || allowedVlans[p] != null) {
				ports.add(new SavedPort(p, trunk[p], accessVlan[p], nativeVlan[p], voiceVlan[p],
					allowedVlans[p] == null ? "" : com.redstonetracer.net.VlanList.format(allowedVlans[p])));
			}
		}
		output.store("Ports", SavedPort.CODEC.listOf(), ports);
		List<SavedChannel> channels = new ArrayList<>();
		for (int p = 0; p < PORTS; p++) if (channelGroup[p] > 0 && channelMode[p] != null) channels.add(new SavedChannel(p, channelGroup[p], channelMode[p].word));
		if (!channels.isEmpty()) output.store("Channels", SavedChannel.CODEC.listOf(), channels);
		output.store("Stp", SavedStp.CODEC, saveStp());
		output.putInt("StpBlocked", blockedMask);
	}

	private static List<Integer> flagged(boolean[] flags) {
		List<Integer> out = new ArrayList<>();
		for (int p = 0; p < flags.length; p++) if (flags[p]) out.add(p);
		return out;
	}

	private SavedStp saveStp() {
		Map<Integer, Integer> costs = new TreeMap<>(), prios = new TreeMap<>();
		for (int p = 0; p < PORTS; p++) {
			if (stpCost[p] > 0) costs.put(p, stpCost[p]);
			if (portPriority[p] != com.redstonetracer.net.SpanningTree.DEFAULT_PORT_PRIORITY) prios.put(p, portPriority[p]);
		}
		return new SavedStp(stpMode, Map.copyOf(stpPriority), List.copyOf(stpDisabled), flagged(portfast), flagged(bpduGuard), flagged(bpduTripped),
			costs, prios);
	}

	private void loadStp(SavedStp s) {
		stpMode = s.mode();
		stpPriority.putAll(s.priorities());
		stpDisabled.addAll(s.disabled());
		for (int p : s.portfast()) if (p >= 0 && p < PORTS) portfast[p] = true;
		for (int p : s.bpduGuard()) if (p >= 0 && p < PORTS) bpduGuard[p] = true;
		for (int p : s.tripped()) if (p >= 0 && p < PORTS) bpduTripped[p] = true;
		s.costs().forEach((p, c) -> { if (p >= 0 && p < PORTS) stpCost[p] = c; });
		s.portPriorities().forEach((p, c) -> { if (p >= 0 && p < PORTS) portPriority[p] = c; });
	}

	@Override
	protected boolean syncsToClient(String key) {
		return key.equals("StpBlocked") || super.syncsToClient(key);
	}
}
