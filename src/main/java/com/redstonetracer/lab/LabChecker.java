package com.redstonetracer.lab;

import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import com.redstonetracer.block.entity.PcBlockEntity;
import com.redstonetracer.block.entity.RouterBlockEntity;
import com.redstonetracer.block.entity.SwitchBlockEntity;
import com.redstonetracer.net.IpDevice;
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.net.NetworkSimulator;
import com.redstonetracer.service.NetworkApps;
import com.redstonetracer.shell.IosCli;
import com.redstonetracer.shell.RouterCli;
import com.redstonetracer.shell.ShellResult;
import com.redstonetracer.shell.SwitchCli;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

public final class LabChecker {
	private LabChecker() {}

	public static final int RADIUS = 64;

	public record Result(boolean pass, String detail) {
		static Result ok(String detail) { return new Result(true, detail); }

		static Result fail(String detail) { return new Result(false, detail); }
	}

	public static @Nullable NetworkDeviceBlockEntity find(Level level, BlockPos center, String hostname) {
		String want = hostname.strip().toLowerCase(Locale.ROOT);
		if (want.isEmpty()) return null;
		NetworkDeviceBlockEntity best = null;
		double bestDist = Double.MAX_VALUE;
		int cx = center.getX() >> 4, cz = center.getZ() >> 4, r = RADIUS >> 4;
		for (int x = cx - r; x <= cx + r; x++) {
			for (int z = cz - r; z <= cz + r; z++) {
				if (!level.hasChunk(x, z)) continue;
				for (Map.Entry<BlockPos, BlockEntity> e : level.getChunk(x, z).getBlockEntities().entrySet()) {
					if (!(e.getValue() instanceof NetworkDeviceBlockEntity d) || d.isRemoved()) continue;
					if (!d.getHostname().toLowerCase(Locale.ROOT).equals(want)) continue;
					double dist = e.getKey().distSqr(center);
					if (dist <= (double) RADIUS * RADIUS && dist < bestDist) {
						best = d;
						bestDist = dist;
					}
				}
			}
		}
		return best;
	}

	private static @Nullable String firstIp(NetworkDeviceBlockEntity d) {
		if (d instanceof RouterBlockEntity r) {
			for (int i = 0; i < r.ifaceCount(); i++) if (r.ipOn(i) != null) return r.ipOn(i);
			return null;
		}
		return d instanceof IpDevice ip ? ip.ipOn(0) : null;
	}

	public static Result check(Level level, BlockPos board, LabGoal goal) {
		NetworkDeviceBlockEntity device = find(level, board, goal.device());
		if (device == null) return Result.fail("No device named " + goal.device() + " near the board");
		if (device.isBooting()) return Result.fail(goal.device() + " is still booting");
		return switch (goal.type()) {
			case PING -> ping(level, board, device, goal, true);
			case NO_PING -> ping(level, board, device, goal, false);
			case WEB -> web(device, goal);
			case DNS -> dns(device, goal);
			case DHCP -> dhcp(device, goal);
			case OUTPUT -> output(device, goal);
			case ROUTE -> route(device, goal);
			case INTERFACE_UP -> interfaceUp(device, goal);
			case VLAN -> vlan(device, goal);
			case CONFIG -> config(device, goal);
			case STP_ROOT -> stpRoot(device, goal);
		};
	}

