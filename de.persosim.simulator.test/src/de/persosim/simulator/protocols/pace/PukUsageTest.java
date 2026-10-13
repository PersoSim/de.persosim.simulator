package de.persosim.simulator.protocols.pace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.nio.charset.StandardCharsets;

import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.apdu.CommandApduFactory;
import de.persosim.simulator.cardobjects.AuthObjectIdentifier;
import de.persosim.simulator.cardobjects.ChangeablePasswordAuthObject;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.platform.Iso7816;
import de.persosim.simulator.processing.ProcessingData;
import de.persosim.simulator.protocols.Tr03110;
import de.persosim.simulator.seccondition.SecCondition;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.utils.HexString;

/**
 * Entering the PUK at PACE costs nothing. The reset counter (the value the Credential Status of a running simulation
 * shows as "Reset Counter") says how often the PIN may still be unblocked with the PUK, and only a successful
 * unblocking counts (BSI TR-03127, 3.5.5: "Der PUK selbst hat keinen Fehlbedienungszähler"). A wrong PUK is therefore
 * only a mismatch, also when the counter is at 0.
 * <p>
 * The APDUs are the ones a Standard Reader produces: the reader performs PACE itself, so the card sees the pseudo
 * command {@code FF 86} of {@link PaceBypassProtocol} carrying the password identifier (tag 83) and the entered value
 * (tag 92). The other PACE path, where the terminal runs the real protocol, shares the decision
 * {@link AbstractPaceProtocol#getMutualAuthenticatePukResponsePaceFailed}, which is checked directly.
 */
public class PukUsageTest extends PersoSimTestCase {

	/** What every profile offered on the Profile Selection page starts with. */
	private static final int PUK_USES = 10;
	private static final String PUK = "9876543210";
	/** The command a Standard Reader sends: PACE with the PUK (tag 83 = 4) and the entered value. */
	private static final String WRONG_PUK_APDU = "FF 86 00 00 0F 83 01 04 92 0A 30 30 30 30 30 30 30 30 30 30";
	private static final String CORRECT_PUK_APDU = "FF 86 00 00 0F 83 01 04 92 0A 39 38 37 36 35 34 33 32 31 30";

	private MasterFile testMf;
	private PaceBypassProtocol paceProtocol;

	@Before
	public void setUp() {
		testMf = new TestMasterFile();
		paceProtocol = new PaceBypassProtocol();
		paceProtocol.setCardStateAccessor(new TestCardStateAccessor(testMf));
	}

	/** A wrong PUK is answered as a mismatch and costs nothing. */
	@Test
	public void testAWrongPukCostsNothing() throws Exception {
		ChangeablePasswordAuthObject puk = puk(PUK_USES);

		assertEquals("a wrong PUK is a mismatch", "6300", statusWord(WRONG_PUK_APDU));
		assertEquals("a wrong PUK must not be counted", PUK_USES, puk.getResetRetryCounterCurrentValue());
	}

	/** However often the PUK is entered wrongly, nothing is counted: the PUK has no retry counter. */
	@Test
	public void testAnyNumberOfWrongPuksCostsNothing() throws Exception {
		ChangeablePasswordAuthObject puk = puk(PUK_USES);

		for (int attempt = 1; attempt <= 2 * PUK_USES; attempt++) {
			assertEquals("attempt " + attempt + " is a mismatch", "6300", statusWord(WRONG_PUK_APDU));
		}
		assertEquals("wrong PUKs must not be counted", PUK_USES, puk.getResetRetryCounterCurrentValue());
	}

	/**
	 * A wrong PUK once the counter is at 0 is still answered with the plain mismatch, and the counter stays at 0. The
	 * card does not answer 6983: a terminal running PACE accepts only 9000, 63C2, 63C1, 63C0 and 6300 for Mutual
	 * Authenticate, and the AusweisApp reported 6983 as a protocol error. A used-up PUK shows in the Reset Retry
	 * Counter after a successful PACE (PinProtocolTest).
	 */
	@Test
	public void testAnExhaustedPukIsAnsweredAsAMismatch() throws Exception {
		ChangeablePasswordAuthObject puk = puk(0);

		assertEquals("a wrong PUK is a mismatch, also when the PUK is used up", "6300",
				statusWord(WRONG_PUK_APDU));
		assertEquals("the counter must not go below 0", 0, puk.getResetRetryCounterCurrentValue());
	}

