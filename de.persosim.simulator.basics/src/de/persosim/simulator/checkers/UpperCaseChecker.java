package de.persosim.simulator.checkers;


import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Warns if the field contains any lowercase letter.
 */
public class UpperCaseChecker implements ValueChecker {

	@Override
	public FieldCheckResult check(String value) {
		if (value.chars().anyMatch(c -> c >= 'a' && c <= 'z')) {
			return new FieldCheckResult("Only uppercase letters are allowed", State.WARNING);
		}
		return FieldCheckResult.OK;
	}

}
