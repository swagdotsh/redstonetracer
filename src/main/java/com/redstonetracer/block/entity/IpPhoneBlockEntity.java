package com.redstonetracer.block.entity;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.net.NetworkSimulator;
import com.redstonetracer.net.PacketTrace;
import com.redstonetracer.registry.ModBlockEntities;
import com.redstonetracer.service.Telephony;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

public class IpPhoneBlockEntity extends PcBlockEntity {
	public enum CallState { IDLE, CALLING, RINGING, CONNECTED }

	public record CallLogEntry(String kind, String number, long gameTime) {
		static final Codec<CallLogEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("Kind").forGetter(CallLogEntry::kind),
			Codec.STRING.fieldOf("Number").forGetter(CallLogEntry::number),
			Codec.LONG.fieldOf("Time").forGetter(CallLogEntry::gameTime)
		).apply(i, CallLogEntry::new));
	}

	private static final int RETRY_TICKS = 100;
	private static final int RING_TIMEOUT_TICKS = 20 * 30;
	private static final int MAX_LOG = 20;
	private static final int MAX_TRANSCRIPT = 40;

	private String callServer = "";
	private String number = "";
	private @Nullable BlockPos registrar;
	private String registerError = "";

	private CallState callState = CallState.IDLE;
	private String remoteNumber = "";
	private @Nullable BlockPos remote;
	private long stateSince = 0;
	private final List<String> transcript = new ArrayList<>();
	private final List<CallLogEntry> callLog = new ArrayList<>();
	private int tick = 0;
	private boolean autoDhcp = true;

	public IpPhoneBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.IP_PHONE, pos, state, "phone");
	}

	public int voiceVlan() {
		NetworkDeviceBlockEntity peer = activePeer(ETH0);
		Link link = link(ETH0);
		if (peer instanceof SwitchBlockEntity sw && link != null) return sw.getVoiceVlan(link.peerPort());
		return 0;
	}

	@Override
	public int vlanTag(int iface) {
		return voiceVlan();
	}

	@Override
	public int ifaceFor(int port, int tag) {
		return tag == voiceVlan() ? port : -1;
	}

	public String getCallServerSetting() { return callServer; }

	public void setCallServer(String server) {
		callServer = server.strip();
		unregister("");
		setChanged();
	}

	public String effectiveCallServer() {
		return callServer.isEmpty() ? getGateway() : callServer;
	}

	public String getNumber() { return number; }

	public boolean isRegistered() { return !number.isEmpty(); }

	public String getRegisterError() { return registerError; }

	public CallState getCallState() { return callState; }

	public String getRemoteNumber() { return remoteNumber; }

	public List<String> getTranscript() { return transcript; }

	public List<CallLogEntry> getCallLog() { return callLog; }

	public int callSeconds() {
		return level == null || callState != CallState.CONNECTED ? 0 : (int) ((level.getGameTime() - stateSince) / 20);
	}

	private void unregister(String why) {
		if (callState != CallState.IDLE) hangUp();
		number = "";
		registrar = null;
		registerError = why;
	}

	@Override
	public void applyLease(String ip, int prefix, String router, String dns) {
		super.applyLease(ip, prefix, router, dns);
		autoDhcp = true;
		unregister("");
		tick = RETRY_TICKS - 10;
	}

	@Override
	public void setAddress(String ip, int prefix) {
		super.setAddress(ip, prefix);
		autoDhcp = false;
		unregister("");
	}

	@Override
	public void clearAddress() {
		super.clearAddress();
		autoDhcp = false;
		unregister("");
	}

	public @Nullable String register() {
		if (level == null) return "not ready";
		if (!hasAddress()) return fail("no IP address yet (use DHCP or set one in Config)");
		String server = effectiveCallServer();
		if (server.isEmpty() || !Ipv4.isValid(server)) return fail("no call server: set a default gateway or a call server address");
		NetworkSimulator.Connection c = PacketTrace.force(PacketTrace.Protocol.VOIP, () -> NetworkSimulator.connect(this, server));
		if (!c.ok()) return fail("can't reach the call server " + server);
		if (!(c.peer() instanceof RouterBlockEntity router) || !router.getTelephony().listensOn(server)) {
			return fail(server + " isn't a call manager (on the router: telephony-service, ip source-address " + server + " port 2000)");
		}
		Telephony.Registration reg = router.getTelephony().register(getMac(), worldPosition);
		router.telephonyChanged();
		if (reg.number() == null) return fail(reg.error());
		boolean changed = !reg.number().equals(number);
		number = reg.number();
		registrar = router.getBlockPos();
		registerError = "";
		if (changed) sync();
		return null;
	}

	private String fail(@Nullable String why) {
		boolean changed = !number.isEmpty() || !registerError.equals(why);
		number = "";
		registrar = null;
		registerError = why == null ? "" : why;
		if (changed) setChanged();
		return registerError;
	}

	public @Nullable RouterBlockEntity callManager() {
		if (registrar == null || level == null || !level.isLoaded(registrar)) return null;
		if (!(level.getBlockEntity(registrar) instanceof RouterBlockEntity router)) return null;
		Telephony.Ephone e = router.getTelephony().byMac(getMac());
		if (e == null || !router.getTelephony().enabled || !number.equals(router.getTelephony().numberOf(e))) return null;
		return router;
	}

	private @Nullable IpPhoneBlockEntity remotePhone() {
		if (remote == null || level == null || !level.isLoaded(remote)) return null;
		return level.getBlockEntity(remote) instanceof IpPhoneBlockEntity p ? p : null;
	}

	private void setCall(CallState state, String otherNumber, @Nullable BlockPos other) {
		callState = state;
		remoteNumber = otherNumber;
		remote = other;
		stateSince = level == null ? 0 : level.getGameTime();
		if (state == CallState.CALLING || state == CallState.RINGING) transcript.clear();
		sync();
	}

	private void log(String kind, String other) {
		callLog.addFirst(new CallLogEntry(kind, other, level == null ? 0 : level.getGameTime()));
		while (callLog.size() > MAX_LOG) callLog.removeLast();
	}

	public @Nullable String dial(String dialled) {
		String digits = dialled.strip();
		if (!digits.matches("\\d{1,16}")) return "Dial a phone number (digits only).";
		if (callState != CallState.IDLE) return "Hang up first.";
		RouterBlockEntity cm = callManager();
		if (cm == null) {
			String err = register();
			if (err != null) return "Not registered: " + err;
			cm = callManager();
			if (cm == null) return "Not registered with a call manager.";
		}
		if (digits.equals(number)) return "That's this phone's own number.";
		RouterBlockEntity router = cm;
		NetworkSimulator.Connection toCm = PacketTrace.force(PacketTrace.Protocol.VOIP,
			() -> NetworkSimulator.connect(this, router.getTelephony().sourceAddress));
		if (!toCm.ok()) return "Can't reach the call manager.";
		Telephony.Ephone target = router.getTelephony().byNumber(digits);
		if (target == null || level == null || !level.isLoaded(target.pos())
			|| !(level.getBlockEntity(target.pos()) instanceof IpPhoneBlockEntity callee) || !digits.equals(callee.number)) {
			log("out", digits);
			return "Number " + digits + " isn't registered (fast busy).";
		}
		if (callee.callState != CallState.IDLE) {
			log("out", digits);
			return digits + " is busy.";
		}
		NetworkSimulator.Connection toCallee = PacketTrace.force(PacketTrace.Protocol.VOIP,
			() -> NetworkSimulator.connect(router, callee.getIpAddress()));
		if (!toCallee.ok() || !callee.hasAddress()) return "The call manager can't reach " + digits + ".";
		log("out", digits);
		setCall(CallState.CALLING, digits, callee.getBlockPos());
		callee.setCall(CallState.RINGING, number, worldPosition);
		return null;
	}

	public @Nullable String answer() {
		if (callState != CallState.RINGING) return "Nothing is ringing.";
		IpPhoneBlockEntity caller = remotePhone();
		if (caller == null || caller.callState != CallState.CALLING) {
			setCall(CallState.IDLE, "", null);
			return "The caller hung up.";
		}
		NetworkSimulator.Connection rtp = PacketTrace.force(PacketTrace.Protocol.VOIP,
			() -> NetworkSimulator.connect(this, caller.getIpAddress()));
		if (!rtp.ok()) {
			hangUp();
			return "No audio path to " + caller.number + " (the phones need a route to each other).";
		}
		log("in", caller.number);
		setCall(CallState.CONNECTED, caller.number, caller.getBlockPos());
		caller.setCall(CallState.CONNECTED, number, worldPosition);
		return null;
	}

	public void hangUp() {
		IpPhoneBlockEntity other = remotePhone();
		if (callState == CallState.RINGING) log("missed", remoteNumber);
		if (other != null && other.remote != null && other.remote.equals(worldPosition) && other.callState != CallState.IDLE) {
			if (other.callState == CallState.RINGING) other.log("missed", other.remoteNumber);
			other.setCall(CallState.IDLE, "", null);
		}
		setCall(CallState.IDLE, "", null);
	}

	public @Nullable String say(String text) {
		if (callState != CallState.CONNECTED) return "You're not in a call.";
		IpPhoneBlockEntity other = remotePhone();
		if (other == null || other.callState != CallState.CONNECTED) {
			hangUp();
			return "The call dropped.";
		}
		NetworkSimulator.Connection rtp = PacketTrace.force(PacketTrace.Protocol.VOIP,
			() -> NetworkSimulator.connect(this, other.getIpAddress()));
		if (!rtp.ok()) return "(audio lost: no path to " + other.number + ")";
		String line = text.length() > 120 ? text.substring(0, 120) : text;
		addTranscript("You: " + line);
		other.addTranscript(number + ": " + line);
		return null;
	}

	private void addTranscript(String line) {
		transcript.add(line);
		while (transcript.size() > MAX_TRANSCRIPT) transcript.removeFirst();
		setChanged();
	}

	@Override
	public void serverTick(BlockState state) {
		super.serverTick(state);
		if (level == null || isBooting()) return;
		tick++;
		if (tick % RETRY_TICKS == 0) {
			if (autoDhcp && !hasAddress() && isLinkUp(ETH0)) com.redstonetracer.shell.LinuxShell.requestLease(this, new ArrayList<>());
			if (isRegistered() && callManager() == null) unregister("the call manager dropped this phone");
			if (!isRegistered() && hasAddress() && isLinkUp(ETH0)) register();
		}
		if (callState != CallState.IDLE) {
			IpPhoneBlockEntity other = remotePhone();
			if (other == null || other.callState == CallState.IDLE) {
				if (callState == CallState.RINGING) log("missed", remoteNumber);
				setCall(CallState.IDLE, "", null);
			} else if (callState == CallState.RINGING) {
				if (tick % 30 == 0) level.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 0.8F, 1.4F);
				if (level.getGameTime() - stateSince > RING_TIMEOUT_TICKS) hangUp();
			}
		}
	}

	@Override
	public String terminalTitle() {
		return getHostname() + " — IP Phone";
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		callServer = input.getStringOr("CallServer", "");
		autoDhcp = input.getBooleanOr("AutoDhcp", true);
		number = input.getStringOr("Number", "");
		registrar = input.read("Registrar", BlockPos.CODEC).orElse(null);
		callLog.clear();
		input.read("CallLog", CallLogEntry.CODEC.listOf()).ifPresent(callLog::addAll);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putString("CallServer", callServer);
		output.putBoolean("AutoDhcp", autoDhcp);
		output.putString("Number", number);
		if (registrar != null) output.store("Registrar", BlockPos.CODEC, registrar);
		output.store("CallLog", CallLogEntry.CODEC.listOf(), List.copyOf(callLog));
	}
}
