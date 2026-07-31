package de.persosim.simulator.checkers;


import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Checks the field length is within [minLength, maxLength].
 */
public class LengthChecker implements ValueChecker {

	private int minLength;
	private int maxLength;
	private State state;

	public LengthChecker(int minLength, int maxLength, State stateOnMismatch) {
		this.minLength = minLength;
		this.maxLength = maxLength;
		this.state = stateOnMismatch;
	}

	public LengthChecker(int minLength, int maxLength) {
		this(minLength, maxLength, State.WARNING);
	}

	@Override
	public FieldCheckResult check(String value) {
		if (value.length() > maxLength) {
			return new FieldCheckResult("Too many characters", state);
		} else if (value.length() < minLength) {
			return new FieldCheckResult("Not enough characters", state);
		}
		return FieldCheckResult.OK;
	}

}
