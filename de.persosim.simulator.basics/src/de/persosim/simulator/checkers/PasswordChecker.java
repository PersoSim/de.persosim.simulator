package de.persosim.simulator.checkers;

import java.util.function.Supplier;

import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Checks a password entered for the running simulation. Only digits are allowed, and the required
 * number of them depends on the password the reader asks for: a PIN has 5 (T-PIN) or 6 digits, a CAN
 * 6 and a PUK 10. A non-digit is reported as {@link State#ERROR}, a wrong length as
 * {@link State#WARNING}.
 * <p>
 * The context is read through a {@link Supplier} on every check, so the checker stays independent of
 * whatever tracks which password is currently requested.
 */
public class PasswordChecker implements ValueChecker {
	private static final String DIGITS = " digits.";


	/** The password the value is checked against. */
	public enum PasswordType {
		/** 5 digits (T-PIN) or 6 digits. */
		PIN,
		/** 6 digits. */
		CAN,
		/** 10 digits. */
		PUK,
		/** Nothing specific requested, so only the digit rule applies. */
		UNKNOWN
	}

	/** Number of digits of a T-PIN. */
	public static final int T_PIN_LENGTH = 5;
	/** Number of digits of a regular PIN. */
	public static final int PIN_LENGTH = 6;
	/** Number of digits of a CAN. */
	public static final int CAN_LENGTH = 6;
	/** Number of digits of a PUK. */
	public static final int PUK_LENGTH = 10;

	private static final String DIGITS_MESSAGE = "Only digits are allowed.";
	private static final String PIN_MESSAGE = "T-PIN has " + T_PIN_LENGTH + "; PIN has " + PIN_LENGTH + DIGITS;
	private static final String CAN_MESSAGE = "CAN has " + CAN_LENGTH + DIGITS;
	private static final String PUK_MESSAGE = "PUK has " + PUK_LENGTH + DIGITS;

	private final Supplier<PasswordType> type;
	private final State lengthState;

	/**
	 * @param type        supplies which password is currently requested
	 * @param lengthState the state reported for a wrong length (a non-digit is always an error)
	 */
	public PasswordChecker(Supplier<PasswordType> type, State lengthState) {
		this.type = type;
		this.lengthState = lengthState;
	}

	/**
	 * Reports a wrong length as {@link State#WARNING}, a non-digit as {@link State#ERROR}.
	 *
	 * @param type supplies which password is currently requested
	 */
	public PasswordChecker(Supplier<PasswordType> type) {
		this(type, State.WARNING);
	}

	@Override
	public FieldCheckResult check(String value) {
		String password = value == null ? "" : value;
		if (!password.chars().allMatch(Character::isDigit)) {
			return new FieldCheckResult(DIGITS_MESSAGE, State.ERROR);
		}

		PasswordType requested = type == null || type.get() == null ? PasswordType.UNKNOWN : type.get();
		switch (requested) {
		case PIN:
			return password.length() == T_PIN_LENGTH || password.length() == PIN_LENGTH ? FieldCheckResult.OK
					: new FieldCheckResult(PIN_MESSAGE, lengthState);
		case CAN:
			return password.length() == CAN_LENGTH ? FieldCheckResult.OK
					: new FieldCheckResult(CAN_MESSAGE, lengthState);
		case PUK:
			return password.length() == PUK_LENGTH ? FieldCheckResult.OK
					: new FieldCheckResult(PUK_MESSAGE, lengthState);
		case UNKNOWN:
		default:
			// Without a context only the digit rule can be applied. An empty field is not complained
			// about either, because nothing specific was requested.
			return FieldCheckResult.OK;
		}
	}
}
