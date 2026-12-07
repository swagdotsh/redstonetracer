package com.redstonetracer.net;

public final class Ipv4 {
	private Ipv4() {}

	public static Integer parse(String s) {
		if (s == null) return null;
		String[] parts = s.split("\\.", -1);
		if (parts.length != 4) return null;
		int value = 0;
		for (String part : parts) {
			if (part.isEmpty() || part.length() > 3 || !part.chars().allMatch(Character::isDigit)) return null;
			int octet = Integer.parseInt(part);
			if (octet > 255) return null;
			value = (value << 8) | octet;
		}
		return value;
	}

	public static boolean isValid(String s) {
		return parse(s) != null;
	}

	public static String format(int addr) {
		return (addr >>> 24) + "." + ((addr >>> 16) & 0xFF) + "." + ((addr >>> 8) & 0xFF) + "." + (addr & 0xFF);
	}

	public static int maskOf(int prefix) {
		return prefix == 0 ? 0 : -1 << (32 - prefix);
	}

	public static int prefixOf(String mask) {
		Integer m = parse(mask);
		if (m == null) return -1;
		int inverted = ~m;
		if ((inverted & (inverted + 1)) != 0) return -1;
		return Integer.bitCount(m);
	}

	public static int[] parseCidr(String s) {
		int slash = s.indexOf('/');
		if (slash < 0) return null;
		Integer addr = parse(s.substring(0, slash));
		String p = s.substring(slash + 1);
		if (addr == null || p.isEmpty() || p.length() > 2 || !p.chars().allMatch(Character::isDigit)) return null;
		int prefix = Integer.parseInt(p);
		if (prefix > 32) return null;
		return new int[] {addr, prefix};
	}

	public static int network(int addr, int prefix) {
		return addr & maskOf(prefix);
	}

	public static int broadcast(int addr, int prefix) {
		return addr | ~maskOf(prefix);
	}

	public static boolean isHostAddress(int addr, int prefix) {
		if (prefix >= 31) return true;
		return addr != network(addr, prefix) && addr != broadcast(addr, prefix);
	}

	public static boolean inSubnet(String ip, String subnetIp, int prefix) {
		Integer a = parse(ip), b = parse(subnetIp);
		return a != null && b != null && network(a, prefix) == network(b, prefix);
	}

	public static boolean isLoopback(String ip) {
		Integer a = parse(ip);
		return a != null && (a >>> 24) == 127;
	}

	public static boolean isPrivate(String ip) {
		return inSubnet(ip, "10.0.0.0", 8) || inSubnet(ip, "172.16.0.0", 12) || inSubnet(ip, "192.168.0.0", 16)
			|| inSubnet(ip, "100.64.0.0", 10);
	}
}
