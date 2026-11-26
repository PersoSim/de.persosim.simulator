package de.persosim.simulator.protocols.pin;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.HashMap;

import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.apdu.CommandApduFactory;
import de.persosim.simulator.cardobjects.AuthObjectIdentifier;
import de.persosim.simulator.cardobjects.ChangeablePasswordAuthObject;
import de.persosim.simulator.cardobjects.Iso7816LifeCycleState;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.exception.LifeCycleChangeException;
import de.persosim.simulator.processing.ProcessingData;
import de.persosim.simulator.protocols.Oid;
import de.persosim.simulator.protocols.RoleOid;
import de.persosim.simulator.protocols.Tr03110;
import de.persosim.simulator.protocols.pace.Pace;
import de.persosim.simulator.protocols.pace.TestCardStateAccessor;
import de.persosim.simulator.protocols.ta.Authorization;
import de.persosim.simulator.protocols.ta.CertificateRole;
import de.persosim.simulator.protocols.ta.RelativeAuthorization;
import de.persosim.simulator.protocols.ta.TerminalAuthenticationMechanism;
import de.persosim.simulator.protocols.ta.TerminalType;
import de.persosim.simulator.seccondition.OrSecCondition;
import de.persosim.simulator.seccondition.PaceWithPasswordRunningSecurityCondition;
import de.persosim.simulator.seccondition.PaceWithPasswordSecurityCondition;
import de.persosim.simulator.seccondition.SecCondition;
import de.persosim.simulator.seccondition.TaSecurityCondition;
import de.persosim.simulator.secstatus.AuthorizationStore;
import de.persosim.simulator.secstatus.EffectiveAuthorizationMechanism;
import de.persosim.simulator.secstatus.PaceMechanism;
import de.persosim.simulator.secstatus.SecStatus;
import de.persosim.simulator.secstatus.SecStatus.SecContext;
import de.persosim.simulator.secstatus.SecStatusMechanismUpdatePropagation;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.utils.BitField;
import de.persosim.simulator.utils.HexString;

public class PinProtocolTest extends PersoSimTestCase implements Tr03110 {
	/** Initial value of the PUK's reset retry counter, as the profiles that ship one use it. */
	private static final int PUK_USES = 10;

	TestCardStateAccessor testCardStateAccessor;
	MasterFile mf;
	SecStatus secStatus;

	TestAuthObject pinObject;
	/** The PUK with its own reset retry counter, i.e. how often it may still be used. */
	ChangeablePasswordAuthObject pukObject;
	PinProtocol protocol;

	TerminalAuthenticationMechanism taMechanismIs;
	TerminalAuthenticationMechanism taMechanismAt;
	EffectiveAuthorizationMechanism authMechanismAtPinMgmt;

	@Before
	public void setUp() throws AccessDeniedException {
		mf = new MasterFile();
		testCardStateAccessor = new TestCardStateAccessor(mf);
		secStatus = new SecStatus();
		protocol = new PinProtocol();
		protocol.setCardStateAccessor(testCardStateAccessor);

		TaSecurityCondition pinManagementCondition = new TaSecurityCondition(TerminalType.AT,
				new RelativeAuthorization(CertificateRole.TERMINAL, new BitField(38).flipBit(5)));

		pinObject = createPinObject(pinManagementCondition);
		mf.addChild(pinObject);
		pinObject.setSecStatus(secStatus);
		pinObject.updateLifeCycleState(Iso7816LifeCycleState.OPERATIONAL_ACTIVATED);

		// A PUK as the character-set profiles ship it: with a reset retry counter of its own.
		pukObject = new ChangeablePasswordAuthObject(new AuthObjectIdentifier(ID_PUK), "9876543210".getBytes(), "PUK",
				10, 10, SecCondition.DENIED, SecCondition.DENIED, PUK_USES);
		mf.addChild(pukObject);
		pukObject.setSecStatus(secStatus);

		taMechanismIs = new TerminalAuthenticationMechanism(new byte[] { 1, 2, 3 }, TerminalType.IS, new ArrayList<>(),
				new byte[] { 1, 2, 3 }, new byte[] { 1, 2, 3 }, "test", null);
		taMechanismAt = new TerminalAuthenticationMechanism(new byte[] { 1, 2, 3 }, TerminalType.AT, new ArrayList<>(),
				new byte[] { 1, 2, 3 }, new byte[] { 1, 2, 3 }, "test", null);

		HashMap<Oid, Authorization> authorizations = new HashMap<>();
		authorizations.put(RoleOid.id_AT, new RelativeAuthorization(new BitField(40).flipBit(5)));
		AuthorizationStore authStore = new AuthorizationStore(authorizations);
		authMechanismAtPinMgmt = new EffectiveAuthorizationMechanism(authStore);

	}

