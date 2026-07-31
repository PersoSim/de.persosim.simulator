package de.persosim.simulator.checkers;

import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Requires an IPv4 address, i.e. four dot-separated decimal octets 0-255 without leading zeros
 * (so a truncated "10.53.200", an out-of-range "256.1.1.1" and a hostname are all rejected).
 */
public class Ipv4Checker implements ValueChecker {

	private static final String MESSAGE = "An IPv4 address consists of four numbers 0-255, e.g. 192.168.0.1.";
	private static final int OCTETS = 4;
	private static final int MAX_OCTET_VALUE = 255;

	private final State state;

	public Ipv4Checker(State state) {
		this.state = state;
	}

	public Ipv4Checker() {
		this(State.WARNING);
	}

	@Override
	public FieldCheckResult check(String value) {
		return isIpv4(value == null ? "" : value.trim()) ? FieldCheckResult.OK : new FieldCheckResult(MESSAGE, state);
	}

	private static boolean isIpv4(String address) {
		String[] octets = address.split("\\.", -1);
		if (octets.length != OCTETS) {
			return false;
		}
		for (String octet : octets) {
			if (octet.isEmpty() || octet.length() > 3 || !octet.chars().allMatch(Character::isDigit)) {
				return false;
			}
			if (octet.length() > 1 && octet.charAt(0) == '0') {
				return false; // no leading zeros, so "010" is not silently accepted as 10
			}
			if (Integer.parseInt(octet) > MAX_OCTET_VALUE) {
				return false;
			}
		}
		return true;
	}
}