	private static Result ping(Level level, BlockPos board, NetworkDeviceBlockEntity device, LabGoal goal, boolean wantReply) {
		if (!(device instanceof IpDevice src)) return Result.fail(goal.device() + " can't send pings");
		String target = goal.target().strip();
		String ip = null;
		if (Ipv4.isValid(target)) {
			ip = target;
		} else {
			NetworkDeviceBlockEntity named = find(level, board, target);
			if (named != null) ip = firstIp(named);
			if (ip == null && device instanceof PcBlockEntity pc) {
				NetworkApps.Resolution r = NetworkApps.resolve(pc, target);
				if (r.ok()) ip = r.ip();
				else if (wantReply) return Result.fail(NetworkApps.explain(r, target));
			}
			if (ip == null) return wantReply ? Result.fail("Can't find an address for " + target) : Result.ok("No address for " + target);
		}
		NetworkSimulator.Echo echo = NetworkSimulator.echo(src, ip);
		String what = switch (echo.status()) {
			case REPLY -> "Reply from " + ip;
			case TIMEOUT -> "Request timed out";
			case HOST_UNREACHABLE -> "Destination host unreachable" + (echo.from() == null ? "" : " (from " + echo.from() + ")");
			case NET_UNREACHABLE -> "Destination net unreachable" + (echo.from() == null ? "" : " (from " + echo.from() + ")");
			case TTL_EXCEEDED -> "TTL expired in transit";
			case NO_ROUTE -> goal.device() + " has no route (address or gateway missing?)";
		};
		boolean replied = echo.status() == NetworkSimulator.EchoStatus.REPLY;
		return new Result(replied == wantReply, what);
	}

	private static final Pattern H2 = Pattern.compile("<h2>(.*?)</h2>", Pattern.DOTALL);
	private static final Pattern P = Pattern.compile("<p>(.*?)</p>", Pattern.DOTALL);

	private static Result web(NetworkDeviceBlockEntity device, LabGoal goal) {
		if (!(device instanceof PcBlockEntity pc)) return Result.fail(goal.device() + " has no web browser");
		NetworkApps.WebPage page = NetworkApps.httpGet(pc, goal.target());
		if (page.ok()) return Result.ok("Page loaded");
		Matcher h = H2.matcher(page.html()), p = P.matcher(page.html());
		String title = h.find() ? h.group(1) : "Page didn't load";
		String body = p.find() ? ": " + p.group(1).replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&") : "";
		return Result.fail(title + body);
	}

	private static Result dns(NetworkDeviceBlockEntity device, LabGoal goal) {
		if (!(device instanceof PcBlockEntity pc)) return Result.fail(goal.device() + " can't look up names");
		NetworkApps.Resolution r = NetworkApps.resolve(pc, goal.target());
		return new Result(r.ok(), NetworkApps.explain(r, goal.target()));
	}

	private static Result dhcp(NetworkDeviceBlockEntity device, LabGoal goal) {
		if (!(device instanceof PcBlockEntity pc)) return Result.fail(goal.device() + " isn't a PC or laptop");
		if (!pc.isDynamic()) return Result.fail(goal.device() + " uses a static address");
		if (!pc.hasAddress()) return Result.fail(goal.device() + " is waiting for a DHCP lease");
		return Result.ok("Leased " + pc.getIpAddress() + "/" + pc.getPrefixLength());
	}

	private static String squash(String s) {
		return s.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
	}

	private static Result output(NetworkDeviceBlockEntity device, LabGoal goal) {
		String command = goal.target().strip();
		if (!command.toLowerCase(Locale.ROOT).startsWith("sh")) return Result.fail("Only show commands can be checked");
		ShellResult result;
		if (device instanceof RouterBlockEntity r) result = asPrivileged(r, () -> RouterCli.execute(r, command));
		else if (device instanceof SwitchBlockEntity s) result = asPrivileged(s, () -> SwitchCli.execute(s, command));
		else return Result.fail(goal.device() + " isn't a router or switch");
		String text = squash(String.join("\n", result.lines()));
		if (text.contains("% invalid input") || text.contains("% incomplete") || text.contains("% ambiguous")) {
			return Result.fail("'" + command + "' isn't a valid command");
		}
		boolean found = text.contains(squash(goal.expect()));
		return new Result(found, found ? "Found \"" + goal.expect() + "\"" : "\"" + goal.expect() + "\" isn't in the output");
	}

	private static Result route(NetworkDeviceBlockEntity device, LabGoal goal) {
		if (!(device instanceof IpDevice ip)) return Result.fail(goal.device() + " doesn't route packets");
		String dst = goal.target().strip();
		IpDevice.Route r = ip.route(dst);
		if (r == null) return Result.fail(NetworkSimulator.noRoute(ip, dst));
		String via = r.nextHop().equals(dst) ? "directly connected" : "via " + r.nextHop();
		return Result.ok("Out " + ip.ifaceLabel(r.port()) + ", " + via);
	}

