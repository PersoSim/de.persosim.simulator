package de.persosim.simulator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.StringReader;
import java.io.StringWriter;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.cardobjects.AuthObjectIdentifier;
import de.persosim.simulator.cardobjects.CardObjectUtils;
import de.persosim.simulator.cardobjects.ChangeablePasswordAuthObject;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.cardobjects.PasswordAuthObjectWithRetryCounter;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.exception.ProcessingException;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.PersonalizationFactory;
import de.persosim.simulator.perso.Profile01;
import de.persosim.simulator.perso.Profile12;
import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.protocols.Tr03110;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.utils.HexString;

/**
 * Tests that a personalization can be loaded into the simulator repeatedly, as the RCP wizard does
 * on every "Start Simulation": it hands over a fresh copy each time, because loading activates the
 * object tree and the very same instance can only be loaded once.
 */
public class PersoSimStartStopCycleTest extends PersoSimTestCase {

	/** Number of start/stop cycles run in one test. */
	private static final int CYCLES = 5;
	/** SELECT MF: an APDU every profile answers with 9000. */
	private static final byte[] SELECT_MF = HexString.toByteArray("00A4000C023F00");
	private static final String SW_NO_ERROR = "9000";
	/** A PIN as the user would type it into the Credentials section before starting the simulation. */
	private static final String EDITED_PIN = "654321";
	/** The PUK reset counter the character-set profiles ship. */
	private static final int PUK_USES = 10;

	private PersoSim persoSim;

	@Before
	public void setUp() {
		persoSim = new PersoSim();
	}

	@After
	public void tearDown() {
		if (persoSim != null) {
			persoSim.stopSimulator();
			persoSim = null;
		}
	}

	/**
	 * Loads, uses and stops the personalization {@value #CYCLES} times, each time with a fresh copy, as the
	 * wizard's start/stop cycle does. Every cycle has to answer APDUs and start from the profile's card
	 * state again.
	 */
	@Test
	public void testStartStopCyclesWithFreshCopyPerStart() {
		Personalization shown = new Profile01();
		// The card state every cycle has to start from, read while the profile is untouched.
		String expectedPin = PersonalizationHelper.getPasswordFromMasterFile(shown, Tr03110.ID_PIN);
		Integer expectedRetryCounter = PersonalizationHelper.getRetryCounterFromMasterFile(shown, Tr03110.ID_PIN);

		for (int cycle = 1; cycle <= CYCLES; cycle++) {
			Personalization forSimulator = copyForSimulator(shown);

			assertTrue("load failed in cycle " + cycle, persoSim.loadPersonalization(forSimulator));
			assertTrue("simulator not running in cycle " + cycle, persoSim.isRunning());

			byte[] atr = persoSim.cardPowerUp();
			assertNotNull("no ATR in cycle " + cycle, atr);
			assertTrue("empty ATR in cycle " + cycle, atr.length > 0);

			String response = HexString.encode(persoSim.processCommand(SELECT_MF));
			assertTrue("SELECT MF answered " + response + " in cycle " + cycle,
					response.endsWith(SW_NO_ERROR));

			// A fresh card state per start: the previous cycle must not leave anything behind.
			assertEquals("PIN differs in cycle " + cycle, expectedPin,
					PersonalizationHelper.getPasswordFromMasterFile(forSimulator, Tr03110.ID_PIN));
			assertEquals("PIN retry counter differs in cycle " + cycle, expectedRetryCounter,
					PersonalizationHelper.getRetryCounterFromMasterFile(forSimulator, Tr03110.ID_PIN));

			persoSim.cardPowerDown();
			assertTrue("stop failed in cycle " + cycle, persoSim.stopSimulator());
			assertFalse("simulator still running in cycle " + cycle, persoSim.isRunning());
		}
	}

	/**
	 * The wizard hands over the instance it shows, so edits not yet saved to a file have to reach the
	 * running card, and every further start has to show them again from a fresh card state. The Retrieved
	 * Data panel produces such edits, since editing needs no explicit "Edit".
	 */
	@Test
	public void testUnsavedEditsAreCarriedIntoEveryRun() throws AccessDeniedException {
		Personalization shown = new Profile01();
		Integer defaultRetryCounter = PersonalizationHelper.getRetryCounterFromMasterFile(shown, Tr03110.ID_PIN);
		assertTrue("the PIN was not changed on the shown profile",
				PersonalizationHelper.setPasswordInMasterFile(shown, Tr03110.ID_PIN, EDITED_PIN.getBytes()));

		for (int cycle = 1; cycle <= CYCLES; cycle++) {
			assertTrue("load failed in cycle " + cycle, persoSim.loadPersonalization(copyForSimulator(shown)));

			// Read as the live Credential Status does: through the running card's MasterFile.
			MasterFile live = persoSim.getMasterFile();
			assertNotNull("no MasterFile of the running card in cycle " + cycle, live);
			assertEquals("the edited PIN did not reach the card in cycle " + cycle, EDITED_PIN,
					ProfileHelper.getPasswordFromMasterFile(live, Tr03110.ID_PIN));
			assertEquals("the retry counter is not the profile's default in cycle " + cycle, defaultRetryCounter,
					ProfileHelper.getPinRetryCounterFromMasterFile(live, null));

			assertTrue("SELECT MF failed in cycle " + cycle,
					HexString.encode(persoSim.processCommand(SELECT_MF)).endsWith(SW_NO_ERROR));
			assertTrue("stop failed in cycle " + cycle, persoSim.stopSimulator());
		}
		// The wizard's own instance keeps the edit, so the next start uses it again.
		assertEquals(EDITED_PIN, PersonalizationHelper.getPasswordFromMasterFile(shown, Tr03110.ID_PIN));
	}

