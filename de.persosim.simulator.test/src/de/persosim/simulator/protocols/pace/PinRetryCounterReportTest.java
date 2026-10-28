package de.persosim.simulator.protocols.pace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import de.persosim.simulator.PersoSim;
import de.persosim.simulator.perso.ProfileNPA01;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.protocols.Tr03110;
import de.persosim.simulator.protocols.pace.PaceTerminal.Answer;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.utils.HexString;

/**
 * How the card reports the PIN's retry counter at MSE:Set AT, where a terminal reads it. The AusweisApp
 * sends MSE:Set AT with the PIN reference and takes 9000 as three tries left, 63C2 as two, 63C1 as one
 * (suspended: the CAN first) and 63C0 as none (blocked: the PUK). See {@code ResponseApdu::getRetryCounter}
 * and {@code StatePreparePace::handleRetryCounter}.
 * <p>
 * A counter reaches a low value in two ways: by wrong PINs, and by a profile that starts with it (the
 * Credentials view of the Retrieved Data sets the PIN's "Retries left"). Both have to be reported alike, and
 * unblocking with the PUK has to give the PIN its full count back.
 */
public class PinRetryCounterReportTest extends PersoSimTestCase {

	private static final String WRONG_PIN = "999999";

	private PersoSim persoSim;
	private ProfileNPA01 profile;
	private PaceTerminal terminal;

	@After
	public void tearDown() {
		if (persoSim != null) {
			persoSim.stopSimulator();
		}
	}

	/** Loads ProfileNPA01, its PIN's tries left set as the Credentials view sets them, or left alone with -1. */
	private void startCard(int pinRetryCounter) {
		profile = new ProfileNPA01();
		if (pinRetryCounter >= 0) {
			assertTrue(PersonalizationHelper.setRetryCounterInMasterFile(profile, Tr03110.ID_PIN, pinRetryCounter));
		}
		start();
	}

	private void start() {
		persoSim = new PersoSim();
		persoSim.loadPersonalization(profile);
		persoSim.cardPowerUp();
		terminal = new PaceTerminal(persoSim);
	}

	/** The positive control: an unused PIN is reported with 9000. */
	@Test
	public void testAnUnusedPinIsReportedWithNoWarning() throws Exception {
		startCard(-1);

		assertEquals("9000", terminal.pace(Tr03110.ID_PIN, profile.getPin(), PaceTerminal.CHAT_AT).setAtStatusWord());
	}

	/** Wrong PINs: the counter is reported as it goes down. */
	@Test
	public void testWrongPinsAreReportedAsTheyCountDown() throws Exception {
		startCard(-1);

		assertEquals("first wrong PIN", "63C2",
				terminal.pace(Tr03110.ID_PIN, WRONG_PIN, PaceTerminal.CHAT_AT).statusWord());
		assertEquals("after one wrong PIN", "63C2",
				terminal.pace(Tr03110.ID_PIN, WRONG_PIN, PaceTerminal.CHAT_AT).setAtStatusWord());
	}

	/** A profile whose PIN has no tries left: blocked from the start, so the terminal asks for the PUK. */
	@Test
	public void testAPinWithoutTriesInTheProfileIsReportedAsBlocked() throws Exception {
		startCard(0);

		assertEquals("63C0", terminal.pace(Tr03110.ID_PIN, profile.getPin(), PaceTerminal.CHAT_AT).setAtStatusWord());
	}

	/** ... and the right PIN does not open it: a blocked PIN stays blocked until the PUK unblocks it. */
	@Test
	public void testAPinWithoutTriesInTheProfileRefusesTheRightPin() throws Exception {
		startCard(0);

		Answer answer = terminal.pace(Tr03110.ID_PIN, profile.getPin(), PaceTerminal.CHAT_AT);

		assertEquals("the right PIN opened a blocked PIN", "6983", answer.statusWord());
	}

	/** A profile whose PIN has one try left: suspended from the start, so the terminal asks for the CAN first. */
	@Test
	public void testAPinWithOneTryInTheProfileIsReportedAsSuspended() throws Exception {
		startCard(1);

		Answer answer = terminal.pace(Tr03110.ID_PIN, profile.getPin(), PaceTerminal.CHAT_AT);

		assertEquals("63C1", answer.setAtStatusWord());
		assertEquals("a suspended PIN was accepted without the CAN", "6985", answer.statusWord());
	}

	/** A profile with two tries left is reported with two, not with the 9000 of an unused PIN. */
	@Test
	public void testAPinWithTwoTriesInTheProfileIsReportedWithTwo() throws Exception {
		startCard(2);

		assertEquals("63C2", terminal.pace(Tr03110.ID_PIN, profile.getPin(), PaceTerminal.CHAT_AT).setAtStatusWord());
	}

