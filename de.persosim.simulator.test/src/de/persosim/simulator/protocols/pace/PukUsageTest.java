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
 * What using the PUK costs. The PUK's reset retry counter says how often the PUK may still be used (the value the
 * Credential Status of a running simulation shows as "Reset Counter"), and every attempt uses one up, a wrong PUK
 * included. Only this way is the state reached in which the PIN cannot be unblocked, and the panel reports it when the
 * counter arrives at 0.
 * <p>
 * The APDUs are the ones a Standard Reader produces: the reader performs PACE itself, so the card sees the pseudo
 * command {@code FF 86} of {@link PaceBypassProtocol} carrying the password identifier (tag 83) and the entered value
 * (tag 92). The other PACE path, where the terminal runs the real protocol, shares the decision
 * {@link AbstractPaceProtocol#getMutualAuthenticatePukResponsePaceFailed}, which is checked directly.
 */
public class PukUsageTest extends PersoSimTestCase {

	/** What the profiles that carry one start with, e.g. ProfileNPA12 or the five eAT profiles. */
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

	/** A wrong PUK is answered as a mismatch and uses up one PUK attempt. */
	@Test
	public void testAWrongPukUsesOneUp() throws Exception {
		ChangeablePasswordAuthObject puk = puk(PUK_USES);

		assertEquals("a wrong PUK is a mismatch", "6300", statusWord(WRONG_PUK_APDU));
		assertEquals("the PUK was not used up", PUK_USES - 1, puk.getResetRetryCounterCurrentValue());
	}

	/** Attempt by attempt the counter reaches 0, and the card is then at the end of its life. */
	@Test
	public void testTheCounterCountsDownToZero() throws Exception {
		ChangeablePasswordAuthObject puk = puk(PUK_USES);

		for (int used = 1; used <= PUK_USES; used++) {
			assertEquals("attempt " + used + " is a mismatch", "6300", statusWord(WRONG_PUK_APDU));
			assertEquals("after attempt " + used, PUK_USES - used, puk.getResetRetryCounterCurrentValue());
		}
		assertEquals("the PUK is used up", 0, puk.getResetRetryCounterCurrentValue());
	}

	/**
	 * A used-up PUK cannot be used for anything: the card reports a blocked authentication method, not a mismatch, and
	 * the counter stays at 0 and does not go below it.
	 */
	@Test
	public void testAnExhaustedPukIsBlocked() throws Exception {
		ChangeablePasswordAuthObject puk = puk(0);

		assertEquals("an exhausted PUK is blocked", "6983", statusWord(WRONG_PUK_APDU));
		assertEquals("the counter must not go below 0", 0, puk.getResetRetryCounterCurrentValue());
	}

	/**
	 * Most profiles build the PUK without such a counter. There is then nothing to use up, and the answer is
	 * the plain mismatch it always was.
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
	 * The same decision on the other PACE path, where the terminal runs the protocol itself: the shared
	 * helper decrements while there is something left and reports a blocked authentication method once
	 * there is not.
	 */
	@Test
	public void testTheSharedDecisionOfTheRealPaceProtocol() throws Exception {
		ChangeablePasswordAuthObject puk = puk(1);

		assertEquals("the mismatch while a use is left", Iso7816.SW_6300_AUTHENTICATION_FAILED,
				AbstractPaceProtocol.getMutualAuthenticatePukResponsePaceFailed(puk, "PACE").getStatusWord());
		assertEquals("the use is gone", 0, puk.getResetRetryCounterCurrentValue());
		assertEquals("blocked once the PUK is used up", (short) 0x6983,
				AbstractPaceProtocol.getMutualAuthenticatePukResponsePaceFailed(puk, "PACE").getStatusWord());
		assertEquals("the counter stays at 0", 0, puk.getResetRetryCounterCurrentValue());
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
