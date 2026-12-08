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

	private record SavedPort(int port, boolean trunk, int access, int nativeVlan, int voice) {
		static final Codec<SavedPort> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("Port").forGetter(SavedPort::port),
			Codec.BOOL.fieldOf("Trunk").forGetter(SavedPort::trunk),
			Codec.INT.fieldOf("Access").forGetter(SavedPort::access),
			Codec.INT.fieldOf("Native").forGetter(SavedPort::nativeVlan),
			Codec.INT.optionalFieldOf("Voice", 0).forGetter(SavedPort::voice)
		).apply(i, SavedPort::new));
	}

	private record SavedVlan(int id, String name) {
		static final Codec<SavedVlan> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("Id").forGetter(SavedVlan::id),
			Codec.STRING.fieldOf("Name").forGetter(SavedVlan::name)
		).apply(i, SavedVlan::new));
	}

	private final Map<String, MacEntry> macTable = new LinkedHashMap<>();
	private IosCli.Mode mode = IosCli.Mode.USER;
	private final boolean[] shutdown = new boolean[PORTS];
	private final boolean[] trunk = new boolean[PORTS];
	private final int[] accessVlan = new int[PORTS];
	private final int[] nativeVlan = new int[PORTS];
	private final int[] voiceVlan = new int[PORTS];
	private final TreeMap<Integer, String> vlans = new TreeMap<>();
	private int[] editingPorts = {0};
	private int editingVlan = 1;

	private static final Pattern INTERFACE_NAME = Pattern.compile("([a-z]+)\\s*(\\d+)/(\\d+)");

	public SwitchBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.SWITCH, pos, state, PORTS + 1, "Switch");
		resetVlans();
	}

	private void resetVlans() {
		Arrays.fill(trunk, false);
		Arrays.fill(accessVlan, 1);
		Arrays.fill(nativeVlan, 1);
		Arrays.fill(voiceVlan, 0);
		vlans.clear();
		vlans.put(1, "default");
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
		else portSecurity[port].errDisabled = false;
		sync();
	}

	@Override
	public boolean isPortEnabled(int port) {
		return port >= PORTS || (!shutdown[port] && !portSecurity[port].errDisabled);
	}

	@Override
	public @org.jspecify.annotations.Nullable String portDownReason(int port) {
		if (port >= PORTS) return null;
		if (portSecurity[port].errDisabled) return "is err-disabled by port security (shutdown, then no shutdown, to bring it back)";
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
		return "VLAN " + vlan + " doesn't exist on " + getHostname() + " (create it with: vlan " + vlan + ")";
	}

	private final com.redstonetracer.service.PortSecurity[] portSecurity = new com.redstonetracer.service.PortSecurity[PORTS];

	{
		for (int p = 0; p < PORTS; p++) portSecurity[p] = new com.redstonetracer.service.PortSecurity();
	}

	public com.redstonetracer.service.PortSecurity portSecurity(int port) { return portSecurity[port]; }

	public boolean isErrDisabled(int port) { return port < PORTS && portSecurity[port].errDisabled; }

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

	@Override
	public int ingressVlan(int port, int tag) {
		int vlan;
		if (trunk[port]) vlan = tag == 0 ? nativeVlan[port] : tag;
		else if (tag == 0) vlan = accessVlan[port];
		else if (voiceVlan[port] > 0 && tag == voiceVlan[port]) vlan = tag;
		else return -1;
		return vlans.containsKey(vlan) ? vlan : -1;
	}

	@Override
	public int egressTag(int port, int vlan) {
		if (trunk[port]) return vlan == nativeVlan[port] ? 0 : vlan;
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
		return IosCli.gatedPrompt(this, IosCli.prompt(getHostname(), mode));
	}

	private final com.redstonetracer.service.DeviceSecurity security = new com.redstonetracer.service.DeviceSecurity();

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
		ShellResult gated = IosCli.gate(this, line);
		return gated != null ? gated : SwitchCli.execute(this, line);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		input.read("Security", com.redstonetracer.service.DeviceSecurity.Saved.CODEC).ifPresentOrElse(security::load, security::reset);
		Arrays.fill(shutdown, false);
		for (com.redstonetracer.service.PortSecurity ps : portSecurity) ps.load(new com.redstonetracer.service.PortSecurity().save(0));
		input.read("PortSecurity", com.redstonetracer.service.PortSecurity.Saved.CODEC.listOf()).ifPresent(list -> list.forEach(s -> {
			if (s.port() >= 0 && s.port() < PORTS) portSecurity[s.port()].load(s);
		}));
		input.read("ShutdownPorts", Codec.INT.listOf()).ifPresent(list -> list.forEach(p -> {
			if (p >= 0 && p < PORTS) shutdown[p] = true;
		}));
		resetVlans();
		input.read("Vlans", SavedVlan.CODEC.listOf()).ifPresent(list -> list.forEach(v -> vlans.put(v.id(), v.name())));
		input.read("Ports", SavedPort.CODEC.listOf()).ifPresent(list -> list.forEach(p -> {
			if (p.port() < 0 || p.port() >= PORTS) return;
			trunk[p.port()] = p.trunk();
			accessVlan[p.port()] = p.access();
			nativeVlan[p.port()] = p.nativeVlan();
			voiceVlan[p.port()] = p.voice();
		}));
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.store("Security", com.redstonetracer.service.DeviceSecurity.Saved.CODEC, security.save());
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
			if (trunk[p] || accessVlan[p] != 1 || nativeVlan[p] != 1 || voiceVlan[p] != 0) {
				ports.add(new SavedPort(p, trunk[p], accessVlan[p], nativeVlan[p], voiceVlan[p]));
			}
		}
		output.store("Ports", SavedPort.CODEC.listOf(), ports);
	}
}
