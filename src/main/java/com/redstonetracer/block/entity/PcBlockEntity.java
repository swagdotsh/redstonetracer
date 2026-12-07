package com.redstonetracer.block.entity;

import com.redstonetracer.net.IpDevice;
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.service.Codecs;
import com.redstonetracer.service.Mail;
import com.redstonetracer.service.MailSettings;
import java.util.ArrayList;
import com.redstonetracer.registry.ModBlockEntities;
import com.redstonetracer.shell.LinuxShell;
import com.redstonetracer.shell.ShellResult;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

public class PcBlockEntity extends NetworkDeviceBlockEntity implements IpDevice {
	public static final int ETH0 = 0;
	public static final int RS232 = 1;

	private String ipAddress = "";
	private int prefixLength = -1;
	private String gateway = "";
	private final Map<String, String> neighbors = new LinkedHashMap<>();

	private boolean dynamic = false;
	private boolean portEnabled = true;
	private String dnsServer = "";

	private final LinkedHashMap<String, String> files = new LinkedHashMap<>();
	private MailSettings mailSettings = MailSettings.EMPTY;
	private final List<Mail> inbox = new ArrayList<>();

	public PcBlockEntity(BlockPos pos, BlockState state) {
		this(ModBlockEntities.PC, pos, state, "pc", 2);
	}

