package de.persosim.simulator.protocols.pace;

import static org.junit.Assert.assertEquals;

import java.nio.charset.StandardCharsets;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.PersoSim;
import de.persosim.simulator.perso.ProfileNPA01;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.protocols.Tr03110;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.utils.HexString;

/**
 * A suspended PIN (retry counter 1) rejects every attempt until a PACE with the CAN has resumed it, a wrong PIN
 * included: BSI TR-03110-2, 2.2.3, "the eIDAS token MUST reject authentication attempts until the password is resumed".
 * Only a resumed PIN is decreased to 0 by a wrong attempt. Otherwise anybody within reach of a contactless token could
 * block its PIN without knowing the CAN.
 * <p>
 * Checked on both PACE paths of the card: {@link PaceProtocol}, where the terminal runs PACE itself (a Basic Reader),
 * and {@link PaceBypassProtocol}, where the reader does (the Standard Reader's pseudo command {@code FF 86}).
 */
public class SuspendedPinTest extends PersoSimTestCase {

	private static final String WRONG_PIN = "999999";
	/** MSE:Set AT with the PIN reference as a terminal sends it to read the counter: no CHAT, plain. */
	private static final String MSE_SET_AT_PIN = "0022C1A40F800A04007F00070202040202830103";

	private PersoSim persoSim;
	private ProfileNPA01 profile;
	private PaceTerminal terminal;

	@Before
	public void setUp() {
		profile = new ProfileNPA01();
		persoSim = new PersoSim();
		persoSim.loadPersonalization(profile);
		persoSim.cardPowerUp();
		terminal = new PaceTerminal(persoSim);
	}

	@After
	public void tearDown() {
		persoSim.stopSimulator();
	}

	private int pinRetryCounter() {
		return PersonalizationHelper.getRetryCounterFromMasterFile(profile, Tr03110.ID_PIN);
	}

	private String statusWord(String apdu) {
		return PaceTerminal.statusWord(persoSim.processCommand(HexString.toByteArray(apdu)));
	}

	// --- the terminal runs PACE (PaceProtocol) ---------------------------------------------------------------

	private void suspendWithTerminal() throws Exception {
		assertEquals("first wrong PIN", "63C2", terminal.pace(Tr03110.ID_PIN, WRONG_PIN, PaceTerminal.CHAT_AT).statusWord());
		assertEquals("second wrong PIN", "63C1", terminal.pace(Tr03110.ID_PIN, WRONG_PIN, PaceTerminal.CHAT_AT).statusWord());
		assertEquals(1, pinRetryCounter());
	}

	/** The defect: a wrong PIN on the suspended PIN was answered 63C0 and blocked it without the CAN. */
	@Test
	public void testAWrongPinOnTheSuspendedPinIsRejected() throws Exception {
		suspendWithTerminal();

		for (int attempt = 1; attempt <= 3; attempt++) {
			PaceTerminal.Answer answer = terminal.pace(Tr03110.ID_PIN, WRONG_PIN, PaceTerminal.CHAT_AT);
			assertEquals("attempt " + attempt + ": MSE:Set AT", "63C1", answer.setAtStatusWord());
			assertEquals("attempt " + attempt + ": Mutual Authenticate", "6985", answer.statusWord());
			assertEquals("attempt " + attempt + ": the counter changed", 1, pinRetryCounter());
		}
	}

	/** The right PIN on the suspended PIN is rejected the same way. */
	@Test
	public void testTheRightPinOnTheSuspendedPinIsRejected() throws Exception {
		suspendWithTerminal();

		assertEquals("6985", terminal.pace(Tr03110.ID_PIN, profile.getPin(), PaceTerminal.CHAT_AT).statusWord());
		assertEquals(1, pinRetryCounter());
	}

	/** Resumed by the CAN, a wrong PIN decreases the counter to 0: the PIN is blocked. */
	@Test
	public void testAWrongPinAfterTheCanBlocksThePin() throws Exception {
		suspendWithTerminal();
		assertEquals("PACE with the CAN", "9000", terminal.pace(Tr03110.ID_CAN, profile.getCan(), null).statusWord());

		assertEquals("63C0", terminal.pace(Tr03110.ID_PIN, WRONG_PIN, PaceTerminal.CHAT_AT).statusWord());
		assertEquals(0, pinRetryCounter());
	}

