package de.persosim.simulator.checkers;


import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Accepts only digits (optionally spaces).
 */
public class NumberChecker implements ValueChecker {

	private boolean allowSpaces;
	private State state;

	public NumberChecker(boolean allowSpaces, State stateOnMismatch) {
		this.allowSpaces = allowSpaces;
		this.state = stateOnMismatch;
	}

	public NumberChecker(State stateOnMismatch) {
		this(false, stateOnMismatch);
	}

	public NumberChecker(boolean allowSpaces) {
		this(allowSpaces, State.WARNING);
	}

	public NumberChecker() {
		this(false);
	}

	@Override
	public FieldCheckResult check(String value) {
		if (!value.matches(allowSpaces ? ".*[^0-9 ].*" : ".*[^0-9].*")) {
			return FieldCheckResult.OK;
		}
		return new FieldCheckResult("Numbers can only contain digits", state);
	}

}
