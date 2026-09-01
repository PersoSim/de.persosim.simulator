package de.persosim.simulator.checkers;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * A field that may stay empty: the rule it carries applies to a value, not to the absence of one. That is the
 * case of the residence-permit data groups DG19/DG20, which are regularly empty (BSI TR-03127).
 */
public class OptionalCheckerTest {

	private final ValueChecker checker = new OptionalChecker(new UpperCaseChecker());

	/** Nothing entered is not a mistake: neither an empty field nor no field at all. */
	@Test
	public void testAnEmptyValueIsAccepted() {
		assertEquals(State.OK, checker.check("").getState());
		assertEquals(State.OK, checker.check(null).getState());
	}

	/** A value that is there is judged by the wrapped rule. */
	@Test
	public void testAValueIsJudged() {
		assertEquals(State.OK, checker.check("ERWERBSTAETIGKEIT GESTATTET").getState());
		assertEquals(State.WARNING, checker.check("Erwerbstaetigkeit gestattet").getState());
		assertEquals("Only uppercase letters are allowed",
				checker.check("Erwerbstaetigkeit gestattet").getReason());
	}

	/** Blanks are a value, so they are judged. The field is not "empty" then. */
	@Test
	public void testBlanksAreAValue() {
		assertEquals(State.OK, checker.check(" ").getState());
		assertEquals(State.WARNING, checker.check(" a ").getState());
	}

	/** Without a rule to apply, anything is fine, so the wrapper is usable on its own. */
	@Test
	public void testWithoutARule() {
		ValueChecker anything = new OptionalChecker(null);
		assertEquals(State.OK, anything.check("").getState());
		assertEquals(State.OK, anything.check("whatever").getState());
	}
}