	/**
	 * A blocked PIN unblocked with the PUK, the sequence the AusweisApp runs: PACE with the PUK, then RESET
	 * RETRY COUNTER. Afterwards the PIN has its full count again. If the profile's 0 were its initial value,
	 * unblocking would restore 0 and the terminal would ask for the PUK once more.
	 */
	@Test
	public void testThePukGivesABlockedPinItsFullCountBack() throws Exception {
		startCard(0);

		assertEquals("PACE with the PUK", "9000", terminal.pace(Tr03110.ID_PUK, profile.getPuk(), null).statusWord());
		assertEquals("RESET RETRY COUNTER", "9000",
				PaceTerminal.statusWord(terminal.transmit(HexString.toByteArray("002C0303"))));

		Answer pin = terminal.pace(Tr03110.ID_PIN, profile.getPin(), PaceTerminal.CHAT_AT);
		assertEquals("the unblocked PIN is still reported as used", "9000", pin.setAtStatusWord());
		assertEquals("the unblocked PIN refuses the right PIN", "9000", pin.statusWord());
	}

	/**
	 * A profile saved while the Credentials view still wrote the initial value: initial and current value both 0.
	 * The card reports it as blocked all the same.
	 */
	@Test
	public void testAProfileWhoseInitialValueIsZeroIsReportedAsBlocked() throws Exception {
		profile = new ProfileNPA01();
		assertTrue(PersonalizationHelper.setDefaultRetryCounterInMasterFile(profile, Tr03110.ID_PIN, 0));
		start();

		Answer answer = terminal.pace(Tr03110.ID_PIN, profile.getPin(), PaceTerminal.CHAT_AT);

		assertEquals("63C0", answer.setAtStatusWord());
		assertEquals("the right PIN opened a blocked PIN", "6983", answer.statusWord());
	}

	/**
	 * The same unblocking the way a Standard Reader runs it: the reader performs PACE with the PUK the user typed
	 * in PersoSim (the pseudo command {@code FF 86} of {@link PaceBypassProtocol}), and passes the terminal's
	 * plain RESET RETRY COUNTER on in logical channel 3 ({@code PersoSimPcscProcessor} sets it while its channel
	 * stands), so the card sees {@code 032C0303}.
	 *
	 * @param legacyProfile whether the profile was saved while the Credentials view wrote the initial value
	 */
	private void assertTheStandardReaderUnblocksTheBlockedPin(boolean legacyProfile) {
		profile = new ProfileNPA01();
		if (legacyProfile) {
			assertTrue(PersonalizationHelper.setDefaultRetryCounterInMasterFile(profile, Tr03110.ID_PIN, 0));
		} else {
			assertTrue(PersonalizationHelper.setRetryCounterInMasterFile(profile, Tr03110.ID_PIN, 0));
		}
		start();
		assertEquals("the blocked PIN, as the AusweisApp reads it", "63C0", statusWord(MSE_SET_AT_PIN));

		String puk = HexString.encode(profile.getPuk().getBytes(java.nio.charset.StandardCharsets.US_ASCII));
		assertEquals("PACE with the PUK through the reader", "9000",
				statusWord("FF8600000F830104920A" + puk));
		assertEquals("RESET RETRY COUNTER in logical channel 3", "9000", statusWord("032C0303"));

		assertEquals("the unblocked PIN has its full count", Integer.valueOf(3),
				PersonalizationHelper.getRetryCounterFromMasterFile(profile, Tr03110.ID_PIN));
		assertEquals("the unblocked PIN, as the AusweisApp reads it afterwards", "9000",
				statusWord(MSE_SET_AT_PIN));
	}

	/** MSE:Set AT with the PIN reference as the AusweisApp sends it to read the counter: no CHAT, plain. */
	private static final String MSE_SET_AT_PIN = "0022C1A40F800A04007F00070202040202830103";

	private String statusWord(String apdu) {
		return PaceTerminal.statusWord(persoSim.processCommand(HexString.toByteArray(apdu)));
	}

	@Test
	public void testTheStandardReaderUnblocksAPinBlockedInTheCredentialsView() {
		assertTheStandardReaderUnblocksTheBlockedPin(false);
	}

	@Test
	public void testTheStandardReaderUnblocksAPinOfAProfileSavedWithAnInitialValueOfZero() {
		assertTheStandardReaderUnblocksTheBlockedPin(true);
	}
}
