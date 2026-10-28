package de.persosim.simulator.checkers;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import de.persosim.simulator.checkers.FieldCheckResult.State;

/** {@link MaxValueChecker}: a number above the maximum is reported, everything else passes. */
public class MaxValueCheckerTest {

	private static final String MESSAGE = "too many";
	private final MaxValueChecker checker = new MaxValueChecker(3, MESSAGE, State.WARNING);

	@Test
	public void testUpToTheMaximumPasses() {
		for (String value : new String[] { "0", "1", "2", "3", "0003", " 3 " }) {
			assertEquals("'" + value + "'", State.OK, checker.check(value).getState());
		}
	}

	@Test
	public void testAboveTheMaximumIsReported() {
		for (String value : new String[] { "4", "7", "15", "004", "99999999999999999999999" }) {
			FieldCheckResult result = checker.check(value);
			assertEquals("'" + value + "'", State.WARNING, result.getState());
			assertEquals("'" + value + "'", MESSAGE, result.getReason());
		}
	}

	/** Whether the value has to be a number is a NumberChecker's business. */
	@Test
	public void testWhatIsNoNumberPasses() {
		for (String value : new String[] { "", "  ", "x", "4a", "-5", null }) {
			assertEquals("'" + value + "'", State.OK, checker.check(value).getState());
		}
	}

	@Test
	public void testTheStateIsTheGivenOne() {
		assertEquals(State.ERROR, new MaxValueChecker(3, MESSAGE, State.ERROR).check("4").getState());
	}
}
