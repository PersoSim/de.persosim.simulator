package de.persosim.simulator.checkers;

import java.util.List;

import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Reports the characters a document is not allowed to carry: everything outside the datatype of DIN 91379 the field
 * belongs to, in the restriction of the XhD schema of BSI TR-03123 part 3 (see {@link Din91379CharacterSet}).
 * <p>
 * A finding is a {@link State#WARNING} by default: such a value can be personalized and is written back as entered.
 * It just does not conform to the norm, as the profile of non-permitted characters ({@code ProfileSP01}) is meant
 * to show. Combine it as the last checker of an {@link AndChecker}, so the more specific findings (length,
 * digits, uppercase) are reported first.
 */
public class Din91379Checker implements ValueChecker {

	/** How many findings are named before the message only counts the rest. */
	private static final int MAX_REPORTED = 3;

	private final Din91379CharacterSet characterSet;
	private final State state;

	/**
	 * @param characterSet the datatype the field has to obey
	 */
	public Din91379Checker(Din91379CharacterSet characterSet) {
		this(characterSet, State.WARNING);
	}

	/**
	 * @param characterSet the datatype the field has to obey
	 * @param state        the state to report a finding with
	 */
	public Din91379Checker(Din91379CharacterSet characterSet, State state) {
		this.characterSet = characterSet;
		this.state = state;
	}

	@Override
	public FieldCheckResult check(String value) {
		if (value == null || value.isEmpty()) {
			return FieldCheckResult.OK;
		}
		List<String> notPermitted = characterSet.getNotPermitted(value);
		if (notPermitted.isEmpty()) {
			return FieldCheckResult.OK;
		}
		return new FieldCheckResult(reason(notPermitted), state);
	}

	/** @return the message naming the datatype and the characters it does not permit */
	private String reason(List<String> notPermitted) {
		StringBuilder reason = new StringBuilder("Not permitted by DIN 91379 / BSI TR-03123 Teil 3 (type ")
				.append(characterSet.getDatatypeName()).append(" restricted): ");
		for (int i = 0; i < Math.min(MAX_REPORTED, notPermitted.size()); i++) {
			if (i > 0) {
				reason.append(", ");
			}
			reason.append(describe(notPermitted.get(i)));
		}
		if (notPermitted.size() > MAX_REPORTED) {
			reason.append(" and ").append(notPermitted.size() - MAX_REPORTED).append(" more");
		}
		return reason.toString();
	}

	/**
	 * @param character a not permitted character
	 * @return its code point, preceded by the character itself where showing it makes sense. A combining mark or an
	 *         invisible character would only garble the message
	 */
	private static String describe(String character) {
		StringBuilder positions = new StringBuilder();
		character.codePoints().forEach(codePoint -> positions
				.append(positions.length() == 0 ? "" : " ").append(String.format("U+%04X", codePoint)));
		// Shown with its letter where there is one: a character made of a base and a combining mark is readable, a
		// mark on its own is not, and neither is an invisible character.
		return isShowable(character.codePointAt(0)) ? "'" + character + "' (" + positions + ")"
				: positions.toString();
	}

	/** @return whether the character can be shown as itself, i.e. it is visible and stands on its own */
	private static boolean isShowable(int codePoint) {
		switch (Character.getType(codePoint)) {
		case Character.NON_SPACING_MARK:
		case Character.ENCLOSING_MARK:
		case Character.COMBINING_SPACING_MARK:
		case Character.CONTROL:
		case Character.FORMAT:
		case Character.SPACE_SEPARATOR:
		case Character.LINE_SEPARATOR:
		case Character.PARAGRAPH_SEPARATOR:
		case Character.UNASSIGNED:
			return false;
		default:
			return true;
		}
	}
}
