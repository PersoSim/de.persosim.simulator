package de.persosim.simulator.checkers;

import java.util.Arrays;
import java.util.StringJoiner;


import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Passes only if the field length equals one of the allowed lengths.
 */
public class MultiLengthChecker implements ValueChecker {

	private int[] lengths;
	private String message;

	public MultiLengthChecker(int... allowedLengths) {
		Arrays.sort(allowedLengths);
		this.lengths = allowedLengths;
		StringJoiner joiner = new StringJoiner(", ");
		for (int current : lengths) {
			joiner.add(Integer.toString(current));
		}
		message = "Only the following number of characters are allowed: " + joiner.toString();
	}

	@Override
	public FieldCheckResult check(String value) {
		boolean valid = false;
		for (int current : lengths) {
			valid |= value.length() == current;
		}

		if (!valid) {
			return new FieldCheckResult(message, State.WARNING);
		}
		return FieldCheckResult.OK;
	}

}