	private static Result interfaceUp(NetworkDeviceBlockEntity device, LabGoal goal) {
		String name = goal.target().strip();
		int port;
		String down = null;
		if (device instanceof RouterBlockEntity r) {
			int index = r.parseInterface(name);
			if (index < 0) return Result.fail(goal.device() + " has no interface " + name);
			port = r.physicalPort(index);
			if (r.iface(index).shutdown) down = r.fullIfaceName(index) + " is shut down (no shutdown to enable it)";
		} else if (device instanceof SwitchBlockEntity s) {
			port = s.parseInterface(name);
			if (port < 0) return Result.fail(goal.device() + " has no interface " + name);
		} else {
			return Result.fail(goal.device() + " isn't a router or switch");
		}
		if (down == null && !device.isLinkUp(port)) {
			down = NetworkSimulator.linkProblem(device, port);
			if (down == null) down = device.portName(port) + (device.link(port) == null ? " has no cable plugged in" : " is down");
		}
		return down == null ? Result.ok(device.portName(port) + " is up") : Result.fail(down);
	}

	private static Result vlan(NetworkDeviceBlockEntity device, LabGoal goal) {
		if (!(device instanceof SwitchBlockEntity s)) return Result.fail(goal.device() + " isn't a switch");
		int id = goal.vlanId();
		String name = s.getVlans().get(id);
		if (name == null) return Result.fail(goal.device() + " has no VLAN " + id);
		if (!goal.expect().isBlank() && !name.equalsIgnoreCase(goal.expect().strip())) {
			return Result.fail("VLAN " + id + " is named " + name + ", not " + goal.expect().strip());
		}
		return Result.ok("VLAN " + id + " (" + name + ") exists");
	}

	private static Result config(NetworkDeviceBlockEntity device, LabGoal goal) {
		ShellResult result;
		if (device instanceof RouterBlockEntity r) result = asPrivileged(r, () -> RouterCli.execute(r, "show running-config"));
		else if (device instanceof SwitchBlockEntity s) result = asPrivileged(s, () -> SwitchCli.execute(s, "show running-config"));
		else return Result.fail(goal.device() + " isn't a router or switch");
		String want = squash(goal.target());
		for (String line : result.lines()) {
			if (squash(line).equals(want)) return Result.ok("Found \"" + goal.target().strip() + "\"");
		}
		return Result.fail("\"" + goal.target().strip() + "\" isn't in the running config");
	}

	private static Result stpRoot(NetworkDeviceBlockEntity device, LabGoal goal) {
		if (!(device instanceof SwitchBlockEntity s)) return Result.fail(goal.device() + " isn't a switch");
		int vlan = goal.stpVlan();
		if (!s.getVlans().containsKey(vlan)) return Result.fail(goal.device() + " has no VLAN " + vlan);
		if (!s.stpEnabled(vlan)) return Result.fail("Spanning tree is off for VLAN " + vlan + " on " + goal.device());
		com.redstonetracer.net.SpanningTree<SwitchBlockEntity> tree = com.redstonetracer.net.Stp.tree(s, vlan);
		if (tree.isRoot(s)) return Result.ok(goal.device() + " is the root (priority " + s.bridgeId(vlan).priority() + ")");
		SwitchBlockEntity root = tree.root(s);
		return Result.fail("The root is " + (root == null ? "another switch" : root.getHostname() + " (priority " + root.bridgeId(vlan).priority() + ")")
			+ ", not " + goal.device() + " (priority " + s.bridgeId(vlan).priority() + ")");
	}

	private static ShellResult asPrivileged(IosCli.Device d, java.util.function.Supplier<ShellResult> run) {
		IosCli.Mode before = d.getMode();
		d.setMode(IosCli.Mode.PRIVILEGED);
		try {
			return run.get();
		} finally {
			d.setMode(before);
		}
	}
}