	/**
	 * The Simulation page's Credential Status reads the PUK's reset counter of the running card:
	 * it starts at the profile's value and every read reports the card's current state, so a decrement
	 * (caused by unblocking the PIN) is visible without reloading anything.
	 */
	@Test
	public void testPukResetCounterOfTheRunningCardIsReadable() throws AccessDeniedException {
		assertTrue(persoSim.loadPersonalization(new Profile12()));

		MasterFile live = persoSim.getMasterFile();
		assertNotNull("no MasterFile of the running card", live);
		assertEquals("the profile's initial PUK reset counter", Integer.valueOf(PUK_USES),
				ProfileHelper.getResetRetryCounterFromMasterFile(live, null, Tr03110.ID_PUK));

		((ChangeablePasswordAuthObject) CardObjectUtils.findObject(live,
				new AuthObjectIdentifier(Tr03110.ID_PUK))).decrementResetRetryCounter();

		assertEquals("the decremented counter of the running card", Integer.valueOf(PUK_USES - 1),
				ProfileHelper.getResetRetryCounterFromMasterFile(persoSim.getMasterFile(), null, Tr03110.ID_PUK));
	}

	/**
	 * The Retrieved Data view relies on this: a running simulation never changes the profile the wizard
	 * holds. The card is a copy, so its counters move while the profile's stay at their initial values. The
	 * Retrieved Data therefore keeps showing the profile, the Credential Status the live card.
	 */
	@Test
	public void testTheSimulationDoesNotChangeTheProfilesValues() throws AccessDeniedException {
		Personalization shown = new Profile12();
		assertTrue(persoSim.loadPersonalization(copyForSimulator(shown)));
		MasterFile live = persoSim.getMasterFile();

		// What the card does during a simulation: a wrong PIN and an unblock consume the counters.
		((PasswordAuthObjectWithRetryCounter) CardObjectUtils.findObject(live,
				new AuthObjectIdentifier(Tr03110.ID_PIN))).decrementRetryCounter();
		((ChangeablePasswordAuthObject) CardObjectUtils.findObject(live,
				new AuthObjectIdentifier(Tr03110.ID_PUK))).decrementResetRetryCounter();

		assertEquals("the card's PIN retry counter", Integer.valueOf(2),
				ProfileHelper.getPinRetryCounterFromMasterFile(live, null));
		assertEquals("the card's PUK reset counter", Integer.valueOf(PUK_USES - 1),
				ProfileHelper.getResetRetryCounterFromMasterFile(live, null, Tr03110.ID_PUK));
		// The profile the Retrieved Data shows is untouched.
		assertEquals("the profile's PIN retry counter", Integer.valueOf(3),
				PersonalizationHelper.getRetryCounterFromMasterFile(shown, Tr03110.ID_PIN));
		assertEquals("the profile's PUK reset counter", Integer.valueOf(PUK_USES),
				PersonalizationHelper.getDefaultRetryCounterFromMasterFile(shown, Tr03110.ID_PUK));
	}

	/** After stopping there is no card: no MasterFile for the status view, no answered APDU. */
	@Test
	public void testStoppedSimulatorHasNoCard() {
		assertTrue(persoSim.loadPersonalization(new Profile01()));
		assertNotNull(persoSim.getMasterFile());

		assertTrue(persoSim.stopSimulator());

		assertFalse("the simulator is still running", persoSim.isRunning());
		assertNull("the status view would still read a card", persoSim.getMasterFile());
		String response = HexString.encode(persoSim.processCommand(SELECT_MF));
		assertFalse("SELECT MF was answered although the simulation is stopped: " + response,
				response.endsWith(SW_NO_ERROR));
	}

	/**
	 * Documents why every start needs a copy: loading ends the personalization phase of the object
	 * tree, so {@code setSecStatus}, and with it a second load of the same instance, is denied.
	 */
	@Test
	public void testLoadingTheSameInstanceTwiceFails() {
		Personalization perso = new Profile01();

		assertTrue(persoSim.loadPersonalization(perso));
		persoSim.stopSimulator();

		try {
			persoSim.loadPersonalization(perso);
			fail("loading the same personalization twice was expected to fail");
		} catch (ProcessingException e) {
			assertTrue("unexpected message: " + e.getMessage(),
					e.getMessage().contains("reinitializing the command processor"));
		}
	}

	/** The copy must be lossless, otherwise a start would silently change the profile. */
	@Test
	public void testCopyForSimulatorIsLossless() {
		Personalization perso = new Profile01();

		assertEquals(marshal(perso), marshal(copyForSimulator(perso)));
	}

	/**
	 * The copy the wizard hands to the simulator (see {@code ProcessWizard.copyForSimulator}): the
	 * XStream round trip that also writes and reads the {@code .perso} files.
	 */
	private static Personalization copyForSimulator(Personalization perso) {
		return (Personalization) PersonalizationFactory.unmarshal(new StringReader(marshal(perso)));
	}

	private static String marshal(Personalization perso) {
		StringWriter writer = new StringWriter();
		PersonalizationFactory.marshal(perso, writer);
		return writer.toString();
	}
}
