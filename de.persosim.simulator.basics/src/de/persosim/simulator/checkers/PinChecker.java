package de.persosim.simulator.checkers;

import java.util.function.BooleanSupplier;


import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Checks a PIN against the state of the "T-PIN" checkbox: a T-PIN must be exactly 5 digits, a regular
 * PIN exactly 6. Anything else (wrong length or a non-digit character) yields the matching message,
 * by default as a {@link State#WARNING} (highlighted, but saved as entered).
 * <p>
 * The checkbox state is read through a {@link BooleanSupplier}, so the checker stays independent of
 * the widget holding it.
 */
public class PinChecker implements ValueChecker {

	/** Required number of digits while the "T-PIN" checkbox is checked. */
	public static final int T_PIN_LENGTH = 5;
	/** Required number of digits while the "T-PIN" checkbox is unchecked. */
	public static final int PIN_LENGTH = 6;

	private static final String T_PIN_MESSAGE = "T-PIN has 5 digits.";
	private static final String PIN_MESSAGE = "PIN has 6 digits.";

	private final BooleanSupplier tPin;
	private final State state;

	/**
	 * @param tPin  supplies whether the "T-PIN" checkbox is currently checked
	 * @param state the state reported when the value does not match
	 */
	public PinChecker(BooleanSupplier tPin, State state) {
		this.tPin = tPin;
		this.state = state;
	}

	/**
	 * Reports a mismatch as {@link State#WARNING}, i.e. the value is highlighted with its message but
	 * still saved as entered.
	 *
	 * @param tPin supplies whether the "T-PIN" checkbox is currently checked
	 */
	public PinChecker(BooleanSupplier tPin) {
		this(tPin, State.WARNING);
	}

	@Override
	public FieldCheckResult check(String value) {
		boolean isTPin = tPin != null && tPin.getAsBoolean();
		int requiredLength = isTPin ? T_PIN_LENGTH : PIN_LENGTH;
		if (value.length() == requiredLength && value.chars().allMatch(Character::isDigit)) {
			return FieldCheckResult.OK;
		}
		return new FieldCheckResult(isTPin ? T_PIN_MESSAGE : PIN_MESSAGE, state);
	}
}
