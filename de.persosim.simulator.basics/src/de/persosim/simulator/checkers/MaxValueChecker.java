package de.persosim.simulator.checkers;

import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Reports a number above a given maximum. Anything that is no number passes. Whether a value has to be one is
 * decided by a {@link NumberChecker} chained before it.
 */
public class MaxValueChecker implements ValueChecker {

	private final long max;
	private final String message;
	private final State state;

	/**
	 * @param max     the largest value that passes
	 * @param message what a larger value is reported with
	 * @param state   the state of that report
	 */
	public MaxValueChecker(long max, String message, State state) {
		this.max = max;
		this.message = message;
		this.state = state;
	}

	@Override
	public FieldCheckResult check(String value) {
		String number = value == null ? "" : value.trim();
		if (number.isEmpty() || !number.chars().allMatch(Character::isDigit)) {
			return FieldCheckResult.OK;
		}
		// More digits than a long holds is above any maximum.
		boolean above = number.replaceFirst("^0+(?=.)", "").length() > 18 || Long.parseLong(number) > max;
		return above ? new FieldCheckResult(message, state) : FieldCheckResult.OK;
	}
}
