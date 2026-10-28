package de.persosim.simulator.protocols.pace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.PersoSim;
import de.persosim.simulator.perso.ProfileNPA01;
import de.persosim.simulator.protocols.Tr03110;
import de.persosim.simulator.protocols.pace.PaceTerminal.Answer;
import de.persosim.simulator.test.PersoSimTestCase;

/**
 * PACE with the CAN after two wrong PINs, the sequence a terminal without a PIN pad runs (the AusweisApp with a
 * Basic Reader, PACE over plain APDUs), driven against a real card with a real terminal side of PACE.
 * <p>
 * A terminal sends a CHAT with the PIN, because the authentication follows PACE with the PIN, and none with the CAN
 * that only resumes the suspended PIN. The card answers Mutual Authenticate with the CAR of its trust point (tag
 * 87) only when a CHAT was sent: TR-03110 makes the CARs part of the answer for the terminal authentication that
 * follows, and the AusweisApp evaluates them. To it, a successful PACE with the CAN and a CAR is a CAN
 * authentication ("CAN allowed"), after which it goes on without asking for the PIN
 * ({@code EstablishPaceChannelOutput::getPaceResult}: {@code OK_CAN_AUTH}, not {@code OK_CAN}).
 * <p>
 * The CHAT, the trust point, the authorizations and the terminal type of a run must therefore not survive into the
 * next run of the same protocol instance: the CAN run would carry the CHAT of the earlier PIN attempt, answer with
 * its CAR and hand the terminal type and rights of that attempt to the security status.
 */
public class CanAfterPinAttemptsTest extends PersoSimTestCase {

	private static final String WRONG_PIN = "999999";
	private static final byte[] CHAT_AT = PaceTerminal.CHAT_AT;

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

	/** The positive control: PACE with the PIN and a CHAT is answered with the CAR of the trust point. */
	@Test
	public void testAPinRunWithAChatAnswersWithTheCar() throws Exception {
		Answer answer = terminal.pace(Tr03110.ID_PIN, profile.getPin(), CHAT_AT);

		assertEquals("PACE with the right PIN", "9000", answer.statusWord());
		assertNotNull("a run with a CHAT has to name the CAR of the trust point", answer.car());
	}

	/** A CAN run without a CHAT on a fresh card answers without a CAR. There is nothing to carry over. */
	@Test
	public void testACanRunWithoutAChatAnswersWithoutACar() throws Exception {
		Answer answer = terminal.pace(Tr03110.ID_CAN, profile.getCan(), null);

		assertEquals("PACE with the right CAN", "9000", answer.statusWord());
		assertNull("a run without a CHAT must not name a CAR", answer.car());
	}

	/**
	 * The reported scenario: two wrong PINs with a CHAT (63C2, 63C1, after which the PIN is suspended), then
	 * the right CAN without one. That CAN run resumes the PIN and must not look like an authentication with the CAN.
	 */
	@Test
	public void testTheCanAfterTwoWrongPinsDoesNotCarryTheChatOfThePinRuns() throws Exception {
		assertEquals("first wrong PIN", "63C2", terminal.pace(Tr03110.ID_PIN, WRONG_PIN, CHAT_AT).statusWord());
		assertEquals("second wrong PIN", "63C1", terminal.pace(Tr03110.ID_PIN, WRONG_PIN, CHAT_AT).statusWord());

		Answer can = terminal.pace(Tr03110.ID_CAN, profile.getCan(), null);

		assertEquals("PACE with the right CAN", "9000", can.statusWord());
		assertNull("the CAN run answered with the CAR of the earlier PIN run. A terminal takes that for an"
				+ " authentication with the CAN and skips the third PIN", can.car());
	}

	/**
	 * The terminal's next step once the CAN run is recognised as a resume: the third PIN, with the CHAT. The PIN is
	 * temporarily resumed by the CAN, so the card warns at MSE:Set AT (63C1) and accepts the right PIN. This run is
	 * the authentication, and it names the CAR.
	 */
	@Test
	public void testTheThirdPinAfterTheCanIsTheAuthentication() throws Exception {
		terminal.pace(Tr03110.ID_PIN, WRONG_PIN, CHAT_AT);
		terminal.pace(Tr03110.ID_PIN, WRONG_PIN, CHAT_AT);
		terminal.pace(Tr03110.ID_CAN, profile.getCan(), null);

		Answer pin = terminal.pace(Tr03110.ID_PIN, profile.getPin(), CHAT_AT);

		assertEquals("PACE with the right PIN after the CAN", "9000", pin.statusWord());
		assertNotNull("the PIN run is the authentication and names the CAR", pin.car());
	}
}
