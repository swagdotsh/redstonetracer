package com.redstonetracer.service;

import com.redstonetracer.block.entity.PcBlockEntity;
import com.redstonetracer.block.entity.PrinterBlockEntity;
import com.redstonetracer.net.NetworkSimulator;
import com.redstonetracer.net.PacketTrace;

public final class Printing {
	private Printing() {}

	public record Result(boolean ok, String message, int jobId) {}

	public static Result print(PcBlockEntity from, String printer, String title, String body) {
		String host = printer.strip();
		int colon = host.lastIndexOf(':');
		if (colon > 0) {
			String port = host.substring(colon + 1);
			host = host.substring(0, colon);
			if (!port.equals("9100") && !port.equals("631")) {
				return new Result(false, "Connection refused by " + host + ":" + port + " (printers listen on 9100 or 631).", 0);
			}
		}
		if (host.isEmpty()) return new Result(false, "Which printer? Give its address or name, e.g. lp -h 192.168.1.50 notes.txt", 0);
		NetworkApps.Resolution r = NetworkApps.resolve(from, host);
		if (!r.ok()) return new Result(false, NetworkApps.explain(r, host), 0);
		NetworkSimulator.Connection c = PacketTrace.force(PacketTrace.Protocol.PRINT, () -> NetworkSimulator.connect(from, r.ip()));
		return switch (c.status()) {
			case NO_ROUTE -> new Result(false, "Network is unreachable: no route to " + r.ip() + ".", 0);
			case UNREACHABLE, TIMEOUT -> new Result(false, "Connection to " + r.ip() + " timed out (is the printer on the network?).", 0);
			case OK -> {
				if (!(c.peer() instanceof PrinterBlockEntity p)) {
					yield new Result(false, "Connection refused by " + r.ip() + " (it's not a printer).", 0);
				}
				String who = from.getHostname() + (from.hasAddress() ? " (" + from.getIpAddress() + ")" : "");
				int id = p.print(who, title, body);
				yield new Result(true, "request id is " + p.getHostname() + "-" + id + " (1 file(s))", id);
			}
		};
	}
}
