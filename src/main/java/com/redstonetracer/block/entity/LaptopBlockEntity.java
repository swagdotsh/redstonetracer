package com.redstonetracer.block.entity;

import com.redstonetracer.registry.ModBlockEntities;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

public class LaptopBlockEntity extends PcBlockEntity {
	public record ScanResult(String ssid, boolean secured, int signal, BlockPos pos) {}

	private String ssid = "";
	private String wifiPassword = "";
	private @Nullable BlockPos accessPoint;

	public LaptopBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.LAPTOP, pos, state, "laptop", 2);
	}

	@Override
	public int portSpeed(int port) {
		return 300;
	}

	@Override
	public String portName(int port) {
		return port == ETH0 ? "wlan0" : super.portName(port);
	}

	@Override
	public com.redstonetracer.net.Cables.PortKind portKind(int port) {
		return port == ETH0 ? com.redstonetracer.net.Cables.PortKind.RADIO : super.portKind(port);
	}

	@Override
	public boolean acceptsCable(int port) {
		return port != ETH0;
	}

	public String getSsid() { return ssid; }

	public @Nullable AccessPointBlockEntity associatedAccessPoint() {
		if (accessPoint == null || level == null || !level.isLoaded(accessPoint)) return null;
		if (!(level.getBlockEntity(accessPoint) instanceof AccessPointBlockEntity ap)) return null;
		if (!ap.isRadioEnabled() || !ap.getSsid().equals(ssid) || !ap.getPassword().equals(wifiPassword)) return null;
		if (!ap.inRange(worldPosition) || ap.isBooting()) return null;
		return ap;
	}

	public boolean isJoined() {
		return accessPoint != null;
	}

	@Override
	public @Nullable NetworkDeviceBlockEntity peerDevice(int port) {
		return port == ETH0 ? associatedAccessPoint() : super.peerDevice(port);
	}

	@Override
	public @Nullable NetworkDeviceBlockEntity activePeer(int port) {
		if (port != ETH0) return super.activePeer(port);
		return isPortEnabled(port) ? associatedAccessPoint() : null;
	}

	@Override
	public List<Neighbor> neighbors(int port) {
		if (port != ETH0) return List.of();
		NetworkDeviceBlockEntity ap = activePeer(port);
		return ap == null ? List.of() : List.of(new Neighbor(ap, AccessPointBlockEntity.RADIO));
	}

	public int signalTo(AccessPointBlockEntity ap) {
		double d = Math.sqrt(worldPosition.distSqr(ap.getBlockPos()));
		return (int) Math.max(1, Math.round(100 - d / AccessPointBlockEntity.RANGE * 90));
	}

	public List<ScanResult> scan() {
		List<ScanResult> found = new ArrayList<>();
		if (level == null) return found;
		int r = AccessPointBlockEntity.RANGE;
		for (int cx = (worldPosition.getX() - r) >> 4; cx <= (worldPosition.getX() + r) >> 4; cx++) {
			for (int cz = (worldPosition.getZ() - r) >> 4; cz <= (worldPosition.getZ() + r) >> 4; cz++) {
				if (!level.hasChunk(cx, cz)) continue;
				for (BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values()) {
					if (be instanceof AccessPointBlockEntity ap && ap.isRadioEnabled() && !ap.isBooting() && ap.inRange(worldPosition)) {
						found.add(new ScanResult(ap.getSsid(), ap.isSecured(), signalTo(ap), ap.getBlockPos()));
					}
				}
			}
		}
		found.sort(Comparator.comparingInt(ScanResult::signal).reversed());
		return found;
	}

	public @Nullable String joinNetwork(String ssid, String password) {
		if (level == null) return "No radio.";
		for (ScanResult result : scan()) {
			if (!result.ssid().equals(ssid)) continue;
			if (!(level.getBlockEntity(result.pos()) instanceof AccessPointBlockEntity ap)) continue;
			if (!ap.getPassword().equals(password)) {
				return ap.isSecured() ? "Wrong password for '" + ssid + "'." : "'" + ssid + "' is an open network: leave the password empty.";
			}
			leaveNetwork();
			this.ssid = ssid;
			this.wifiPassword = password;
			this.accessPoint = ap.getBlockPos();
			ap.addClient(worldPosition);
			getNeighbors().clear();
			sync();
			return null;
		}
		return "No network called '" + ssid + "' in range.";
	}

	public void leaveNetwork() {
		if (accessPoint != null && level != null && level.getBlockEntity(accessPoint) instanceof AccessPointBlockEntity ap) {
			ap.removeClient(worldPosition);
		}
		accessPoint = null;
		ssid = "";
		wifiPassword = "";
		getNeighbors().clear();
		sync();
	}

	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		if (level != null && !level.isClientSide() && accessPoint != null
			&& level.getBlockEntity(accessPoint) instanceof AccessPointBlockEntity ap) {
			ap.removeClient(worldPosition);
		}
		super.preRemoveSideEffects(pos, state);
	}

	@Override
	public List<String> banner() {
		return List.of("Redstone Tracer Linux 1.0 (" + getHostname() + ", wireless)",
			"Type 'help' to see available commands. Join Wi-Fi with: nmcli dev wifi list", "");
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		ssid = input.getStringOr("Ssid", "");
		wifiPassword = input.getStringOr("WifiPassword", "");
		accessPoint = input.read("AccessPoint", BlockPos.CODEC).orElse(null);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putString("Ssid", ssid);
		output.putString("WifiPassword", wifiPassword);
		if (accessPoint != null) output.store("AccessPoint", BlockPos.CODEC, accessPoint);
	}
}
