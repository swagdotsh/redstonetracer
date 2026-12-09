package com.redstonetracer.sim;

import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import com.redstonetracer.block.entity.PcBlockEntity;
import com.redstonetracer.block.entity.RouterBlockEntity;
import com.redstonetracer.block.entity.SwitchBlockEntity;
import com.redstonetracer.net.Cables.CableType;
import com.redstonetracer.net.DynamicRouting;
import com.redstonetracer.net.NetworkSimulator;
import com.redstonetracer.registry.ModBlocks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

final class TestWorld {
	static {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private final Map<BlockPos, NetworkDeviceBlockEntity> devices = new HashMap<>();
	private int next;

	private BlockPos nextPos() {
		return new BlockPos(next++ * 2, 64, 0);
	}

	private <T extends NetworkDeviceBlockEntity> T add(T device) {
		devices.put(device.getBlockPos(), device);
		return device;
	}

	PcBlockEntity pc(String ip, int prefix, String gateway) {
		PcBlockEntity pc = add(new PcBlockEntity(nextPos(), ModBlocks.PC.defaultBlockState()) {
			@Override
			protected @Nullable BlockEntity blockEntityAt(BlockPos pos) { return devices.get(pos); }
		});
		pc.setAddress(ip, prefix);
		if (!gateway.isEmpty()) pc.setGateway(gateway);
		return pc;
	}

	SwitchBlockEntity sw(String name) {
		SwitchBlockEntity sw = add(new SwitchBlockEntity(nextPos(), ModBlocks.SWITCH.defaultBlockState()) {
			@Override
			protected @Nullable BlockEntity blockEntityAt(BlockPos pos) { return devices.get(pos); }
		});
		sw.setHostname(name);
		return sw;
	}

	RouterBlockEntity router(String name) {
		RouterBlockEntity r = add(new RouterBlockEntity(nextPos(), ModBlocks.ROUTER.defaultBlockState()) {
			@Override
			protected @Nullable BlockEntity blockEntityAt(BlockPos pos) { return devices.get(pos); }
		});
		r.setHostname(name);
		return r;
	}

	void cable(NetworkDeviceBlockEntity a, int aPort, NetworkDeviceBlockEntity b, int bPort, CableType type) {
		a.connect(aPort, b.getBlockPos(), bPort, type);
		b.connect(bPort, a.getBlockPos(), aPort, type);
		DynamicRouting.invalidate();
	}

	void unplug(NetworkDeviceBlockEntity a, int aPort) {
		NetworkDeviceBlockEntity.Link link = a.link(aPort);
		if (link != null) devices.get(link.peer()).disconnect(link.peerPort());
		a.disconnect(aPort);
		DynamicRouting.invalidate();
	}

	void boot() {
		for (int i = 0; i <= NetworkDeviceBlockEntity.BOOT_TICKS; i++) {
			for (NetworkDeviceBlockEntity d : devices.values()) d.serverTick(d.getBlockState());
		}
	}

	static List<String> cli(NetworkDeviceBlockEntity device, String... lines) {
		List<String> out = new ArrayList<>();
		for (String line : lines) {
			if (device instanceof SwitchBlockEntity sw) out.addAll(sw.runCommand(line).lines());
			else if (device instanceof RouterBlockEntity r) out.addAll(r.runCommand(line).lines());
		}
		DynamicRouting.invalidate();
		return out;
	}

	static NetworkSimulator.Echo ping(PcBlockEntity from, String ip) {
		DynamicRouting.invalidate();
		return NetworkSimulator.echo(from, ip);
	}
}