	/**
	 * A PUK without such a counter (the reference card DefaultPersoGt keeps one) has nothing to use up, and the answer
	 * is the plain mismatch.
	 */
	@Test
	public void testAPukWithoutACounterIsUnaffected() throws Exception {
		ChangeablePasswordAuthObject puk = new ChangeablePasswordAuthObject(
				new AuthObjectIdentifier(Tr03110.ID_PUK), PUK.getBytes(StandardCharsets.UTF_8), "PUK", 10, 10,
				SecCondition.DENIED, SecCondition.DENIED);
		testMf.addChild(puk);

		assertFalse("this PUK has no counter", puk.isResetRetryCounterAvailable());
		assertEquals("a wrong PUK is a mismatch", "6300", statusWord(WRONG_PUK_APDU));
	}

	/**
	 * PACE itself does not consume the correct PUK, but the unblocking that follows does (Reset Retry Counter,
	 * see the PIN protocol), so a successful entry must not be counted twice.
	 */
	@Test
	public void testTheCorrectPukIsNotUsedUpByPaceItself() throws Exception {
		ChangeablePasswordAuthObject puk = puk(PUK_USES);

		assertEquals("the correct PUK is accepted", "9000", statusWord(CORRECT_PUK_APDU));
		assertEquals("PACE must not consume a use of its own", PUK_USES, puk.getResetRetryCounterCurrentValue());
	}

	/**
	 * The same decision on the other PACE path, where the terminal runs the protocol itself: the shared helper
	 * answers the plain mismatch and counts nothing, with uses left as with none.
	 */
	@Test
	public void testTheSharedDecisionOfTheRealPaceProtocol() throws Exception {
		ChangeablePasswordAuthObject puk = puk(1);

		assertEquals("the mismatch while a use is left", Iso7816.SW_6300_AUTHENTICATION_FAILED,
				AbstractPaceProtocol.getMutualAuthenticatePukResponsePaceFailed(puk, "PACE").getStatusWord());
		assertEquals("nothing is counted", 1, puk.getResetRetryCounterCurrentValue());

		ChangeablePasswordAuthObject usedUp = new ChangeablePasswordAuthObject(
				new AuthObjectIdentifier(Tr03110.ID_PUK), PUK.getBytes(StandardCharsets.UTF_8), "PUK", 10, 10,
				SecCondition.DENIED, SecCondition.DENIED, 0);
		assertEquals("the mismatch with none left", Iso7816.SW_6300_AUTHENTICATION_FAILED,
				AbstractPaceProtocol.getMutualAuthenticatePukResponsePaceFailed(usedUp, "PACE").getStatusWord());
		assertEquals("the counter stays at 0", 0, usedUp.getResetRetryCounterCurrentValue());
	}

	/**
	 * @param uses the PUK's remaining uses
	 * @return the card's PUK object, already part of the test MasterFile
	 */
	private ChangeablePasswordAuthObject puk(int uses) throws Exception {
		ChangeablePasswordAuthObject puk = new ChangeablePasswordAuthObject(
				new AuthObjectIdentifier(Tr03110.ID_PUK), PUK.getBytes(StandardCharsets.UTF_8), "PUK", 10, 10,
				SecCondition.DENIED, SecCondition.DENIED, uses);
		testMf.addChild(puk);
		return puk;
	}

	/**
	 * @param apdu the command to send to the card
	 * @return the status word the card answered with, as four hex digits
	 */
	private String statusWord(String apdu) {
		ProcessingData processingData = new ProcessingData();
		processingData.updateCommandApdu(this, "pseudo pace APDU",
				CommandApduFactory.createCommandApdu(HexString.toByteArray(apdu)));
		paceProtocol.process(processingData);
		return HexString.hexifyShort(processingData.getResponseApdu().getStatusWord());
	}
}
