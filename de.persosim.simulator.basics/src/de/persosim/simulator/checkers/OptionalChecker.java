package de.persosim.simulator.checkers;

/**
 * Judges a value only when there is one: an empty field is fine, anything else is passed on to the wrapped checker.
 * <p>
 * This is the rule for a data group a card may carry without content, for instance the residence-permit data groups
 * DG19/DG20 of an eAT, which are regularly empty for the document types AF and AS (BSI TR-03127: the right follows
 * from EU law, so there are no notes to print). Without this, every rule the field is given would also demand a
 * value, and an empty data group, a state a terminal has to cope with, could not be entered.
 */
public class OptionalChecker implements ValueChecker {

	private final ValueChecker checker;

	/**
	 * @param checker what judges a value that is there; {@code null} accepts everything
	 */
	public OptionalChecker(ValueChecker checker) {
		this.checker = checker;
	}

	@Override
	public FieldCheckResult check(String value) {
		if (value == null || value.isEmpty()) {
			return FieldCheckResult.OK;
		}
		return checker == null ? FieldCheckResult.OK : checker.check(value);
	}
}
