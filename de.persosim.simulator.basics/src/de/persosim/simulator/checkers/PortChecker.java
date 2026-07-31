package de.persosim.simulator.checkers;

import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Requires a TCP/UDP port number, i.e. digits only within [{@value #MIN_PORT}, {@value #MAX_PORT}].
 */
public class PortChecker implements ValueChecker {

	public static final int MIN_PORT = 1;
	public static final int MAX_PORT = 65535;

	private static final String MESSAGE = "A port is a number between " + MIN_PORT + " and " + MAX_PORT + ".";

	private final State state;

	public PortChecker(State state) {
		this.state = state;
	}

	public PortChecker() {
		this(State.WARNING);
	}

	@Override
	public FieldCheckResult check(String value) {
		String port = value == null ? "" : value.trim();
		if (!port.isEmpty() && port.chars().allMatch(Character::isDigit)) {
			try {
				int number = Integer.parseInt(port);
				if (number >= MIN_PORT && number <= MAX_PORT) {
					return FieldCheckResult.OK;
				}
			} catch (NumberFormatException e) {
				// too long for an int, reported below like any other invalid value
			}
		}
		return new FieldCheckResult(MESSAGE, state);
	}
}
