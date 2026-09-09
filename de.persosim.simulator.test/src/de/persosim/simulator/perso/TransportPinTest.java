package de.persosim.simulator.perso;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.Collection;

import org.junit.Test;

import de.persosim.simulator.cardobjects.AuthObjectIdentifier;
import de.persosim.simulator.cardobjects.CardObject;
import de.persosim.simulator.cardobjects.ChangeablePasswordAuthObject;
import de.persosim.simulator.cardobjects.Iso7816LifeCycleState;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.protocols.Tr03110;
import de.persosim.simulator.seccondition.SecCondition;
import de.persosim.simulator.test.PersoSimTestCase;

/**
 * {@link ProfileNPA02} is the only profile shipping a transport PIN: five digits, not six, the value
 * the holder receives by letter and has to change before using the eID function. This relies on the PIN object's
 * allowed length, which {@link AbstractProfile} derives from the PIN the profile actually ships, so a profile with an
 * ordinary PIN keeps 6..6 while this one gets 5..6.
 */
public class TransportPinTest extends PersoSimTestCase {

	private static ChangeablePasswordAuthObject pinOf(Personalization perso) {
		MasterFile mf = PersonalizationHelper.getMasterFile(perso);
		Collection<CardObject> found = mf.findChildren(new AuthObjectIdentifier(Tr03110.ID_PIN));
		assertEquals("the profile has no PIN object", 1, found.size());
		return (ChangeablePasswordAuthObject) found.iterator().next();
	}

	/** The shipped PIN is five digits and, being at the object's minimum, valid as it is. */
	@Test
	public void testProfileNPA02ShipsAFiveDigitTransportPin() {
		ChangeablePasswordAuthObject pin = pinOf(new ProfileNPA02());

		assertEquals("12345", new String(pin.getPassword(), StandardCharsets.UTF_8));
		assertEquals("minimum length", 5, pin.getMinLength());
		assertEquals("maximum length", 6, pin.getMaxLength());
	}

	/** Every other profile keeps the six-digit PIN and the unchanged 6..6 range. */
	@Test
	public void testTheOtherProfilesAreUntouched() {
		for (Personalization perso : new Personalization[] { new ProfileNPA01(), new ProfileNPA03(),
				new ProfileUB01(), new ProfileEAT01() }) {
			ChangeablePasswordAuthObject pin = pinOf(perso);
			assertEquals(perso.getClass().getSimpleName() + ": PIN", "123456",
					new String(pin.getPassword(), StandardCharsets.UTF_8));
			assertEquals(perso.getClass().getSimpleName() + ": minimum length", 6,
					pin.getMinLength());
			assertEquals(perso.getClass().getSimpleName() + ": maximum length", 6,
					pin.getMaxLength());
		}
	}

	/**
	 * Checks what the derived range allows on a standalone object of each kind. On a profile's own object the access
	 * conditions apply (changing the PIN needs a PACE run with the PIN or the PUK), which would hide the rule. The
	 * length is enforced only once the object has left the personalization phase. While the tree is being built the
	 * profile's value is taken as it is.
	 */
	@Test
	public void testWhatTheDerivedLengthRangeAllows() throws Exception {
		ChangeablePasswordAuthObject transportPin = password("12345", 5, 6);
		// The transport PIN can be changed into a full-length one, which is why the range is wider.
		transportPin.setPassword("654321".getBytes(StandardCharsets.UTF_8));
		assertEquals("654321", new String(transportPin.getPassword(), StandardCharsets.UTF_8));
		// Five digits stays allowed as well: the chip cannot tell a fresh transport PIN from a chosen one,
		// and enforcing the change is the issuing process's business, not the card's.
		transportPin.setPassword("11111".getBytes(StandardCharsets.UTF_8));
		assertEquals("11111", new String(transportPin.getPassword(), StandardCharsets.UTF_8));
		assertThrows("four digits must be refused", IllegalArgumentException.class,
				() -> transportPin.setPassword("1234".getBytes(StandardCharsets.UTF_8)));
		assertThrows("seven digits must be refused", IllegalArgumentException.class,
				() -> transportPin.setPassword("1234567".getBytes(StandardCharsets.UTF_8)));

		// An ordinary PIN object refuses the shorter value, which keeps the profiles apart.
		ChangeablePasswordAuthObject ordinary = password("123456", 6, 6);
		assertThrows(IllegalArgumentException.class,
				() -> ordinary.setPassword("12345".getBytes(StandardCharsets.UTF_8)));
		assertEquals("the refused change must not have taken effect", "123456",
				new String(ordinary.getPassword(), StandardCharsets.UTF_8));
	}

	/** A PIN object of the given value and length range, outside the personalization phase. */
	private static ChangeablePasswordAuthObject password(String value, int min, int max) throws Exception {
		ChangeablePasswordAuthObject pin = new ChangeablePasswordAuthObject(
				new AuthObjectIdentifier(Tr03110.ID_PIN), value.getBytes(StandardCharsets.UTF_8), "PIN", min,
				max, SecCondition.ALLOWED, SecCondition.ALLOWED);
		pin.updateLifeCycleState(Iso7816LifeCycleState.OPERATIONAL_ACTIVATED);
		return pin;
	}
}
