package de.persosim.simulator.cardobjects;

import static org.junit.Assert.assertEquals;

import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.seccondition.SecCondition;
import de.persosim.simulator.utils.HexString;

public class PasswordAuthObjectWithRetryCounterTest {

	private PasswordAuthObjectWithRetryCounter pin;

	@Before
	public void setUp() {
		pin = new PasswordAuthObjectWithRetryCounter(new AuthObjectIdentifier(3), HexString.toByteArray("313233343536"),
				"PIN", 5, 6, 3, SecCondition.DENIED, SecCondition.DENIED, SecCondition.DENIED, SecCondition.DENIED);
	}

	@Test
	public void testCurrentValueBelowTheDefaultKeepsTheDefault() {
		pin.setRetryCounterCurrentValue(0);
		assertEquals(0, pin.getRetryCounterCurrentValue());
		assertEquals(3, pin.getRetryCounterDefaultValue());
	}

	@Test
	public void testCurrentValueAboveTheDefaultRaisesTheDefault() {
		pin.setRetryCounterCurrentValue(5);
		assertEquals(5, pin.getRetryCounterCurrentValue());
		assertEquals(5, pin.getRetryCounterDefaultValue());
	}

	@Test(expected = IllegalArgumentException.class)
	public void testNegativeCurrentValueIsRejected() {
		pin.setRetryCounterCurrentValue(-1);
	}

	@Test
	public void testDefaultValueSetsBothValues() {
		pin.setRetryCounterDefaultValue(1);
		assertEquals(1, pin.getRetryCounterCurrentValue());
		assertEquals(1, pin.getRetryCounterDefaultValue());
	}

	@Test(expected = IllegalArgumentException.class)
	public void testNegativeDefaultValueIsRejected() {
		pin.setRetryCounterDefaultValue(-1);
	}

	@Test
	public void testResetAfterCorrectPasswordRaisesALowDefault() {
		pin.setRetryCounterDefaultValue(1);
		pin.decrementRetryCounter();

		pin.resetRetryCounterAfterCorrectPassword(3);

		assertEquals(3, pin.getRetryCounterCurrentValue());
		assertEquals(3, pin.getRetryCounterDefaultValue());
	}

	@Test
	public void testResetAfterCorrectPasswordRestoresAHigherDefault() {
		pin.decrementRetryCounter();

		pin.resetRetryCounterAfterCorrectPassword(2);

		assertEquals(3, pin.getRetryCounterCurrentValue());
	}

	@Test
	public void testResetToAtLeastRaisesALowDefault() throws AccessDeniedException {
		pin.setRetryCounterDefaultValue(0);

		pin.resetRetryCounterToAtLeast(3);

		assertEquals(3, pin.getRetryCounterCurrentValue());
		assertEquals(3, pin.getRetryCounterDefaultValue());
	}

	@Test
	public void testResetToAtLeastRestoresAHigherDefault() throws AccessDeniedException {
		pin.decrementRetryCounter();
		pin.decrementRetryCounter();

		pin.resetRetryCounterToAtLeast(1);

		assertEquals(3, pin.getRetryCounterCurrentValue());
	}
}
