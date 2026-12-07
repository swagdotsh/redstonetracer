package com.redstonetracer.block.entity;

import com.redstonetracer.net.Bridge;
import com.redstonetracer.registry.ModBlockEntities;
import com.redstonetracer.shell.ShellResult;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public class AccessPointBlockEntity extends NetworkDeviceBlockEntity implements Bridge {
	public static final int ETHERNET = 0;
	public static final int RADIO = 1;
	public static final int RANGE = 20;

	private String ssid = "Default";
	private String password = "";
	private boolean ethernetEnabled = true;
	private boolean radioEnabled = true;
	private final Set<BlockPos> clients = new LinkedHashSet<>();

	public AccessPointBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.ACCESS_POINT, pos, state, 2, "AccessPoint");
	}

	@Override
	public int portSpeed(int port) {
		return port == ETHERNET ? 1000 : 300;
	}

	@Override
	public com.redstonetracer.net.Cables.PortKind portKind(int port) {
		return port == RADIO ? com.redstonetracer.net.Cables.PortKind.RADIO : com.redstonetracer.net.Cables.PortKind.ETHERNET;
	}

	@Override
	public String portName(int port) {
		return port == ETHERNET ? "Port 0" : "Port 1 (Wireless)";
	}

	@Override
	public boolean acceptsCable(int port) {
		return port == ETHERNET;
	}

	public String getSsid() { return ssid; }

	public String getPassword() { return password; }

	public boolean isSecured() { return !password.isEmpty(); }

	public void setWireless(String ssid, String password) {
		this.ssid = ssid;
		this.password = password;
		sync();
	}

	public boolean isRadioEnabled() { return radioEnabled; }

	public void setRadioEnabled(boolean on) {
		radioEnabled = on;
		sync();
	}

	@Override
	public boolean isPortEnabled(int port) {
		return port == ETHERNET ? ethernetEnabled : radioEnabled;
	}

	public void setEthernetEnabled(boolean on) {
		ethernetEnabled = on;
		sync();
	}

	public void addClient(BlockPos laptop) {
		clients.add(laptop.immutable());
		setChanged();
	}

	public void removeClient(BlockPos laptop) {
		if (clients.remove(laptop)) setChanged();
	}

	public List<LaptopBlockEntity> connectedClients() {
		List<LaptopBlockEntity> list = new ArrayList<>();
		if (level == null || !radioEnabled) return list;
		for (BlockPos pos : clients) {
			if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof LaptopBlockEntity laptop)) continue;
			if (laptop.associatedAccessPoint() == this) list.add(laptop);
		}
		return list;
	}

	public boolean inRange(BlockPos pos) {
		return worldPosition.closerThan(pos, RANGE);
	}

	@Override
	public List<Neighbor> neighbors(int port) {
		if (port != RADIO) return super.neighbors(port);
		List<Neighbor> list = new ArrayList<>();
		for (LaptopBlockEntity laptop : connectedClients()) {
			if (laptop.isPortEnabled(PcBlockEntity.ETH0)) list.add(new Neighbor(laptop, PcBlockEntity.ETH0));
		}
		return list;
	}

	@Override
	public NetworkDeviceBlockEntity activePeer(int port) {
		if (port != RADIO) return super.activePeer(port);
		List<Neighbor> n = neighbors(RADIO);
		return n.isEmpty() ? null : n.getFirst().device();
	}

	@Override
	public int ingressVlan(int port, int tag) { return tag; }

	@Override
	public int egressTag(int port, int vlan) { return vlan; }

	@Override
	public void learn(String mac, int vlan, int port) {}

	@Override
	public String terminalTitle() { return getHostname(); }

	@Override
	public String prompt() { return ""; }

	@Override
	public List<String> banner() { return List.of(); }

	@Override
	public ShellResult runCommand(String line) {
		return ShellResult.of(new ArrayList<>(List.of("This access point has no console. Use its Config tab.")));
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		ssid = input.getStringOr("Ssid", "Default");
		password = input.getStringOr("WifiPassword", "");
		ethernetEnabled = input.getBooleanOr("EthernetEnabled", true);
		radioEnabled = input.getBooleanOr("RadioEnabled", true);
		clients.clear();
		input.read("Clients", BlockPos.CODEC.listOf()).ifPresent(clients::addAll);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putString("Ssid", ssid);
		output.putString("WifiPassword", password);
		output.putBoolean("EthernetEnabled", ethernetEnabled);
		output.putBoolean("RadioEnabled", radioEnabled);
		output.store("Clients", BlockPos.CODEC.listOf(), List.copyOf(clients));
	}
}