	/** @return a PIN object as {@link #setUp()} builds it, a fresh one per MasterFile it is added to */
	private static TestAuthObject createPinObject(TaSecurityCondition pinManagementCondition) {
		return new TestAuthObject(new AuthObjectIdentifier(ID_PIN), "111111".getBytes(), "PIN", 6, 6, 3,
				pinManagementCondition,
				new OrSecCondition(new PaceWithPasswordSecurityCondition("PIN"),
						new PaceWithPasswordSecurityCondition("PUK")),
				new PaceWithPasswordSecurityCondition("PUK"), new PaceWithPasswordRunningSecurityCondition("PIN"), 10);
	}

	/**
	 * Positive test case. Send verify APDU to the simulator and receives a 63Cx
	 * where x stands for the number of left retries.
	 */
	@Test
	public void testProcessCommandVerifyPassword() {
		// select Apdu
		ProcessingData processingData = new ProcessingData();
		byte[] apduBytes = HexString.toByteArray("00200003");
		processingData.updateCommandApdu(this, "select file APDU", CommandApduFactory.createCommandApdu(apduBytes));

		// call mut
		protocol.process(processingData);

		// check results
		assertEquals("Statusword", SW_63C3_COUNTER_IS_3, processingData.getResponseApdu().getStatusWord());
		assertEquals("RetryCounterValue", 3, pinObject.getRetryCounterCurrentValue());
	}

	/**
	 * Negative test case. Send verify apdu to the simulator but the PinObject is
	 * null
	 */
	@Test
	public void testProcessCommandVerifyPassword_PasswordObjectIsNull() {
		// prepare the environment
		mf = new MasterFile(); // use empty MF
		testCardStateAccessor.setMf(mf);

		// select Apdu
		ProcessingData processingData = new ProcessingData();
		byte[] apduBytes = HexString.toByteArray("00200003");
		processingData.updateCommandApdu(this, "select file APDU", CommandApduFactory.createCommandApdu(apduBytes));

		// call mut
		protocol.process(processingData);

		// check results
		assertEquals("Statusword", SW_6984_REFERENCE_DATA_NOT_USABLE, processingData.getResponseApdu().getStatusWord());
	}

	/**
	 * Positive test case. Send changePin APDU to the simulator and receives a 9000
	 * if the PIN was successfully changed.
	 */
	@Test
	public void testProcessCommandChangePassword() {
		// prepare the environment
		secStatus.updateMechanisms(new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION,
				new PaceMechanism(Pace.id_PACE_ECDH_GM_AES_CBC_CMAC_128, pinObject, null, null, null, null)));

		// select Apdu
		ProcessingData processingData = new ProcessingData();
		byte[] apduBytes = HexString.toByteArray("002C020306323232323232");
		processingData.updateCommandApdu(this, "select file APDU", CommandApduFactory.createCommandApdu(apduBytes));

		// call mut
		protocol.process(processingData);

