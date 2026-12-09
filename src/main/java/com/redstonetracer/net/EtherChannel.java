package com.redstonetracer.net;

import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import com.redstonetracer.block.entity.SwitchBlockEntity;
import java.util.Locale;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public final class EtherChannel {
	private EtherChannel() {}

	public static final int MAX_GROUP = 6;

	public enum Mode {
		ON("on", "-"), ACTIVE("active", "LACP"), PASSIVE("passive", "LACP"), DESIRABLE("desirable", "PAgP"), AUTO("auto", "PAgP");

		public final String word;
		public final String protocol;

		Mode(String word, String protocol) {
			this.word = word;
			this.protocol = protocol;
		}

		public static @Nullable Mode parse(String text) {
			String t = text.toLowerCase(Locale.ROOT);
			if (t.isEmpty()) return null;
			Mode found = null;
			for (Mode m : values()) {
				if (!m.word.startsWith(t)) continue;
				if (found != null) return null;
				found = m;
			}
			return found;
		}
	}

	public enum Status { NONE, DOWN, STANDALONE, SUSPENDED, BUNDLED }

	public static boolean compatible(Mode a, Mode b) {
		if (a == Mode.ON || b == Mode.ON) return a == b;
		if (!a.protocol.equals(b.protocol)) return false;
		return a == Mode.ACTIVE || a == Mode.DESIRABLE || b == Mode.ACTIVE || b == Mode.DESIRABLE;
	}

	public static int reference(SwitchBlockEntity sw, int group) {
		for (int p = 0; p < SwitchBlockEntity.PORTS; p++) if (sw.channelGroup(p) == group) return p;
		return -1;
	}

	public static boolean consistent(SwitchBlockEntity sw, int port) {
		int ref = reference(sw, sw.channelGroup(port));
		if (ref < 0 || ref == port) return true;
		if (sw.isTrunk(ref) != sw.isTrunk(port)) return false;
		if (sw.isTrunk(port)) return sw.getNativeVlan(ref) == sw.getNativeVlan(port) && sw.allowedVlans(ref).equals(sw.allowedVlans(port));
		return sw.getAccessVlan(ref) == sw.getAccessVlan(port);
	}

	private static @Nullable SwitchBlockEntity pairedPeer(SwitchBlockEntity sw, int port) {
		if (sw.channelGroup(port) == 0 || !sw.isLinkUp(port) || !consistent(sw, port)) return null;
		NetworkDeviceBlockEntity.Link link = sw.link(port);
		if (link == null || !(sw.activePeer(port) instanceof SwitchBlockEntity peer)) return null;
		int far = link.peerPort();
		if (far >= SwitchBlockEntity.PORTS || peer.channelGroup(far) == 0 || !consistent(peer, far)) return null;
		Mode mine = sw.channelMode(port), theirs = peer.channelMode(far);
		return mine != null && theirs != null && compatible(mine, theirs) ? peer : null;
	}

	public static int anchor(SwitchBlockEntity sw, int group) {
		for (int p = 0; p < SwitchBlockEntity.PORTS; p++) {
			if (sw.channelGroup(p) == group && pairedPeer(sw, p) != null) return p;
		}
		return -1;
	}

	public static Status status(SwitchBlockEntity sw, int port) {
		int group = sw.channelGroup(port);
		if (group == 0) return Status.NONE;
		if (!sw.isLinkUp(port)) return Status.DOWN;
		if (!consistent(sw, port)) return Status.SUSPENDED;
		SwitchBlockEntity peer = pairedPeer(sw, port);
		if (peer == null) return Status.STANDALONE;
		int anchor = anchor(sw, group);
		if (anchor == port) return Status.BUNDLED;
		SwitchBlockEntity anchorPeer = pairedPeer(sw, anchor);
		int farGroup = peer.channelGroup(sw.link(port).peerPort());
		int anchorFarGroup = anchorPeer == null ? -1 : anchorPeer.channelGroup(sw.link(anchor).peerPort());
		return peer == anchorPeer && farGroup == anchorFarGroup ? Status.BUNDLED : Status.SUSPENDED;
	}

	public static boolean bundled(SwitchBlockEntity sw, int port) {
		return port >= 0 && port < SwitchBlockEntity.PORTS && status(sw, port) == Status.BUNDLED;
	}

	public static int carrier(SwitchBlockEntity sw, int port) {
		if (!bundled(sw, port)) return port;
		NetworkDeviceBlockEntity.Link link = Objects.requireNonNull(sw.link(port));
		SwitchBlockEntity peer = (SwitchBlockEntity) Objects.requireNonNull(sw.activePeer(port));
		int group = sw.channelGroup(port);
		if (sw.getBlockPos().asLong() <= peer.getBlockPos().asLong()) return anchor(sw, group);
		int theirAnchor = anchor(peer, peer.channelGroup(link.peerPort()));
		for (int p = 0; p < SwitchBlockEntity.PORTS; p++) {
			if (sw.channelGroup(p) != group || !bundled(sw, p)) continue;
			NetworkDeviceBlockEntity.Link l = sw.link(p);
			if (l != null && l.peerPort() == theirAnchor && sw.activePeer(p) == peer) return p;
		}
		return port;
	}

	public static boolean skips(SwitchBlockEntity sw, int port) {
		if (port < 0 || port >= SwitchBlockEntity.PORTS || sw.channelGroup(port) == 0) return false;
		Status s = status(sw, port);
		if (s == Status.SUSPENDED) return true;
		return s == Status.BUNDLED && carrier(sw, port) != port;
	}

	public static int speed(SwitchBlockEntity sw, int port) {
		if (!bundled(sw, port)) return sw.linkSpeed(port);
		int total = 0;
		for (int p = 0; p < SwitchBlockEntity.PORTS; p++) {
			if (sw.channelGroup(p) == sw.channelGroup(port) && bundled(sw, p)) total += sw.linkSpeed(p);
		}
		return total;
	}

	public static String name(int group) {
		return "Po" + group;
	}
}
