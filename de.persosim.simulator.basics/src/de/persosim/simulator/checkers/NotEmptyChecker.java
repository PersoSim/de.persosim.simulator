package de.persosim.simulator.checkers;

import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Requires a non-blank value.
 */
public class NotEmptyChecker implements ValueChecker {

	private final String message;
	private final State state;

	/**
	 * @param message the reason reported for a blank value
	 * @param state   the state reported for a blank value
	 */
	public NotEmptyChecker(String message, State state) {
		this.message = message;
		this.state = state;
	}

	public NotEmptyChecker(String message) {
		this(message, State.WARNING);
	}

	@Override
	public FieldCheckResult check(String value) {
		if (value != null && !value.isBlank()) {
			return FieldCheckResult.OK;
		}
		return new FieldCheckResult(message, state);
	}
}