		// check results
		assertEquals("Statusword", SW_9000_NO_ERROR, processingData.getResponseApdu().getStatusWord());
		assertArrayEquals("Password", "222222".getBytes(), pinObject.getPassword());
	}

	/**
	 * Negative test case. Send changePin APDU to the simulator and receives a 6984
	 * because the object has no retry counter.
	 */
	@Test
	public void testProcessCommandChangePassword_NoRetryCounter() {
		// select Apdu
		ProcessingData processingData = new ProcessingData();
		byte[] apduBytes = HexString.toByteArray("002C020306313432353336");
		processingData.updateCommandApdu(this, "select file APDU", CommandApduFactory.createCommandApdu(apduBytes));

		// call mut
		protocol.process(processingData);

		// check results
		assertEquals("Statusword", SW_6982_SECURITY_STATUS_NOT_SATISFIED,
				processingData.getResponseApdu().getStatusWord());
		assertArrayEquals("Password", "111111".getBytes(), pinObject.getPassword());
	}

	/**
	 * Negative test case. Send changePin APDU with no pin to the simulator (tlvData
	 * is empty) and receives 6A80.
	 */
	@Test
	public void testProcessCommandChangePassword_EmptyPassword() {
		// select Apdu
		ProcessingData processingData = new ProcessingData();
		byte[] apduBytes = HexString.toByteArray("002C0203");
		processingData.updateCommandApdu(this, "select file APDU", CommandApduFactory.createCommandApdu(apduBytes));

		// call mut
		protocol.process(processingData);

		// check results
		assertEquals("Statusword", SW_6A80_WRONG_DATA, processingData.getResponseApdu().getStatusWord());
		assertArrayEquals("Password", "111111".getBytes(), pinObject.getPassword());
	}

	/**
	 * Positive test case. Send apdu to unblock PIN and receives 9000
	 */
	@Test
	public void testProcessCommandUnblockPassword_PasswordBlocked() {
		// prepare the environment
		pinObject.setRetryCounterCurrentValue(0);
		secStatus.updateMechanisms(new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, taMechanismAt));
		secStatus.updateMechanisms(
				new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, authMechanismAtPinMgmt));

		// select Apdu
		ProcessingData processingData = new ProcessingData();
		byte[] apduBytes = HexString.toByteArray("002C0303");
		processingData.updateCommandApdu(this, "select file APDU", CommandApduFactory.createCommandApdu(apduBytes));

		// call mut
		protocol.process(processingData);

		// check results
		assertEquals("Statusword is 9000", SW_9000_NO_ERROR, processingData.getResponseApdu().getStatusWord());
		assertEquals("RetryCounterValue", 3, pinObject.getRetryCounterCurrentValue());
	}

	/**
	 * Negative test case. Send apdu to unblock PIN but the PIN is already unblocked
	 * (retry counter is 3).
	 */
	@Test
	public void testProcessCommandUnblockPassword_PasswordUnblocked() {
		// prepare the environment
		secStatus.updateMechanisms(new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, taMechanismAt));
		secStatus.updateMechanisms(
				new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, authMechanismAtPinMgmt));

		// select Apdu
		ProcessingData processingData = new ProcessingData();
		byte[] apduBytes = HexString.toByteArray("002C0303");
		processingData.updateCommandApdu(this, "select file APDU", CommandApduFactory.createCommandApdu(apduBytes));

		// call mut
		protocol.process(processingData);

		// check results
		assertEquals("Statusword", SW_9000_NO_ERROR, processingData.getResponseApdu().getStatusWord());
		assertEquals("RetryCounterValue", 3, pinObject.getRetryCounterCurrentValue());
	}

	/**
	 * Positive test case. Send apdu to activate the PIN and receives a 9000.
	 *
	 * @throws SecurityException
	 * @throws NoSuchFieldException
	 * @throws IllegalAccessException
	 * @throws IllegalArgumentException
	 * @throws LifeCycleChangeException
	 */
	@Test
	public void testProcessCommandActivatePassword()
			throws IllegalArgumentException, IllegalAccessException, NoSuchFieldException, SecurityException {
		// prepare the environment
		pinObject.setLifeCycleState(Iso7816LifeCycleState.OPERATIONAL_DEACTIVATED);
		secStatus.updateMechanisms(new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, taMechanismAt));
		secStatus.updateMechanisms(
				new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, authMechanismAtPinMgmt));

		// select Apdu
		ProcessingData processingData = new ProcessingData();
		byte[] apduBytes = HexString.toByteArray("00441003");
		processingData.updateCommandApdu(this, "select file APDU", CommandApduFactory.createCommandApdu(apduBytes));

		// call mut
		protocol.process(processingData);

		// check results
		assertEquals("Statusword", SW_9000_NO_ERROR, processingData.getResponseApdu().getStatusWord());

		assertEquals("Lifecycle", Iso7816LifeCycleState.OPERATIONAL_ACTIVATED, pinObject.getLifeCycleState());
	}

	/**
	 * Positive test case. Send apdu to deactivate the PIN an receives a 9000.
	 *
	 * @throws AccessDeniedException
	 */
	@Test
	public void testProcessCommandDeactivatePassword() {
		// prepare the environment
		secStatus.updateMechanisms(new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, taMechanismAt));
		secStatus.updateMechanisms(
				new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, authMechanismAtPinMgmt));

		// select Apdu
		ProcessingData processingData = new ProcessingData();
		byte[] apduBytes = HexString.toByteArray("00041003");
		processingData.updateCommandApdu(this, "select file APDU", CommandApduFactory.createCommandApdu(apduBytes));

		// call mut
		protocol.process(processingData);

		// check results
		assertEquals("Statusword", SW_9000_NO_ERROR, processingData.getResponseApdu().getStatusWord());
		assertEquals("Lifecycle", Iso7816LifeCycleState.OPERATIONAL_DEACTIVATED, pinObject.getLifeCycleState());
	}

	/**
	 * Negative test case. Send apdu to deactivate the Pin but Pin management rights
	 * from TA are required to perform the deactivate.
	 */
	@Test
	public void testProcessCommandDeactivatePassword_SecStatusNotSatisfied() {
		// select Apdu
		ProcessingData processingData = new ProcessingData();
		byte[] apduBytes = HexString.toByteArray("00041003");
		processingData.updateCommandApdu(this, "select file APDU", CommandApduFactory.createCommandApdu(apduBytes));

		// call mut
		protocol.process(processingData);

		// check results
		assertEquals("Statusword", SW_6982_SECURITY_STATUS_NOT_SATISFIED,
				processingData.getResponseApdu().getStatusWord());
	}

	/**
	 * Positive test case. Send apdu to unblock PIN, reset retry counter and
	 * receives 9000
	 */
	@Test
	public void testProcessCommandUnblockPassword_PasswordBlocked_ResetRetryCounterGreaterThanZero() {
		// prepare the environment
		pinObject.setRetryCounterCurrentValue(0);
		int resetRetryCounter = 1;
		pinObject.setResetRetryCounterCurrentValue(resetRetryCounter);
		secStatus.updateMechanisms(new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, taMechanismAt));
		secStatus.updateMechanisms(
				new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, authMechanismAtPinMgmt));

		// select Apdu
		ProcessingData processingData = new ProcessingData();
		byte[] apduBytes = HexString.toByteArray("002C0303");
		processingData.updateCommandApdu(this, "select file APDU", CommandApduFactory.createCommandApdu(apduBytes));

		// call mut
		protocol.process(processingData);

		// check results
		assertEquals("Statusword is 9000", SW_9000_NO_ERROR, processingData.getResponseApdu().getStatusWord());
		assertEquals("ResetRetryCounterValue", (resetRetryCounter - 1), pinObject.getResetRetryCounterCurrentValue());
		pinObject.setResetRetryCounterCurrentValue(10);
	}

	/**
	 * Negative test case. Send apdu to unblock PIN, reset retry counter, but reset
	 * retry counter equals already 0: refused with 6982, which a terminal reads as "PUK used up" (6900 would be
	 * an unexpected status word to the AusweisApp).
	 */
	@Test
	public void testProcessCommandUnblockPassword_PasswordBlocked_ResetRetryCounterZero() {
		// prepare the environment
		int resetRetryCounter = 0;
		pinObject.setRetryCounterCurrentValue(0);
		pinObject.setResetRetryCounterCurrentValue(resetRetryCounter);
		secStatus.updateMechanisms(new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, taMechanismAt));
		secStatus.updateMechanisms(
				new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, authMechanismAtPinMgmt));

		// select Apdu
		ProcessingData processingData = new ProcessingData();
		byte[] apduBytes = HexString.toByteArray("002C0303");
		processingData.updateCommandApdu(this, "select file APDU", CommandApduFactory.createCommandApdu(apduBytes));

		// call mut
		protocol.process(processingData);

		// check results
		assertEquals("Statusword", SW_6982_SECURITY_STATUS_NOT_SATISFIED, processingData.getResponseApdu().getStatusWord());
		assertEquals("ResetRetryCounterValue", resetRetryCounter, pinObject.getResetRetryCounterCurrentValue());
		pinObject.setResetRetryCounterCurrentValue(10);
	}


	@Test
	public void testProcessCommandChangePassword_ResetRetryCounterZero() {
		// prepare the environment
		int resetRetryCounter = 0;
		pinObject.setResetRetryCounterCurrentValue(resetRetryCounter);
		secStatus.updateMechanisms(new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION,
				new PaceMechanism(Pace.id_PACE_ECDH_GM_AES_CBC_CMAC_128, pinObject, null, null, null, null)));

		// select Apdu
		ProcessingData processingData = new ProcessingData();
		byte[] apduBytes = HexString.toByteArray("002C020306323232323232");
		processingData.updateCommandApdu(this, "select file APDU", CommandApduFactory.createCommandApdu(apduBytes));

		// call mut
		protocol.process(processingData);

		// check results
		assertEquals("Statusword", SW_6900_COMMAND_NOT_ALLOWED, processingData.getResponseApdu().getStatusWord());
		assertEquals("ResetRetryCounterValue", resetRetryCounter, pinObject.getResetRetryCounterCurrentValue());
		pinObject.setResetRetryCounterCurrentValue(10);
	}


	/**
	 * A successful unblocking counts the reset counter down by one. The Credential Status of the running
	 * simulation shows this counter (BSI TR-03127, 3.5.5).
	 */
	@Test
	public void testUnblockPasswordConsumesOnePukUse() {
		pinObject.setRetryCounterCurrentValue(0);
		secStatus.updateMechanisms(new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, taMechanismAt));
		secStatus.updateMechanisms(
				new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, authMechanismAtPinMgmt));
		ProcessingData processingData = new ProcessingData();
		processingData.updateCommandApdu(this, "unblock PIN APDU",
				CommandApduFactory.createCommandApdu(HexString.toByteArray("002C0303")));

		protocol.process(processingData);

		assertEquals("Statusword", SW_9000_NO_ERROR, processingData.getResponseApdu().getStatusWord());
		assertEquals("PUK reset retry counter", PUK_USES - 1, pukObject.getResetRetryCounterCurrentValue());
		assertEquals("RetryCounterValue", 3, pinObject.getRetryCounterCurrentValue());
	}

	/**
	 * An unblocking that is refused costs nothing: here the terminal lacks the right to manage the PIN, so the
	 * card answers 6982, and the reset counter must stay where it was. Counting it down before the
	 * unblocking is attempted would let a refused unblocking use one up.
	 */
	@Test
	public void testARefusedUnblockingCostsNothing() {
		pinObject.setRetryCounterCurrentValue(0);
		ProcessingData processingData = new ProcessingData();
		processingData.updateCommandApdu(this, "unblock PIN APDU",
				CommandApduFactory.createCommandApdu(HexString.toByteArray("002C0303")));

		protocol.process(processingData);

		assertEquals("Statusword", SW_6982_SECURITY_STATUS_NOT_SATISFIED, processingData.getResponseApdu().getStatusWord());
		assertEquals("a refused unblocking must not be counted", PUK_USES, pukObject.getResetRetryCounterCurrentValue());
		assertEquals("nor on the PIN's own reset counter", 10, pinObject.getResetRetryCounterCurrentValue());
		assertEquals("the PIN stays blocked", 0, pinObject.getRetryCounterCurrentValue());
	}

	/**
	 * A used-up PUK cannot unblock: the command is refused with 6982 and the PIN stays blocked. The
	 * AusweisApp recognises 6982 as "PUK used up" (it accepts 6982 and 6984 there; 6900 is an unexpected
	 * status word to it).
	 */
	@Test
	public void testUnblockPasswordWithAUsedUpPuk() {
		pinObject.setRetryCounterCurrentValue(0);
		pukObject.setResetRetryCounterCurrentValue(0);
		secStatus.updateMechanisms(new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, taMechanismAt));
		secStatus.updateMechanisms(
				new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, authMechanismAtPinMgmt));
		ProcessingData processingData = new ProcessingData();
		processingData.updateCommandApdu(this, "unblock PIN APDU",
				CommandApduFactory.createCommandApdu(HexString.toByteArray("002C0303")));

		protocol.process(processingData);

		assertEquals("Statusword", SW_6982_SECURITY_STATUS_NOT_SATISFIED, processingData.getResponseApdu().getStatusWord());
		assertEquals("PUK reset retry counter", 0, pukObject.getResetRetryCounterCurrentValue());
		assertEquals("the PIN was unblocked anyway", 0, pinObject.getRetryCounterCurrentValue());
	}

	/** A PUK without a reset retry counter (as most profiles build it) is not touched at all. */
	@Test
	public void testUnblockPasswordWithoutAPukCounter() throws Exception {
		// A tree of its own: the objects of setUp() already carry a security status and cannot be re-parented.
		mf = new MasterFile();
		testCardStateAccessor.setMf(mf);
		TestAuthObject pin = createPinObject(new TaSecurityCondition(TerminalType.AT,
				new RelativeAuthorization(CertificateRole.TERMINAL, new BitField(38).flipBit(5))));
		mf.addChild(pin);
		pin.setSecStatus(secStatus);
		pin.updateLifeCycleState(Iso7816LifeCycleState.OPERATIONAL_ACTIVATED);
		ChangeablePasswordAuthObject pukWithoutCounter = new ChangeablePasswordAuthObject(
				new AuthObjectIdentifier(ID_PUK), "9876543210".getBytes(), "PUK", 10, 10, SecCondition.DENIED,
				SecCondition.DENIED);
		mf.addChild(pukWithoutCounter);
		pin.setRetryCounterCurrentValue(0);
		secStatus.updateMechanisms(new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, taMechanismAt));
		secStatus.updateMechanisms(
				new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, authMechanismAtPinMgmt));
		ProcessingData processingData = new ProcessingData();
		processingData.updateCommandApdu(this, "unblock PIN APDU",
				CommandApduFactory.createCommandApdu(HexString.toByteArray("002C0303")));

		protocol.process(processingData);

		assertEquals("Statusword", SW_9000_NO_ERROR, processingData.getResponseApdu().getStatusWord());
		assertFalse("the PUK must not get a counter", pukWithoutCounter.isResetRetryCounterAvailable());
		assertEquals("RetryCounterValue", 3, pin.getRetryCounterCurrentValue());
	}

	/**
	 * Commands with other parameters, another instruction or a proprietary class are left to the other
	 * protocols: no response.
	 */
	@Test
	public void testNotApplicableCommands() {
		for (String apdu : new String[] { "002C0103", "00440003", "00040003", "00CA0000", "802C0203" }) {
			ProcessingData processingData = new ProcessingData();
			processingData.updateCommandApdu(this, "not applicable APDU", CommandApduFactory.createCommandApdu(HexString.toByteArray(apdu)));

			protocol.process(processingData);

			assertNull(apdu, processingData.getResponseApdu());
		}
	}

	@Test
	public void testPasswordObjectNotFound() {
		protocol.setCardStateAccessor(new TestCardStateAccessor(new MasterFile()));
		for (String apdu : new String[] { "00441003", "00041003", "002C0303" }) {
			ProcessingData processingData = new ProcessingData();
			processingData.updateCommandApdu(this, "APDU for a missing password", CommandApduFactory.createCommandApdu(HexString.toByteArray(apdu)));

			protocol.process(processingData);

			assertEquals(apdu, SW_6984_REFERENCE_DATA_NOT_USABLE, processingData.getResponseApdu().getStatusWord());
		}
	}
}
