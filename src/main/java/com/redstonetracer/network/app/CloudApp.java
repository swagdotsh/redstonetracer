package com.redstonetracer.network.app;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.redstonetracer.block.entity.CloudBlockEntity;
import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.service.NetworkApps;
import static com.redstonetracer.network.app.Args.*;

final class CloudApp {
	private CloudApp() {}

	static boolean handle(CloudBlockEntity cloud, String action, JsonObject a, Reply r) {
		switch (action) {
			case "cloud.dns.add" -> {
				String name = NetworkApps.normalizeName(str(a, "name")), ip = str(a, "ip");
				if (!name.matches("[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+") || !Ipv4.isValid(ip)) {
					r.fail("Enter a name like www.myoffice.com and a public IP address.");
					return true;
				}
				if (Ipv4.isPrivate(ip)) {
					r.fail(ip + " is a private address: nobody on the Internet could reach it. Use the public address from your router's static NAT.");
					return true;
				}
				cloud.putDnsRecord(name, ip);
				r.done(name + " -> " + ip + " added to the public DNS.");
			}
			case "cloud.dns.del" -> cloud.removeDnsRecord(str(a, "name"));
			default -> { return false; }
		}
		return true;
	}

	static void state(CloudBlockEntity cloud, JsonObject s) {
		JsonArray ports = new JsonArray();
		for (int port = 0; port < CloudBlockEntity.PORTS; port++) {
			JsonObject o = new JsonObject();
			o.addProperty("port", port);
			o.addProperty("gateway", CloudBlockEntity.gatewayOn(port));
			o.addProperty("customer", CloudBlockEntity.customerAddressOn(port));
			o.addProperty("cable", cloud.link(port) != null);
			o.addProperty("link", cloud.isLinkUp(port));
			NetworkDeviceBlockEntity peer = cloud.peerDevice(port);
			o.addProperty("peer", peer == null ? "" : peer.getHostname() + " " + peer.portName(cloud.link(port).peerPort()));
			ports.add(o);
		}
		s.add("cloudPorts", ports);
		s.add("builtIn", map(CloudBlockEntity.builtInRecords()));
		s.add("records", map(cloud.getDnsRecords()));
	}
}
