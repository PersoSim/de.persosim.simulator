package de.persosim.simulator.checkers;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import de.persosim.simulator.checkers.FieldCheckResult.State;

/** {@link UpperCaseChecker}: a lowercase letter a to z is reported, everything else passes. */
public class UpperCaseCheckerTest {

	private final UpperCaseChecker checker = new UpperCaseChecker();

	@Test
	public void testWithoutLowercaseLettersPasses() {
		for (String value : new String[] { "", "MUSTERMANN", "ERIKA GABLER", "VON DREBENBUSCH-DALGOSSEN", "12345",
				"\u00D6ZMEN", "\u00DF", "\u00E9", "LINE\nBREAK" }) {
			assertEquals("'" + value + "'", State.OK, checker.check(value).getState());
		}
	}

	@Test
	public void testLowercaseLetterIsReported() {
		for (String value : new String[] { "a", "z", "Mustermann", "ERIKa", "a1" }) {
			assertEquals("'" + value + "'", State.WARNING, checker.check(value).getState());
		}
	}

	/** The data group fields are multi-line, and a line break must not hide a lowercase letter. */
	@Test
	public void testLowercaseLetterAfterALineBreakIsReported() {
		for (String value : new String[] { "BERLIN\nmitte", "x\n", "\nx", "A\r\nb\nC" }) {
			assertEquals("'" + value + "'", State.WARNING, checker.check(value).getState());
		}
	}
}