	/** Resumed by the CAN, the right PIN restores the full count. */
	@Test
	public void testTheRightPinAfterTheCanResetsTheCounter() throws Exception {
		suspendWithTerminal();
		assertEquals("PACE with the CAN", "9000", terminal.pace(Tr03110.ID_CAN, profile.getCan(), null).statusWord());

		assertEquals("9000", terminal.pace(Tr03110.ID_PIN, profile.getPin(), PaceTerminal.CHAT_AT).statusWord());
		assertEquals(3, pinRetryCounter());
	}

	/** One wrong PIN, then the right one: the counter is back at its full count. */
	@Test
	public void testTheRightPinAfterAWrongOneResetsTheCounter() throws Exception {
		assertEquals("63C2", terminal.pace(Tr03110.ID_PIN, WRONG_PIN, PaceTerminal.CHAT_AT).statusWord());

		assertEquals("9000", terminal.pace(Tr03110.ID_PIN, profile.getPin(), PaceTerminal.CHAT_AT).statusWord());
		assertEquals(3, pinRetryCounter());
	}

	// --- the reader runs PACE (PaceBypassProtocol, Standard Reader) ------------------------------------------

	/** The Standard Reader's pseudo command: PACE with the given password reference and password. */
	private String readerPace(byte passwordReference, String password) {
		String hex = HexString.encode(password.getBytes(StandardCharsets.US_ASCII));
		int length = password.length();
		String data = "8301" + String.format("%02X", passwordReference) + "92" + String.format("%02X", length) + hex;
		return statusWord("FF860000" + String.format("%02X", data.length() / 2) + data);
	}

	private void suspendWithReader() {
		assertEquals("first wrong PIN", "63C2", readerPace(Tr03110.ID_PIN, WRONG_PIN));
		assertEquals("second wrong PIN", "63C1", readerPace(Tr03110.ID_PIN, WRONG_PIN));
		assertEquals(1, pinRetryCounter());
	}

	/**
	 * One wrong PIN, then the right one, through the reader. The reset after the correct PIN must not answer 6FFF.
	 * The reader runs PACE in one command, so the mechanism "PACE with the PIN running" is not yet in effect at that
	 * point, and the reset must not depend on the access conditions of RESET RETRY COUNTER.
	 */
	@Test
	public void testTheRightPinAfterAWrongOneResetsTheCounterOnTheReaderPath() {
		assertEquals("63C2", readerPace(Tr03110.ID_PIN, WRONG_PIN));

		assertEquals("9000", readerPace(Tr03110.ID_PIN, profile.getPin()));
		assertEquals(3, pinRetryCounter());
		assertEquals("what a terminal reads", "9000", statusWord(MSE_SET_AT_PIN));
	}

	@Test
	public void testAWrongPinOnTheSuspendedPinIsRejectedByTheReaderPath() {
		suspendWithReader();

		for (int attempt = 1; attempt <= 3; attempt++) {
			assertEquals("attempt " + attempt, "6985", readerPace(Tr03110.ID_PIN, WRONG_PIN));
			assertEquals("attempt " + attempt + ": the counter changed", 1, pinRetryCounter());
			assertEquals("attempt " + attempt + ": what a terminal reads", "63C1", statusWord(MSE_SET_AT_PIN));
		}
	}

	@Test
	public void testTheRightPinOnTheSuspendedPinIsRejectedByTheReaderPath() {
		suspendWithReader();

		assertEquals("6985", readerPace(Tr03110.ID_PIN, profile.getPin()));
		assertEquals(1, pinRetryCounter());
	}

	@Test
	public void testAWrongPinAfterTheCanBlocksThePinOnTheReaderPath() {
		suspendWithReader();
		assertEquals("PACE with the CAN", "9000", readerPace(Tr03110.ID_CAN, profile.getCan()));

		assertEquals("63C0", readerPace(Tr03110.ID_PIN, WRONG_PIN));
		assertEquals(0, pinRetryCounter());
	}

	@Test
	public void testTheRightPinAfterTheCanResetsTheCounterOnTheReaderPath() {
		suspendWithReader();
		assertEquals("PACE with the CAN", "9000", readerPace(Tr03110.ID_CAN, profile.getCan()));

		assertEquals("9000", readerPace(Tr03110.ID_PIN, profile.getPin()));
		assertEquals(3, pinRetryCounter());
	}
}
