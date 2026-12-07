package com.redstonetracer.block.entity;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.registry.ModBlockEntities;
import com.redstonetracer.service.ServerServices;
import com.redstonetracer.service.ServiceHost;
import com.redstonetracer.shell.ServerShell;
import com.redstonetracer.shell.ShellResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

public class ServerBlockEntity extends PcBlockEntity implements ServiceHost {
	@Override
	public int portSpeed(int port) {
		return 1000;
	}

	public record DhcpPool(String network, int prefix, String rangeStart, String rangeEnd, String router, String dns) {
		static final Codec<DhcpPool> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("Network").forGetter(DhcpPool::network),
			Codec.INT.fieldOf("Prefix").forGetter(DhcpPool::prefix),
			Codec.STRING.fieldOf("Start").forGetter(DhcpPool::rangeStart),
			Codec.STRING.fieldOf("End").forGetter(DhcpPool::rangeEnd),
			Codec.STRING.fieldOf("Router").forGetter(DhcpPool::router),
			Codec.STRING.optionalFieldOf("Dns", "").forGetter(DhcpPool::dns)
		).apply(i, DhcpPool::new));

		public boolean covers(String ip) {
			return Ipv4.inSubnet(ip, network, prefix);
		}
	}

	public record Lease(String mac, String ip, String hostname) {
		static final Codec<Lease> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("Mac").forGetter(Lease::mac),
			Codec.STRING.fieldOf("Ip").forGetter(Lease::ip),
			Codec.STRING.fieldOf("Hostname").forGetter(Lease::hostname)
		).apply(i, Lease::new));
	}

	public record Offer(String ip, int prefix, String router, String dns) {}

	private boolean dhcpRunning = false;
	private final List<DhcpPool> pools = new ArrayList<>();
	private final Map<String, Lease> leases = new LinkedHashMap<>();

	private final ServerServices services;

	public ServerBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.SERVER, pos, state, "server");
		services = new ServerServices(getHostname());
	}

	public ServerServices services() { return services; }

	@Override
	public @Nullable ServerServices servicesAt(String ip) { return services; }

	@Override
	public String serviceHostName(String ip) { return getHostname(); }

	@Override
	public void servicesChanged() { setChanged(); }

	public boolean isDhcpRunning() { return dhcpRunning; }

	public void setDhcpRunning(boolean running) {
		dhcpRunning = running;
		sync();
	}

	public List<DhcpPool> getPools() { return pools; }

	public Map<String, Lease> getLeases() { return leases; }

	public void putPool(DhcpPool pool) {
		pools.removeIf(p -> p.network().equals(pool.network()) && p.prefix() == pool.prefix());
		pools.add(pool);
		sync();
	}

	public boolean removePool(String network, int prefix) {
		boolean removed = pools.removeIf(p -> p.network().equals(network) && p.prefix() == prefix);
		if (removed) {
			leases.values().removeIf(l -> Ipv4.inSubnet(l.ip(), network, prefix));
			sync();
		}
		return removed;
	}

	public @Nullable Offer allocate(String clientMac, String clientHostname, @Nullable String relayAddress) {
		if (!dhcpRunning) return null;
		String subnetKey = relayAddress != null ? relayAddress : (hasAddress() ? getIpAddress() : null);
		if (subnetKey == null) return null;
		DhcpPool pool = pools.stream().filter(p -> p.covers(subnetKey)).findFirst().orElse(null);
		if (pool == null) return null;

		Lease existing = leases.get(clientMac);
		if (existing != null && pool.covers(existing.ip())) {
			leases.put(clientMac, new Lease(clientMac, existing.ip(), clientHostname));
			sync();
			return new Offer(existing.ip(), pool.prefix(), pool.router(), pool.dns());
		}

		int start = Ipv4.parse(pool.rangeStart()), end = Ipv4.parse(pool.rangeEnd());
		for (long a = Integer.toUnsignedLong(start); a <= Integer.toUnsignedLong(end); a++) {
			String candidate = Ipv4.format((int) a);
			if (candidate.equals(getIpAddress()) || candidate.equals(pool.router())) continue;
			if (leases.values().stream().anyMatch(l -> l.ip().equals(candidate))) continue;
			leases.put(clientMac, new Lease(clientMac, candidate, clientHostname));
			sync();
			return new Offer(candidate, pool.prefix(), pool.router(), pool.dns());
		}
		return null;
	}

	public void release(String clientMac) {
		if (leases.remove(clientMac) != null) sync();
	}

	@Override
	public String terminalTitle() {
		return getHostname() + " — Server";
	}

	@Override
	public List<String> banner() {
		return List.of("Redstone Tracer Server 1.0 (" + getHostname() + ")",
			"Type 'help' for commands. Services: dhcp, dns, http, mail, ftp (see 'help').", "");
	}

	@Override
	public ShellResult runCommand(String line) {
		return ServerShell.execute(this, line);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		dhcpRunning = input.getBooleanOr("DhcpRunning", false);
		pools.clear();
		input.read("DhcpPools", DhcpPool.CODEC.listOf()).ifPresent(pools::addAll);
		leases.clear();
		input.read("DhcpLeases", Lease.CODEC.listOf()).ifPresent(list -> list.forEach(l -> leases.put(l.mac(), l)));
		services.load(input, getHostname());
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putBoolean("DhcpRunning", dhcpRunning);
		output.store("DhcpPools", DhcpPool.CODEC.listOf(), List.copyOf(pools));
		output.store("DhcpLeases", Lease.CODEC.listOf(), List.copyOf(leases.values()));
		services.save(output);
	}
}
