package com.redstonetracer.block.entity;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.redstonetracer.block.DeviceBlock;
import com.redstonetracer.block.DeviceStatus;
import com.redstonetracer.net.Cables;
import com.redstonetracer.net.Cables.CableType;
import com.redstonetracer.net.Cables.PortKind;
import com.redstonetracer.net.Mac;
import com.redstonetracer.registry.ModItems;
import com.redstonetracer.shell.ShellResult;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

public abstract class NetworkDeviceBlockEntity extends BlockEntity {
	public static final int MAX_CABLE_LENGTH = 24;
	public static final int BOOT_TICKS = 60;

	public record Link(BlockPos peer, int peerPort, @Nullable CableType cable) {}

	private record SavedLink(int port, BlockPos peer, int peerPort, String cable) {
		static final Codec<SavedLink> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("Port").forGetter(SavedLink::port),
			BlockPos.CODEC.fieldOf("Peer").forGetter(SavedLink::peer),
			Codec.INT.fieldOf("PeerPort").forGetter(SavedLink::peerPort),
			Codec.STRING.optionalFieldOf("Cable", "").forGetter(SavedLink::cable)
		).apply(i, SavedLink::new));
	}

	private final Link[] links;
	private final String hostnamePrefix;
	private String mac = Mac.random();
	private String hostname;
	private int uptimeTicks = 0;

	protected NetworkDeviceBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, int portCount, String hostnamePrefix) {
		super(type, pos, state);
		this.links = new Link[portCount];
		this.hostnamePrefix = hostnamePrefix;
		this.hostname = defaultHostname();
	}

	private String defaultHostname() {
		return hostnamePrefix + "-" + mac.substring(8);
	}

	private final com.redstonetracer.service.Ownership ownership = new com.redstonetracer.service.Ownership();

	public com.redstonetracer.service.Ownership ownership() { return ownership; }

	public String getHostname() { return hostname; }

	public void setHostname(String hostname) {
		this.hostname = hostname;
		sync();
	}

	public String getMac() { return mac; }

	public int portCount() { return links.length; }

	public abstract String portName(int port);

	public int portIndex(String name) {
		for (int i = 0; i < links.length; i++) {
			if (portName(i).equalsIgnoreCase(name)) return i;
		}
		return -1;
	}

	public @Nullable Link link(int port) { return links[port]; }

	public int freePort() {
		for (int i = 0; i < links.length; i++) {
			if (links[i] == null && acceptsCable(i) && portKind(i) == PortKind.ETHERNET) return i;
		}
		return -1;
	}

	public int freePort(CableType cable) {
		for (int i = 0; i < links.length; i++) {
			if (links[i] == null && Cables.takesCable(this, i) && Cables.fitProblem(this, i, cable) == null) return i;
		}
		return -1;
	}

	public PortKind portKind(int port) {
		return PortKind.ETHERNET;
	}

	public boolean isEthernet(int port) {
		return portKind(port) == PortKind.ETHERNET;
	}

	public boolean fiberCapable(int port) {
		return false;
	}

	public boolean isMdix() {
		return false;
	}

	public String portDescription(int port) {
		return switch (portKind(port)) {
			case CONSOLE -> "Console";
			case RS232 -> "RS-232 serial";
			case RADIO -> "Wireless";
			case SERIAL -> "Serial";
			case ETHERNET -> (portSpeed(port) >= 1000 ? "Gigabit" : "FastEthernet") + (fiberCapable(port) ? " (copper/fiber)" : "")
				+ ", " + speedText(portSpeed(port));
		};
	}

	public int freePortFor(NetworkDeviceBlockEntity other, CableType cable) {
		return freePort(cable);
	}

	public int portSpeed(int port) {
		return 100;
	}

	public int linkSpeed(int port) {
		NetworkDeviceBlockEntity peer = activePeer(port);
		if (peer == null) return 0;
		Link link = links[port];
		int far = link != null && link.peerPort() < peer.portCount() ? peer.portSpeed(link.peerPort()) : portSpeed(port);
		return Math.min(portSpeed(port), far);
	}

	public static String speedText(int mbps) {
		if (mbps <= 0) return "down";
		return mbps >= 1000 ? (mbps / 1000) + " Gb/s" : mbps + " Mb/s";
	}

	public boolean acceptsCable(int port) {
		return true;
	}

	public record Neighbor(NetworkDeviceBlockEntity device, int port) {}

	public List<Neighbor> neighbors(int port) {
		NetworkDeviceBlockEntity peer = activePeer(port);
		return peer == null ? List.of() : List.of(new Neighbor(peer, links[port].peerPort()));
	}

	protected void moveLink(int from, int to) {
		links[to] = links[from];
		links[from] = null;
	}

	public int clockRate(int port) {
		return 0;
	}

	public String serialEncapsulation(int port) {
		return "hdlc";
	}

	public void connect(int port, BlockPos peer, int peerPort, @Nullable CableType cable) {
		links[port] = new Link(peer, peerPort, cable);
		sync();
	}

	public void disconnect(int port) {
		if (links[port] == null) return;
		links[port] = null;
		onPortDisconnected(port);
		sync();
	}

	protected void onPortDisconnected(int port) {}

	protected @Nullable BlockEntity blockEntityAt(BlockPos pos) {
		return level == null || !level.isLoaded(pos) ? null : level.getBlockEntity(pos);
	}

	public @Nullable NetworkDeviceBlockEntity peerDevice(int port) {
		Link link = links[port];
		if (link == null || !(blockEntityAt(link.peer()) instanceof NetworkDeviceBlockEntity peer)) return null;
		if (link.peerPort() >= peer.portCount()) return null;
		Link back = peer.link(link.peerPort());
		if (back == null || !back.peer().equals(worldPosition) || back.peerPort() != port) return null;
		return peer;
	}

	public boolean isPortEnabled(int port) {
		return true;
	}

	public @Nullable String portDownReason(int port) {
		return isPortEnabled(port) ? null : "is shut down";
	}

	public @Nullable NetworkDeviceBlockEntity activePeer(int port) {
		NetworkDeviceBlockEntity peer = physicalPeer(port);
		if (peer == null || cableProblem(port) != null) return null;
		return peer;
	}

	public @Nullable NetworkDeviceBlockEntity physicalPeer(int port) {
		PortKind kind = portKind(port);
		if (kind != PortKind.ETHERNET && kind != PortKind.SERIAL) return null;
		NetworkDeviceBlockEntity peer = peerDevice(port);
		if (peer == null) return null;
		Link link = links[port];
		if (peer.portKind(link.peerPort()) != kind) return null;
		if (!isPortEnabled(port) || !peer.isPortEnabled(link.peerPort())) return null;
		return peer;
	}

	public @Nullable String cableProblem(int port) {
		NetworkDeviceBlockEntity peer = peerDevice(port);
		Link link = links[port];
		if (peer == null || link == null) return null;
		if (portKind(port) == PortKind.SERIAL) return Cables.serialProblem(this, port, peer, link.peerPort());
		return Cables.linkProblem(this, peer, link.cable());
	}

	public @Nullable NetworkDeviceBlockEntity consolePeer(int port) {
		PortKind kind = portKind(port);
		if (kind != PortKind.CONSOLE && kind != PortKind.RS232) return null;
		NetworkDeviceBlockEntity peer = peerDevice(port);
		if (peer == null) return null;
		PortKind far = peer.portKind(links[port].peerPort());
		return far == PortKind.CONSOLE || far == PortKind.RS232 ? peer : null;
	}

	public boolean isLinkUp(int port) {
		return activePeer(port) != null;
	}

	public List<ItemStack> unplugAll() {
		List<ItemStack> cables = new ArrayList<>();
		for (int port = 0; port < links.length; port++) {
			Link link = links[port];
			if (link == null) continue;
			NetworkDeviceBlockEntity peer = peerDevice(port);
			if (peer != null) peer.disconnect(link.peerPort());
			disconnect(port);
			cables.add(new ItemStack(ModItems.cableItem(link.cable())));
		}
		return cables;
	}

	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		super.preRemoveSideEffects(pos, state);
		if (level != null && !level.isClientSide()) {
			for (ItemStack cable : unplugAll()) Block.popResource(level, pos, cable);
		}
	}

	private final com.redstonetracer.service.UndoHistory history = new com.redstonetracer.service.UndoHistory();

	public com.redstonetracer.service.UndoHistory history() { return history; }

	public void restored() {
		sync();
	}

	private final com.redstonetracer.service.DeviceLog log = new com.redstonetracer.service.DeviceLog();

	public com.redstonetracer.service.DeviceLog log() { return log; }

	public void log(String message) {
		log.add(uptimeTicks / 20, message);
	}

	public void reboot() {
		log.clear();
		uptimeTicks = 0;
		setChanged();
	}

	public boolean isBooting() {
		return uptimeTicks < BOOT_TICKS;
	}

	protected boolean isOnline() {
		for (int port = 0; port < links.length; port++) {
			if (isLinkUp(port)) return true;
		}
		return false;
	}

	public void serverTick(BlockState state) {
		uptimeTicks++;
		if (level == null || uptimeTicks % 10 != 0 && uptimeTicks != 1) return;
		DeviceStatus status = isBooting() ? DeviceStatus.BOOTING : isOnline() ? DeviceStatus.ONLINE : DeviceStatus.OFFLINE;
		if (state.hasProperty(DeviceBlock.STATUS) && state.getValue(DeviceBlock.STATUS) != status) {
			level.setBlock(worldPosition, state.setValue(DeviceBlock.STATUS, status), Block.UPDATE_CLIENTS);
		}
	}

	public abstract String terminalTitle();

	public abstract String prompt();

	public abstract List<String> banner();

	public void onTerminalOpened() {}

	public abstract ShellResult runCommand(String line);

	protected void sync() {
		setChanged();
		Level level = this.level;
		if (level != null && !level.isClientSide()) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		mac = input.getStringOr("Mac", mac);
		hostname = input.getStringOr("Hostname", defaultHostname());
		ownership.load(input);
		java.util.Arrays.fill(links, null);
		input.read("Links", SavedLink.CODEC.listOf()).ifPresent(saved -> {
			for (SavedLink s : saved) {
				if (s.port() >= 0 && s.port() < links.length) links[s.port()] = new Link(s.peer(), s.peerPort(), CableType.byId(s.cable()));
			}
		});
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putString("Mac", mac);
		output.putString("Hostname", hostname);
		ownership.save(output);
		List<SavedLink> saved = new ArrayList<>();
		for (int i = 0; i < links.length; i++) {
			if (links[i] != null) {
				CableType cable = links[i].cable();
				saved.add(new SavedLink(i, links[i].peer(), links[i].peerPort(), cable == null ? "" : cable.id()));
			}
		}
		output.store("Links", SavedLink.CODEC.listOf(), saved);
	}

	@Override
	public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		CompoundTag tag = saveCustomOnly(registries);
		for (String key : java.util.List.copyOf(tag.keySet())) {
			if (!syncsToClient(key)) tag.remove(key);
		}
		return tag;
	}

	protected boolean syncsToClient(String key) {
		return key.equals("Links") || key.equals("Mac") || key.equals("Hostname");
	}
}
