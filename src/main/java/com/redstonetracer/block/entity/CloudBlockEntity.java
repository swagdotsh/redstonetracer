package com.redstonetracer.block.entity;

import com.redstonetracer.net.IpDevice;
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.registry.ModBlockEntities;
import com.redstonetracer.service.Codecs;
import com.redstonetracer.service.PublicInternet;
import com.redstonetracer.service.ServerServices;
import com.redstonetracer.service.ServiceHost;
import com.redstonetracer.shell.ShellResult;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

public class CloudBlockEntity extends NetworkDeviceBlockEntity implements IpDevice, ServiceHost {
	public static final int PORTS = 4;

	private final LinkedHashMap<String, String> dnsRecords = new LinkedHashMap<>();

	public CloudBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.CLOUD, pos, state, PORTS, "Internet");
	}

	@Override
	public int portSpeed(int port) {
		return 1000;
	}

	@Override
	public boolean isMdix() {
		return true;
	}

	@Override
	public boolean fiberCapable(int port) {
		return true;
	}

	@Override
	public String portName(int port) {
		return "Eth" + port;
	}

	public static String gatewayOn(int port) {
		return "203.0." + (113 + port) + ".1";
	}

	public static String customerAddressOn(int port) {
		return "203.0." + (113 + port) + ".2";
	}

	public LinkedHashMap<String, String> getDnsRecords() { return dnsRecords; }

	public void putDnsRecord(String name, String ip) {
		dnsRecords.put(name, ip);
		setChanged();
	}

	public boolean removeDnsRecord(String name) {
		boolean removed = dnsRecords.remove(name) != null;
		if (removed) setChanged();
		return removed;
	}

	@Override
	public NetworkDeviceBlockEntity asBlockEntity() { return this; }

	@Override
	public @Nullable String ipOn(int port) { return gatewayOn(port); }

	@Override
	public int prefixOn(int port) { return 24; }

	@Override
	public String macOn(int port) {
		String base = getMac();
		int last = (Integer.parseInt(base.substring(10), 16) + port) & 0xFF;
		return base.substring(0, 10) + String.format("%02x", last);
	}

	@Override
	public boolean ownsIp(String ip) {
		for (int port = 0; port < PORTS; port++) if (gatewayOn(port).equals(ip)) return true;
		return PublicInternet.isHost(ip);
	}

	@Override
	public @Nullable Route route(String destination) {
		for (int port = 0; port < PORTS; port++) {
			if (Ipv4.inSubnet(destination, gatewayOn(port), 24) && isLinkUp(port)) return new Route(port, destination);
		}
		return null;
	}

	@Override
	public boolean forwards() { return true; }

	@Override
	public int initialTtl() { return 64; }

	@Override
	public void learnArp(int port, String ip, String mac) {}

	@Override
	public @Nullable String arpLookup(String ip) { return null; }

	@Override
	public boolean dropsPrivateSources() { return true; }

	@Override
	public @Nullable ServerServices servicesAt(String ip) {
		return PublicInternet.services(ip, dnsRecords);
	}

	@Override
	public String serviceHostName(String ip) {
		return PublicInternet.nameOf(ip);
	}

	@Override
	public void servicesChanged() {}

	@Override
	public String terminalTitle() { return getHostname(); }

	@Override
	public String prompt() { return ""; }

	@Override
	public List<String> banner() { return List.of(); }

	@Override
	public ShellResult runCommand(String line) {
		return ShellResult.of(new java.util.ArrayList<>(List.of("The Internet has no console. Use its Config tab.")));
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		dnsRecords.clear();
		input.read("DnsRecords", Codecs.ORDERED_MAP).ifPresent(dnsRecords::putAll);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.store("DnsRecords", Codecs.ORDERED_MAP, dnsRecords);
	}

	public static Map<String, String> builtInRecords() {
		return PublicInternet.builtInRecords();
	}
}
