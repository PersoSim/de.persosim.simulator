package de.persosim.simulator.checkers;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import de.persosim.simulator.checkers.FieldCheckResult.State;
import de.persosim.simulator.checkers.PasswordChecker.PasswordType;

public class PasswordCheckerTest {

	private static State check(PasswordType type, String value) {
		return new PasswordChecker(() -> type).check(value).getState();
	}

	@Test
	public void testNonDigitIsAnError() {
		for (PasswordType type : PasswordType.values()) {
			assertEquals(type.name(), State.ERROR, check(type, "12a456"));
		}
	}

	@Test
	public void testPin() {
		assertEquals(State.OK, check(PasswordType.PIN, "12345"));
		assertEquals(State.OK, check(PasswordType.PIN, "123456"));
		assertEquals(State.WARNING, check(PasswordType.PIN, "1234"));
		assertEquals(State.WARNING, check(PasswordType.PIN, null));
	}

	@Test
	public void testCan() {
		assertEquals(State.OK, check(PasswordType.CAN, "123456"));
		assertEquals(State.WARNING, check(PasswordType.CAN, "12345"));
	}

	@Test
	public void testPuk() {
		assertEquals(State.OK, check(PasswordType.PUK, "1234567890"));
		assertEquals(State.WARNING, check(PasswordType.PUK, "123456"));
	}

	@Test
	public void testWithoutContextOnlyDigitsCount() {
		assertEquals(State.OK, check(PasswordType.UNKNOWN, ""));
		assertEquals(State.OK, check(null, "1"));
		assertEquals(State.OK, new PasswordChecker(null).check("123").getState());
	}

	@Test
	public void testLengthStateIsConfigurable() {
		FieldCheckResult result = new PasswordChecker(() -> PasswordType.CAN, State.ERROR).check("1");
		assertEquals(State.ERROR, result.getState());
		assertEquals("CAN has 6 digits.", result.getReason());
	}
}
