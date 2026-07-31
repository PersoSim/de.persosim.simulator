package de.persosim.simulator.checkers;


import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Accepts only ICAO-string characters (A-Z and space).
 */
public class IcaoStringChecker implements ValueChecker {

	@Override
	public FieldCheckResult check(String value) {
		if (value.matches("[A-Z ]*")) {
			return FieldCheckResult.OK;
		}
		return new FieldCheckResult("Only A-Z and ' ' are allowed", State.WARNING);
	}

}
