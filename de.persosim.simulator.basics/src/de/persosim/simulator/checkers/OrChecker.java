package de.persosim.simulator.checkers;


import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Passes if at least one delegate checker passes, otherwise returns the first non-OK result.
 */
public class OrChecker implements ValueChecker {

	private ValueChecker[] checkers;

	public OrChecker(ValueChecker... checkers) {
		this.checkers = checkers;
	}

	@Override
	public FieldCheckResult check(String value) {
		String firstReason = null;
		State firstState = null;
		for (ValueChecker checker : checkers) {
			FieldCheckResult result = checker.check(value);
			if (result.getState() == State.OK) {
				return result;
			}
			if (firstReason == null) {
				firstReason = result.getReason();
				firstState = result.getState();
			}
		}
		if (firstReason == null) {
			return FieldCheckResult.OK;
		}
		return new FieldCheckResult(firstReason, firstState);
	}

}