	protected PcBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, String hostnamePrefix) {
		this(type, pos, state, hostnamePrefix, 1);
	}

	protected PcBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, String hostnamePrefix, int ports) {
		super(type, pos, state, ports, hostnamePrefix);
	}

	@Override
	public String portName(int port) {
		return port == RS232 ? "RS232" : "eth0";
	}

	@Override
	public com.redstonetracer.net.Cables.PortKind portKind(int port) {
		return port == RS232 ? com.redstonetracer.net.Cables.PortKind.RS232 : com.redstonetracer.net.Cables.PortKind.ETHERNET;
	}

	public boolean hasAddress() { return !ipAddress.isEmpty() && prefixLength >= 0; }
	public String getIpAddress() { return ipAddress; }
	public int getPrefixLength() { return prefixLength; }
	public String getGateway() { return gateway; }
	public Map<String, String> getNeighbors() { return neighbors; }

	public boolean isOnLink(String ip) {
		return hasAddress() && Ipv4.inSubnet(ip, ipAddress, prefixLength);
	}

	public boolean isDynamic() { return dynamic; }

	@Override
	public boolean isPortEnabled(int port) { return portEnabled; }

	public void setPortEnabled(boolean enabled) {
		portEnabled = enabled;
		if (!enabled) neighbors.clear();
		sync();
	}

	public String getDnsServer() { return dnsServer; }

	public void setDnsServer(String dns) {
		dnsServer = dns;
		setChanged();
	}

	public LinkedHashMap<String, String> getFiles() { return files; }

	public MailSettings getMailSettings() { return mailSettings; }

	public void setMailSettings(MailSettings settings) {
		mailSettings = settings;
		setChanged();
	}

	public List<Mail> getInbox() { return inbox; }

	public void setAddress(String ip, int prefix) {
		ipAddress = ip;
		prefixLength = prefix;
		dynamic = false;
		neighbors.clear();
		sync();
	}

	public void applyLease(String ip, int prefix, String router, String dns) {
		ipAddress = ip;
		prefixLength = prefix;
		gateway = router;
		if (!dns.isEmpty()) dnsServer = dns;
		dynamic = true;
		neighbors.clear();
		sync();
	}

	public void clearAddress() {
		ipAddress = "";
		prefixLength = -1;
		gateway = "";
		dynamic = false;
		neighbors.clear();
		sync();
	}

	public void setGateway(String gateway) {
		this.gateway = gateway;
		sync();
	}

	@Override
	public NetworkDeviceBlockEntity asBlockEntity() { return this; }

	@Override
	public @Nullable String ipOn(int port) { return hasAddress() ? ipAddress : null; }

	@Override
	public int prefixOn(int port) { return prefixLength; }

	@Override
	public String macOn(int port) { return getMac(); }

	@Override
	public boolean ownsIp(String ip) {
		return Ipv4.isLoopback(ip) || (hasAddress() && ipAddress.equals(ip));
	}

	@Override
	public @Nullable Route route(String destination) {
		if (isOnLink(destination)) return new Route(ETH0, destination);
		if (!gateway.isEmpty() && isOnLink(gateway)) return new Route(ETH0, gateway);
		return null;
	}

	@Override
	public boolean forwards() { return false; }

	@Override
	public int initialTtl() { return 64; }

	@Override
	public void learnArp(int port, String ip, String mac) { neighbors.put(ip, mac); }

	@Override
	public @Nullable String arpLookup(String ip) { return neighbors.get(ip); }

	@Override
	protected void onPortDisconnected(int port) {
		neighbors.clear();
	}

	@Override
	public String terminalTitle() {
		return getHostname() + " — Terminal";
	}

	private boolean consoleAttached = false;

	public @Nullable NetworkDeviceBlockEntity consoleDevice() {
		return portCount() > RS232 ? consolePeer(RS232) : null;
	}

	public boolean isConsoleAttached() { return consoleAttached; }

	public void setConsoleAttached(boolean attached) { consoleAttached = attached; }

	private @Nullable BlockPos remoteHost;
	private String remoteIp = "";
	private boolean remoteSsh;
	private com.redstonetracer.service.DeviceSecurity.Stage remoteStage = com.redstonetracer.service.DeviceSecurity.Stage.NONE;
	private String remoteUser = "";
	private int remoteTries;

	public void startRemote(NetworkDeviceBlockEntity target, String ip, boolean ssh, com.redstonetracer.service.DeviceSecurity.Stage stage,
							String user) {
		remoteHost = target.getBlockPos();
		remoteIp = ip;
		remoteSsh = ssh;
		remoteStage = stage;
		remoteUser = user;
		remoteTries = 0;
		if (target instanceof com.redstonetracer.shell.IosCli.Device d) {
			d.setMode(com.redstonetracer.shell.IosCli.Mode.USER);
			if (d.security() != null) d.security().enableTries = 0;
		}
	}

	private @Nullable NetworkDeviceBlockEntity remoteDevice() {
		if (remoteHost == null || level == null || !level.isLoaded(remoteHost)) return null;
		return level.getBlockEntity(remoteHost) instanceof NetworkDeviceBlockEntity d && d instanceof com.redstonetracer.shell.IosCli.Device ? d : null;
	}

	private ShellResult closeRemote(List<String> out) {
		out.add("[Connection to " + remoteIp + " closed by foreign host]");
		remoteHost = null;
		remoteStage = com.redstonetracer.service.DeviceSecurity.Stage.NONE;
		return ShellResult.of(out);
	}

	private ShellResult remoteCommand(String line) {
		List<String> out = new ArrayList<>();
		NetworkDeviceBlockEntity target = remoteDevice();
		if (target == null) return closeRemote(out);
		com.redstonetracer.shell.IosCli.Device device = (com.redstonetracer.shell.IosCli.Device) target;
		com.redstonetracer.service.DeviceSecurity sec = device.security();
		switch (remoteStage) {
			case USERNAME -> {
				remoteUser = line.strip();
				remoteStage = com.redstonetracer.service.DeviceSecurity.Stage.PASSWORD;
				return ShellResult.of(out);
			}
			case PASSWORD -> {
				boolean local = sec == null || sec.vtyLogin == com.redstonetracer.service.DeviceSecurity.Login.LOCAL || remoteSsh;
				boolean ok = sec == null || (local ? sec.checkUser(remoteUser, line) : sec.vtyPassword.equals(line));
				if (ok) {
					remoteStage = com.redstonetracer.service.DeviceSecurity.Stage.NONE;
					out.add("");
					return ShellResult.of(out);
				}
				if (++remoteTries >= 3) {
					out.add(remoteSsh ? "Permission denied, please try again." : "% Bad passwords");
					return closeRemote(out);
				}
				out.add(remoteSsh ? "Permission denied, please try again." : local ? "% Login invalid" : "% Bad password");
				out.add("");
				if (local && !remoteSsh) remoteStage = com.redstonetracer.service.DeviceSecurity.Stage.USERNAME;
				return ShellResult.of(out);
			}
			default -> {}
		}
		String word = line.strip().toLowerCase(java.util.Locale.ROOT);
		boolean exec = device.getMode() == com.redstonetracer.shell.IosCli.Mode.USER || device.getMode() == com.redstonetracer.shell.IosCli.Mode.PRIVILEGED;
		if (exec && (sec == null || sec.enableTries == 0) && (word.equals("exit") || word.equals("logout") || word.equals("quit"))) {
			return closeRemote(out);
		}
		com.redstonetracer.shell.IosCli.REMOTE.set(true);
		try {
			return target.runCommand(line);
		} finally {
			com.redstonetracer.shell.IosCli.REMOTE.set(false);
		}
	}

	@Override
	public String prompt() {
		if (remoteHost != null) {
			NetworkDeviceBlockEntity remote = remoteDevice();
			if (remote == null) return "admin@" + getHostname() + ":~$ ";
			if (remoteStage == com.redstonetracer.service.DeviceSecurity.Stage.USERNAME) return "Username: ";
			if (remoteStage == com.redstonetracer.service.DeviceSecurity.Stage.PASSWORD) {
				return remoteSsh ? remoteUser + "@" + remoteIp + "'s password: " : "Password: ";
			}
			com.redstonetracer.shell.IosCli.REMOTE.set(true);
			try {
				return remote.prompt();
			} finally {
				com.redstonetracer.shell.IosCli.REMOTE.set(false);
			}
		}
		NetworkDeviceBlockEntity target = consoleAttached ? consoleDevice() : null;
		if (target != null) return target.prompt();
		return "admin@" + getHostname() + ":~$ ";
	}

	@Override
	public List<String> banner() {
		return List.of("Redstone Tracer Linux 1.0 (" + getHostname() + ")", "Type 'help' to see available commands.", "");
	}

	@Override
	public ShellResult runCommand(String line) {
		if (remoteHost != null) return remoteCommand(line);
		if (consoleAttached) {
			NetworkDeviceBlockEntity target = consoleDevice();
			if (target == null || line.strip().equals("~.")) {
				consoleAttached = false;
				return ShellResult.of(target == null
					? List.of("[screen is terminating]", "(the console cable was unplugged)")
					: List.of("[screen is terminating]"));
			}
			return target.runCommand(line);
		}
		return LinuxShell.execute(this, line);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		ipAddress = input.getStringOr("IpAddress", "");
		prefixLength = input.getIntOr("PrefixLength", -1);
		gateway = input.getStringOr("Gateway", "");
		dynamic = input.getBooleanOr("Dynamic", false);

		if (prefixLength < 0 && !ipAddress.isEmpty()) {
			prefixLength = Ipv4.prefixOf(input.getStringOr("SubnetMask", ""));
			if (prefixLength < 0) ipAddress = "";
		}
		if (gateway.isEmpty()) gateway = input.getStringOr("DefaultGateway", "");
		dnsServer = input.getStringOr("DnsServer", "");
		portEnabled = input.getBooleanOr("PortEnabled", true);
		files.clear();
		input.read("Files", Codecs.ORDERED_MAP).ifPresent(files::putAll);
		mailSettings = input.read("MailSettings", MailSettings.CODEC).orElse(MailSettings.EMPTY);
		inbox.clear();
		input.read("Inbox", Mail.CODEC.listOf()).ifPresent(inbox::addAll);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putString("IpAddress", ipAddress);
		output.putInt("PrefixLength", prefixLength);
		output.putString("Gateway", gateway);
		output.putBoolean("Dynamic", dynamic);
		output.putString("DnsServer", dnsServer);
		output.putBoolean("PortEnabled", portEnabled);
		output.store("Files", Codecs.ORDERED_MAP, files);
		output.store("MailSettings", MailSettings.CODEC, mailSettings);
		output.store("Inbox", Mail.CODEC.listOf(), List.copyOf(inbox));
	}
}
