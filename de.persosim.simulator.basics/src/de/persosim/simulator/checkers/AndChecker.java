package de.persosim.simulator.checkers;


import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Passes only if every delegate checker passes. Returns the first non-OK result.
 */
public class AndChecker implements ValueChecker {

	private ValueChecker[] checkers;

	public AndChecker(ValueChecker... checkers) {
		this.checkers = checkers;
	}

	@Override
	public FieldCheckResult check(String value) {
		for (ValueChecker checker : checkers) {
			FieldCheckResult check = checker.check(value);
			if (check.getState() != State.OK) {
				return check;
			}
		}
		return FieldCheckResult.OK;
	}

}
