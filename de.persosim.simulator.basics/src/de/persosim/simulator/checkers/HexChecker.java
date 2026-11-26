package de.persosim.simulator.checkers;


import de.persosim.simulator.checkers.FieldCheckResult.State;
import de.persosim.simulator.utils.HexString;

/**
 * Accepts only a valid hexadecimal string. Used to validate the Municipality ID (DG18)
 * value, which is displayed and edited as the hex encoding of an octet string.
 */
public class HexChecker implements ValueChecker {

	@Override
	@SuppressWarnings("java:S1166") // an unparseable value is the result of the check
	public FieldCheckResult check(String value) {
		try {
			HexString.toByteArray(value);
		} catch (Exception e) {
			return new FieldCheckResult("Not a valid hexadecimal string", State.ERROR);
		}
		return FieldCheckResult.OK;
	}

}
