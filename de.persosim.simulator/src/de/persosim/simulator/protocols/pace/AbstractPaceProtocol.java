package de.persosim.simulator.protocols.pace;

import static de.persosim.simulator.protocols.Tr03110Utils.buildAuthenticationTokenInput;
import static org.globaltester.logging.BasicLogger.log;
import static org.globaltester.logging.BasicLogger.logException;

import java.security.InvalidAlgorithmParameterException;
import java.security.InvalidKeyException;
import java.security.KeyPair;
import java.security.NoSuchAlgorithmException;
import java.security.NoSuchProviderException;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;

import javax.crypto.KeyAgreement;
import javax.crypto.spec.SecretKeySpec;

import org.globaltester.cryptoprovider.Crypto;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.simulator.apdu.ResponseApdu;
import de.persosim.simulator.cardobjects.AuthObjectIdentifier;
import de.persosim.simulator.cardobjects.CardObject;
import de.persosim.simulator.cardobjects.CardObjectIdentifier;
import de.persosim.simulator.cardobjects.CardObjectUtils;
import de.persosim.simulator.cardobjects.DomainParameterSetCardObject;
import de.persosim.simulator.cardobjects.DomainParameterSetIdentifier;
import de.persosim.simulator.cardobjects.Iso7816LifeCycleState;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.cardobjects.OidIdentifier;
import de.persosim.simulator.cardobjects.PasswordAuthObject;
import de.persosim.simulator.cardobjects.PasswordAuthObjectWithRetryCounter;
import de.persosim.simulator.cardobjects.SecInfoObject;
import de.persosim.simulator.cardobjects.TrustPointCardObject;
import de.persosim.simulator.cardobjects.TrustPointIdentifier;
import de.persosim.simulator.cardobjects.TypeIdentifier;
import de.persosim.simulator.crypto.CryptoSupport;
import de.persosim.simulator.crypto.DomainParameterSet;
import de.persosim.simulator.crypto.KeyDerivationFunction;
import de.persosim.simulator.crypto.certificates.PublicKeyReference;
import de.persosim.simulator.exception.CertificateNotParseableException;
import de.persosim.simulator.exception.CryptoException;
import de.persosim.simulator.exception.ProcessingException;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.platform.CardStateAccessor;
import de.persosim.simulator.platform.Iso7816;
import de.persosim.simulator.platform.Iso7816Lib;
import de.persosim.simulator.protocols.AbstractProtocolStateMachine;
import de.persosim.simulator.protocols.Oid;
import de.persosim.simulator.protocols.ProtocolUpdate;
import de.persosim.simulator.protocols.ResponseData;
import de.persosim.simulator.protocols.SecInfoPublicity;
import de.persosim.simulator.protocols.Tr03110;
import de.persosim.simulator.protocols.Tr03110Utils;
import de.persosim.simulator.protocols.ca.ChipAuthenticationMechanism;
import de.persosim.simulator.protocols.ta.Authorization;
import de.persosim.simulator.protocols.ta.CertificateHolderAuthorizationTemplate;
import de.persosim.simulator.protocols.ta.TerminalType;
import de.persosim.simulator.secstatus.AuthorizationStore;
import de.persosim.simulator.secstatus.ConfinedAuthorizationMechanism;
import de.persosim.simulator.secstatus.PaceMechanism;
import de.persosim.simulator.secstatus.PaceUsedPasswordMechanism;
import de.persosim.simulator.secstatus.SecMechanism;
import de.persosim.simulator.secstatus.SecStatus.SecContext;
import de.persosim.simulator.secstatus.SecStatusMechanismUpdatePropagation;
import de.persosim.simulator.secstatus.SessionContextIdMechanism;
import de.persosim.simulator.securemessaging.SmDataProviderTr03110;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;
import de.persosim.simulator.tlv.PrimitiveTlvDataObject;
import de.persosim.simulator.tlv.TlvConstants;
import de.persosim.simulator.tlv.TlvDataObject;
import de.persosim.simulator.tlv.TlvDataObjectContainer;
import de.persosim.simulator.tlv.TlvPath;
import de.persosim.simulator.tlv.TlvTag;
import de.persosim.simulator.tlv.TlvValue;
import de.persosim.simulator.utils.HexString;

/**
 * @author slutters
 *
 */
public abstract class AbstractPaceProtocol extends AbstractProtocolStateMachine implements Pace, TlvConstants
{
	private static final String KEY_IS = " key is ";


	/*--------------------------------------------------------------------------------*/

	public static final short P1P2_C1A4_SET_AT = (short) 0xC1A4;
	public static final short P1P2_81B6_SET_DST = (short) 0x81B6;
	public static final short P1P2_00BE_VERIFY_CERTIFICATE = (short) 0x00BE;
	public static final short P1P2_0000_NO_FURTHER_INFORMATION = (short) 0x0000;

	// values 0x00 - 0x3F are reserved for common COMMAND_X variables
	public static final byte COMMAND_GET_NONCE = (byte) 0x40;
	public static final byte COMMAND_MAP_NONCE = (byte) 0x41;
	public static final byte COMMAND_PERFORM_KEY_AGREEMENT = (byte) 0x42;

	public static final byte APDU_SET_AT = 0;
	public static final byte APDU_GET_NONCE = 1;
	public static final byte APDU_MAP_NONCE = 2;
	public static final byte APDU_PERFORM_KEY_AGREEMENT = 3;
	public static final byte APDU_MUTUAL_AUTHENTICATE = 4;

	/*--------------------------------------------------------------------------------*/

	protected PaceOid paceOid;
	protected Oid prefixOid;
	protected PasswordAuthObject pacePassword;

	protected int paceDomainParameterId;
	protected DomainParameterSet paceDomainParametersUnmapped;
	protected DomainParameterSet paceDomainParametersMapped;

	protected SecureRandom secureRandom;

	protected SecretKeySpec secretKeySpecNonce;
	protected SecretKeySpec secretKeySpecMAC;
	protected SecretKeySpec secretKeySpecENC;
	protected CryptoSupport cryptoSupport;

	protected byte[] piccsPlainNonceS;

	protected KeyPair ephemeralKeyPairPicc;
	protected PublicKey ephemeralPublicKeyPcd;

	protected MappingResult mappingResult;

	protected AuthorizationStore authorizationStore;

	protected TrustPointCardObject trustPoint;
	protected CertificateHolderAuthorizationTemplate usedChat;
	protected Oid terminalTypeOid;
	/*--------------------------------------------------------------------------------*/

	public AbstractPaceProtocol()
	{
		super("PACE"); // Final protocol name has to be set by derived classes
		secureRandom = new SecureRandom();
		prefixOid = Pace.id_PACE;
	}

	/**
	 * @param bytes
	 *            the OID given in the SET AT command
	 * @return the PaceOid helper class to be used by this protocol
	 */
	protected PaceOid getOid(byte[] bytes)
	{
		return new PaceOid(bytes, prefixOid);
	}

	/**
	 * Drops what MSE:Set AT sets only when it carries a CHAT. The protocol instance serves every PACE run of the
	 * card, so without this a run without a CHAT inherits the CHAT of an earlier one: a PACE with the CAN that only
	 * resumes the suspended PIN would answer with the CAR of the trust point (which a terminal reads as an
	 * authentication with the CAN, see the AusweisApp's {@code OK_CAN_AUTH}) and hand the terminal type and the
	 * rights of an earlier PIN attempt to the security status.
	 */
	private void forgetTheChatOfThePreviousRun()
	{
		usedChat = null;
		trustPoint = null;
		authorizationStore = null;
		terminalTypeOid = null;
	}

	/**
	 * This method processes the command APDU SET_AT.
	 */
	@SuppressWarnings("java:S1166") // caught exceptions become the status word of the response
	public void processCommandSetAT()
	{
		forgetTheChatOfThePreviousRun();

		try {
			if (!checkPaceAllowed()) {
				return;
			}

			// get commandDataContainer
			TlvDataObjectContainer commandData = processingData.getCommandApdu().getCommandDataObjectContainer();

			/*
			 * Extract security parameters
			 */

			/* PACE OID */
			/* Check for the PACE OID for itself */
			/* tlvObject will never be null if APDU passed check against APDU specification */
			TlvDataObject tlvObject = commandData.getTlvDataObject(TAG_80);

			try {
				byte[] oidRaw = tlvObject.getValueField();
				paceOid = null;
				if (oidRaw != null && oidRaw.length > 0)
					paceOid = getOid(oidRaw);
				if (paceOid == null) {
					continueProcessing = false;
					log("OID '" + HexString.encode(oidRaw) + "' does not match current protocol with prefix " + prefixOid, LogLevel.DEBUG,
							new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
					return;
				}
			}
			catch (RuntimeException e) {
				ResponseApdu resp = new ResponseApdu(Iso7816.SW_6A80_WRONG_DATA);
				this.processingData.updateResponseAPDU(this, e.getMessage(), resp);
				logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
				/* there is nothing more to be done here */
				return;
			}

			/* PACE password */
			/* Check for the PACE password itself */
			tlvObject = commandData.getTlvDataObject(TAG_83);

			CardObject pwdCandidate = null;
			byte[] valueFieldRaw = tlvObject.getValueField();
			if (valueFieldRaw != null && valueFieldRaw.length > 0)
				pwdCandidate = CardObjectUtils.getSpecificChild(cardState.getMasterFile(), new AuthObjectIdentifier(tlvObject.getValueField()));
			if (pwdCandidate instanceof PasswordAuthObject) {
				pacePassword = (PasswordAuthObject) pwdCandidate;
				log("selected password is: " + getPasswordName(), LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			}
			else {
				ResponseApdu resp = new ResponseApdu(Iso7816.SW_6A88_REFERENCE_DATA_NOT_FOUND);
				this.processingData.updateResponseAPDU(this, "no fitting authentication object found", resp);
				/* there is nothing more to be done here */
				return;
			}

			PaceUsedPasswordMechanism paceUsedPasswordMechanism = new PaceUsedPasswordMechanism(pacePassword);
			processingData.addUpdatePropagation(this, protocolName + " started with " + pacePassword.getPasswordName(),
					new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, paceUsedPasswordMechanism));

			/* PACE domain parameters */
			/*
			 * {@link #tlvObject} may only be null if the combination of OID and domain parameters
			 * set is not ambiguous. This is the case if among all sets of domain
			 * parameters registered for the selected OID exactly one matches the
			 * key agreement implicitly indicated by the OID.
			 */
			tlvObject = commandData.getTlvDataObject(TAG_84);

			DomainParameterSetIdentifier domainParameterSetIdentifier;
			if (tlvObject == null) {
				domainParameterSetIdentifier = new DomainParameterSetIdentifier();
			}
			else {
				domainParameterSetIdentifier = new DomainParameterSetIdentifier(tlvObject.getValueField());
			}

			CardObject cardObject;
			try {
				cardObject = CardObjectUtils.getSpecificChild(cardState.getMasterFile(), domainParameterSetIdentifier, new OidIdentifier(paceOid));
			}
			catch (IllegalArgumentException e) {
				ResponseApdu resp = new ResponseApdu(Iso7816.SW_6A88_REFERENCE_DATA_NOT_FOUND);
				this.processingData.updateResponseAPDU(this, e.getMessage(), resp);
				/* there is nothing more to be done here */
				return;
			}

			if ((cardObject instanceof DomainParameterSetCardObject)) {
				DomainParameterSetCardObject domainParameterObject = (DomainParameterSetCardObject) cardObject;
				paceDomainParametersUnmapped = domainParameterObject.getDomainParameterSet();
				paceDomainParameterId = domainParameterObject.getPrimaryIdentifier().getInteger();
			}
			else {
				ResponseApdu resp = new ResponseApdu(Iso7816.SW_6A88_REFERENCE_DATA_NOT_FOUND);
				this.processingData.updateResponseAPDU(this, "invalid key reference", resp);
				/* there is nothing more to be done here */
				return;
			}

			/* CHAT */
			/*
			 * {@link #tlvObject} may be null if no terminal authentication follows PACE
			 */
			tlvObject = commandData.getTlvDataObject(TAG_7F4C);
			if (tlvObject != null) {
				try {
					usedChat = new CertificateHolderAuthorizationTemplate((ConstructedTlvDataObject) tlvObject);

					HashMap<Oid, Authorization> authorizations = getAuthorizationsFromCommandData(commandData);

					authorizationStore = new AuthorizationStore(authorizations);

					terminalTypeOid = usedChat.getTerminalType().getAsOid();
					TerminalType terminalType = usedChat.getTerminalType();

					trustPoint = (TrustPointCardObject) CardObjectUtils.getSpecificChild(cardState.getMasterFile(), new TrustPointIdentifier(terminalType));
					if (!checkPasswordAndAccessRights(usedChat, pacePassword)) {
						ResponseApdu resp = new ResponseApdu(Iso7816.SW_6A80_WRONG_DATA);
						this.processingData.updateResponseAPDU(this, "The given terminal type and password does not match the access rights", resp);

						/* there is nothing more to be done here */
						return;
					}
				}
				catch (Exception e) {
					// any error that occurs in the above code indicates SW 6A88
					ResponseApdu resp = new ResponseApdu(Iso7816.SW_6A88_REFERENCE_DATA_NOT_FOUND);
					this.processingData.updateResponseAPDU(this, e.getMessage(), resp);
					logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
					/* there is nothing more to be done here */
					return;
				}
			}

			this.cryptoSupport = paceOid.getCryptoSupport();

			String logString = "new OID is " + paceOid + ", new " + pacePassword;

			log(logString, LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

			/*
			 * Create and set crypto parameters
			 */
			KeyDerivationFunction kdf = new KeyDerivationFunction(paceOid.getSymmetricCipherKeyLengthInBytes());
			byte[] commonSecret = pacePassword.getPassword();

			log("common secret is: " + HexString.encode(commonSecret), LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

			byte[] keyMaterialForEncryptionOfNonce = kdf.derivePI(commonSecret);

			log("computed raw key material of byte length " + keyMaterialForEncryptionOfNonce.length + " is: " + HexString.encode(keyMaterialForEncryptionOfNonce), LogLevel.TRACE,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

			this.secretKeySpecNonce = this.cryptoSupport.generateSecretKeySpecCipher(keyMaterialForEncryptionOfNonce);

			log("computed " + paceOid.getSymmetricCipherAlgorithmName() + " key material: " + HexString.encode(keyMaterialForEncryptionOfNonce), LogLevel.DEBUG,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

			// If PIN is used, check for retry counter.
			ResponseData isPasswordUsable = isPasswordUsable(pacePassword, cardState, getProtocolName());
			if (isPasswordUsable != null) {
				// create and propagate response APDU
				ResponseApdu resp = new ResponseApdu(isPasswordUsable.getStatusWord());
				this.processingData.updateResponseAPDU(this, isPasswordUsable.getResponse(), resp);
				return;
			}

			// create and propagate response APDU
			ResponseApdu resp = new ResponseApdu(Iso7816.SW_9000_NO_ERROR);
			this.processingData.updateResponseAPDU(this, "Command SetAt successfully processed", resp);
		}
		catch (ProcessingException e) {
			ResponseApdu resp = new ResponseApdu(e.getStatusWord());
			processingData.updateResponseAPDU(this, e.getMessage(), resp);
		}
	}

	protected boolean checkPaceAllowed()
	{
		// check if PACE is allowed at all
		HashSet<Class<? extends SecMechanism>> previousMechanisms = new HashSet<>();
		previousMechanisms.add(ChipAuthenticationMechanism.class);
		Collection<SecMechanism> currentMechanisms = cardState.getCurrentMechanisms(SecContext.APPLICATION, previousMechanisms);
		if (!currentMechanisms.isEmpty()) {
			// PACE not allowed after successful CA
			ResponseApdu resp = new ResponseApdu(Iso7816.SW_6985_CONDITIONS_OF_USE_NOT_SATISFIED);
			this.processingData.updateResponseAPDU(this, "no fitting authentication object found", resp);
			/* there is nothing more to be done here */
			return false;
		}
		return true;
	}

	@SuppressWarnings("java:S1166") // caught exceptions become the status word of the response
	public HashMap<Oid, Authorization> getAuthorizationsFromCommandData(TlvDataObjectContainer commandData)
	{
		HashMap<Oid, Authorization> authorizations = new HashMap<>();

		TlvDataObject tlvObject = commandData.getTlvDataObject(TAG_7F4C);
		CertificateHolderAuthorizationTemplate chatFromCommandData = null;
		if (tlvObject != null) {
			try {
				chatFromCommandData = new CertificateHolderAuthorizationTemplate((ConstructedTlvDataObject) tlvObject);
				authorizations.put(chatFromCommandData.getTerminalType().getAsOid(), chatFromCommandData.getRelativeAuthorization());
			}
			catch (CertificateNotParseableException e) {
				ResponseApdu resp = new ResponseApdu(Iso7816.SW_6A88_REFERENCE_DATA_NOT_FOUND);
				this.processingData.updateResponseAPDU(this, e.getMessage(), resp);
			}
		}

		return authorizations;
	}

	/**
	 * Get the status word for the use of the given password.
	 *
	 * @param pacePassword
	 *            the password to check
	 * @param cardState
	 *            the card state accessor to be used
	 * @return the status word encoding an error or null if the password is
	 *         usable
	 */
	public static ResponseData isPasswordUsable(PasswordAuthObject pacePassword, CardStateAccessor cardState, String protocolName)
	{
		if (pacePassword instanceof PasswordAuthObjectWithRetryCounter) {
			PasswordAuthObjectWithRetryCounter pacePasswordWithRetryCounter = (PasswordAuthObjectWithRetryCounter) pacePassword;

			int retryCounter = pacePasswordWithRetryCounter.getRetryCounterCurrentValue();
			short retryCounterDefault = (short) pacePasswordWithRetryCounter.getRetryCounterDefaultValue();

			short sw;
			String note;

			if (pacePassword.getLifeCycleState().equals(Iso7816LifeCycleState.OPERATIONAL_ACTIVATED)) {
				if (isReported(retryCounter, retryCounterDefault)) {
					if (retryCounter == 1) {
						sw = Iso7816.SW_63C1_COUNTER_IS_1;
						if (isPinTemporarilyResumed(cardState, protocolName)) {
							note = "PIN is temporarily resumed due to preceding CAN";
						}
						else {
							note = "PIN is suspended, use CAN first for temporary resume or unblock PIN";
						}
						/* there is nothing more to be done here */
						return new ResponseData(sw, note);
					}
					else {
						// 0 (blocked) or a count above 1 that is not the initial one
						sw = (short) 0x63C0;
						sw |= ((short) (retryCounter & (short) 0x000F));

						note = protocolName + " with PIN has previously failed - current retry counter for PIN is " + retryCounter;
						return new ResponseData(sw, note);
					}
				}
			}
			else {
				/* there is nothing more to be done here */
				return new ResponseData(Iso7816.SW_6283_SELECTED_FILE_DEACTIVATED, "PIN is deactivated");
			}
		}
		return null;
	}

	/**
	 * Whether MSE:Set AT has to report the PIN's retry counter, i.e. answer 63CX and not 9000. A terminal reads the
	 * counter from that answer: the AusweisApp takes 9000 as three tries left and asks for the PIN, 63C1 for the
	 * CAN first, 63C0 for the PUK. A counter that moved from its initial value is reported, and so is a suspended
	 * (1) or blocked (0) PIN whatever the initial value. Otherwise a profile saved with an initial value of 0 or 1
	 * would be answered with 9000 and offered for the PIN.
	 *
	 * @param retryCounter        the tries left
	 * @param retryCounterDefault the initial number of tries
	 * @return whether the counter is to be reported
	 */
	static boolean isReported(int retryCounter, int retryCounterDefault) {
		return retryCounter != retryCounterDefault || retryCounter <= 1;
	}

	/**
	 * This method checks for allowed combinations of chat and password as
	 * defined in TR-03110 v2.10 Part 2 2.4.
	 *
	 * @param chat
	 *            Certificate holder authorization template to check
	 * @param password
	 *            to check
	 * @return true, if the combination used is allowed
	 */
	public static boolean checkPasswordAndAccessRights(CertificateHolderAuthorizationTemplate chat, PasswordAuthObject password)
	{
		switch (chat.getTerminalType()) {
			case AT:
				if (password.getPasswordIdentifier() == ID_PIN
						|| (password.getPasswordIdentifier() == ID_CAN && chat.getRelativeAuthorization().getAuthorization().getBit(Tr03110Utils.ACCESS_RIGHTS_AT_CAN_ALLOWED_BIT))) {
					return true;
				}
				break;
			case IS:
				if (password.getPasswordIdentifier() == ID_CAN || password.getPasswordIdentifier() == ID_MRZ) {
					return true;
				}
				break;
			case ST:
				if (password.getPasswordIdentifier() == ID_CAN || password.getPasswordIdentifier() == ID_PUK || password.getPasswordIdentifier() == ID_PIN) {
					return true;
				}
				break;
		}
		return false;
	}

	/**
	 * This method processes the command APDU GET_NONCE
	 */
	public void processCommandGetNonce()
	{
		byte[] encryptedNonce;
		PrimitiveTlvDataObject primitive80;
		ConstructedTlvDataObject constructed7C;

		int keySizeInBytes = paceOid.getSymmetricCipherKeyLengthInBytes();
		int blockSizeInBytes = this.cryptoSupport.getBlockSize();

		int multiplicationFactor = (int) Math.ceil(keySizeInBytes / (double) blockSizeInBytes);
		int nonceSizeInBytes = multiplicationFactor * blockSizeInBytes;

		log("key length k in Bytes is " + keySizeInBytes + ", block size in Bytes is " + blockSizeInBytes
				+ " --> nonce s must be of smallest length l in Bytes, l being a multiple of the block size, such that l<=k", LogLevel.TRACE,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

		this.piccsPlainNonceS = new byte[nonceSizeInBytes];
		this.secureRandom.nextBytes(this.piccsPlainNonceS);

		log("new (plain) nonce s of byte length " + this.piccsPlainNonceS.length + " is " + HexString.encode(this.piccsPlainNonceS), LogLevel.TRACE,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

		encryptedNonce = this.cryptoSupport.encryptWithIvZero(this.piccsPlainNonceS, this.secretKeySpecNonce);

		log("(encryted) nonce z = E_KPi(s) is " + HexString.encode(encryptedNonce), LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

		primitive80 = new PrimitiveTlvDataObject(TAG_80, encryptedNonce);
		log("primitive tag 80 is: " + primitive80, LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		constructed7C = new ConstructedTlvDataObject(TAG_7C);
		constructed7C.addTlvDataObject(primitive80);

		// create and propagate response APDU
		TlvValue responseData = new TlvDataObjectContainer(constructed7C);
		ResponseApdu resp = new ResponseApdu(responseData, Iso7816.SW_9000_NO_ERROR);
		this.processingData.updateResponseAPDU(this, "Command GetNonce successfully processed", resp);
	}

	/**
	 * This method processes the command APDU MAP_NONCE
	 */
	public void processCommandMapNonce()
	{
		// create and initialize mapping
		Mapping mapping = paceOid.getMapping();
		String keyAgreementName = paceDomainParametersUnmapped.getKeyAgreementAlgorithm();

		/*
		 * Extract mapping data
		 */
		TlvDataObjectContainer commandData = processingData.getCommandApdu().getCommandDataObjectContainer();
		TlvDataObject tlvObject = commandData.getTlvDataObject(new TlvPath(TAG_7C, TAG_81));

		/*
		 * The received mapping data may contain the following
		 * objects depending on the selected mapping:
		 * IM: the PCD's nonce t
		 * GM: the PCD's public DH/ECDH key component to the base of g/G as defined by the used domain parameters
		 *
		 * Due to this differentiation validity checks of the received mapping data are performed directly by the mapping itself.
		 */
		byte[] mappingDataFromPcd = tlvObject.getValueField();

		log("mapping data received from PCD is expected to contain " + mapping.getMeaningOfMappingData(), LogLevel.DEBUG,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		log("unchecked mapping data content of " + mappingDataFromPcd.length + " bytes length is: " + HexString.encode(mappingDataFromPcd), LogLevel.DEBUG,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		log("nonce s generated by PICC during processing of GetNonce command is " + HexString.encode(piccsPlainNonceS), LogLevel.TRACE,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

		byte[] mappingResponse;

		try {
			log("about to perform " + mapping.getMappingName(), LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			mappingResult = mapping.performMapping(paceDomainParametersUnmapped, piccsPlainNonceS, mappingDataFromPcd);

			ephemeralKeyPairPicc = mappingResult.getKeyPairPiccMapped();
			paceDomainParametersMapped = mappingResult.getMappedDomainParameters();
			mappingResponse = mappingResult.getMappingResponse();
		}
		catch (InvalidAlgorithmParameterException | InvalidKeySpecException e) {
			ResponseApdu resp = new ResponseApdu(Iso7816.SW_6A80_WRONG_DATA);
			processingData.updateResponseAPDU(this, "Mapping failed due to " + e.getMessage(), resp);
			logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			/* there is nothing more to be done here */
			return;
		}
		catch (NoSuchAlgorithmException | NoSuchProviderException e) {
			ResponseApdu resp = new ResponseApdu(Iso7816.SW_6FFF_IMPLEMENTATION_ERROR);
			processingData.updateResponseAPDU(this, e.getMessage(), resp);
			logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			/* there is nothing more to be done here */
			return;
		}


		log("PICC's ephemeral public  mapped " + keyAgreementName + KEY_IS + new TlvDataObjectContainer(ephemeralKeyPairPicc.getPublic().getEncoded()), LogLevel.TRACE,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		log("PICC's ephemeral private mapped " + keyAgreementName + KEY_IS + new TlvDataObjectContainer(ephemeralKeyPairPicc.getPrivate().getEncoded()), LogLevel.TRACE,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

		// Build response data
		TlvValue responseData = buildResponseDataForMapNonce(mappingResponse);

		ResponseApdu resp = new ResponseApdu(responseData, Iso7816.SW_9000_NO_ERROR);
		this.processingData.updateResponseAPDU(this, "Command MapNonce successfully processed", resp);
	}

	/**
	 * Build the response data structure to GAP:MapNonce
	 *
	 * @param mappingResponse
	 * @return the response data
	 */
	protected TlvValue buildResponseDataForMapNonce(byte[] mappingResponse)
	{
		// Build response data
		PrimitiveTlvDataObject primitive82 = new PrimitiveTlvDataObject(TAG_82, mappingResponse);
		ConstructedTlvDataObject constructed7C = new ConstructedTlvDataObject(TAG_7C);
		constructed7C.addTlvDataObject(primitive82);

		// Create and propagate response APDU
		return new TlvDataObjectContainer(constructed7C);
	}

	/**
	 * This method processes the command APDU PERFORM_KEY_AGREEMENT.
	 */
	public void processCommandPerformKeyAgreement()
	{
		byte[] ephemeralPublicKeyComponentPicc;

		// get commandDataContainer
		TlvDataObjectContainer commandData = processingData.getCommandApdu().getCommandDataObjectContainer();

		TlvDataObject tlvObject = commandData.getTlvDataObject(new TlvPath(new TlvTag((byte) 0x7C), new TlvTag((byte) 0x83)));
		byte[] rawKeyPlain = tlvObject.getValueField();

		log("PCD's public raw key of " + rawKeyPlain.length + " bytes length is: " + HexString.encode(rawKeyPlain), LogLevel.TRACE,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

		try {
			ephemeralPublicKeyPcd = paceDomainParametersMapped.reconstructPublicKey(rawKeyPlain);
			ephemeralPublicKeyComponentPicc = paceDomainParametersMapped.encodePublicKey(ephemeralKeyPairPicc.getPublic());
			log("PCD's  ephemeral public  mapped " + paceDomainParametersMapped.getKeyAgreementAlgorithm() + KEY_IS + new TlvDataObjectContainer(ephemeralPublicKeyPcd.getEncoded()),
					LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		}
		catch (IllegalArgumentException e) {
			logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			ResponseApdu resp = new ResponseApdu(Iso7816.SW_6A80_WRONG_DATA);
			processingData.updateResponseAPDU(this, e.getMessage(), resp);
			return;
		}
		catch (Exception e) {
			logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			ResponseApdu resp = new ResponseApdu(Iso7816.SW_6FFF_IMPLEMENTATION_ERROR);
			processingData.updateResponseAPDU(this, e.getMessage(), resp);
			return;
		}

		log("bare response data of byte length " + ephemeralPublicKeyComponentPicc.length + " is " + HexString.encode(ephemeralPublicKeyComponentPicc), LogLevel.DEBUG,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

		/* create and propagate response APDU */
		TlvValue responseData = buildResponseDataForKeyAgreement(paceDomainParametersMapped, ephemeralPublicKeyComponentPicc);

		ResponseApdu resp = new ResponseApdu(responseData, Iso7816.SW_9000_NO_ERROR);
		this.processingData.updateResponseAPDU(this, "Command PerformKeyAgreement successfully processed", resp);
	}

	/**
	 * Build the response data structure to GAP:PerformKeyAgreement
	 *
	 * @param paceDomainParametersMapped
	 * @param ephemeralPublicKeyComponentPicc
	 * @return the response data
	 */
	public TlvValue buildResponseDataForKeyAgreement(DomainParameterSet paceDomainParametersMapped, byte[] ephemeralPublicKeyComponentPicc)
	{
		PrimitiveTlvDataObject primitive84 = new PrimitiveTlvDataObject(TAG_84, ephemeralPublicKeyComponentPicc);
		ConstructedTlvDataObject constructed7C = new ConstructedTlvDataObject(TAG_7C);
		constructed7C.addTlvDataObject(primitive84);
		return new TlvDataObjectContainer(constructed7C);
	}

	/**
	 * This method processes the command APDU MUTUAL_AUTHENTICATE.
	 */
	@SuppressWarnings("java:S1166") // caught exceptions become the status word of the response
	public void processCommandMutualAuthenticate()
	{

		try {
			TlvPath path = new TlvPath(new TlvTag[] { TAG_7C, TAG_85 });

			/* get commandDataContainer */
			TlvDataObjectContainer commandData = processingData.getCommandApdu().getCommandDataObjectContainer();

			TlvDataObject tlvObject = commandData.getTlvDataObject(path);
			byte[] pcdTokenReceivedFromPCD = tlvObject.getValueField();

			/* construct authentication token input based on PACE OID and ephemeral keys */
			TlvDataObjectContainer piccTokenInput = buildAuthenticationTokenInput(ephemeralPublicKeyPcd, paceDomainParametersMapped, paceOid);
			TlvDataObjectContainer pcdTokenInput = buildAuthenticationTokenInput(ephemeralKeyPairPicc.getPublic(), paceDomainParametersMapped, paceOid);

			log("picc token raw data " + piccTokenInput, LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			log("pcd  token raw data " + pcdTokenInput, LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

			try {
				KeyAgreement keyAgreement = KeyAgreement.getInstance(paceOid.getKeyAgreementName(), Crypto.getCryptoProvider());
				keyAgreement.init(this.ephemeralKeyPairPicc.getPrivate());
				keyAgreement.doPhase(this.ephemeralPublicKeyPcd, true);

				byte[] sharedSecret = computeSharedSecret(keyAgreement);

				log("shared secret of byte length " + sharedSecret.length + " resulting from " + paceOid.getKeyAgreementName() + " key agreement is " + HexString.encode(sharedSecret), LogLevel.DEBUG,
						new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

				KeyDerivationFunction kdf = new KeyDerivationFunction(paceOid.getSymmetricCipherKeyLengthInBytes());

				byte[] keyMaterialMAC = kdf.deriveMAC(sharedSecret);
				byte[] keyMaterialENC = kdf.deriveENC(sharedSecret);

				this.secretKeySpecMAC = this.cryptoSupport.generateSecretKeySpecMac(keyMaterialMAC);
				this.secretKeySpecENC = this.cryptoSupport.generateSecretKeySpecCipher(keyMaterialENC);

				log("final " + secretKeySpecENC.getAlgorithm() + " symmetric key material ENC is " + HexString.encode(secretKeySpecENC.getEncoded()), LogLevel.DEBUG,
						new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
				log("final " + secretKeySpecMAC.getAlgorithm() + " symmetric key material MAC is " + HexString.encode(secretKeySpecMAC.getEncoded()), LogLevel.DEBUG,
						new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			}
			catch (InvalidKeyException | IllegalStateException | NoSuchAlgorithmException e) {
				ResponseApdu resp = new ResponseApdu(Iso7816.SW_6A80_WRONG_DATA);
				processingData.updateResponseAPDU(this, "Invalid symmetric key", resp);
				logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
				// don't return right away as pin handling and authorization changes might be required
			}

			/* get first 8 bytes of mac */
			byte[] piccToken = Arrays.copyOf(this.cryptoSupport.macAuthenticationToken(piccTokenInput.toByteArray(), this.secretKeySpecMAC), 8);
			log("picc token data is: " + HexString.encode(piccToken), LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

			byte[] pcdToken = Arrays.copyOf(this.cryptoSupport.macAuthenticationToken(pcdTokenInput.toByteArray(), this.secretKeySpecMAC), 8);
			log("pcd  token data is: " + HexString.encode(pcdToken), LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

			log("expected pcd token data is: " + HexString.encode(pcdToken), LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			log("received pcd token data is: " + HexString.encode(pcdTokenReceivedFromPCD), LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

			boolean paceSuccessful = false;
			short sw;
			String note;

			if (Arrays.equals(pcdToken, pcdTokenReceivedFromPCD)) {
				log("Token received from PCD matches expected one", LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

				if (isValidPasswordType()) {
					if (pacePassword instanceof PasswordAuthObjectWithRetryCounter) {
						ResponseData pinResponse = getMutualAuthenticatePinManagementResponseCESuccessful((PasswordAuthObjectWithRetryCounter) pacePassword, cardState);

						sw = pinResponse.getStatusWord();
						note = pinResponse.getResponse();

						paceSuccessful = !Iso7816Lib.isReportingError(sw);
					}
					else {
						sw = Iso7816.SW_9000_NO_ERROR;
						note = "MutualAuthenticate processed successfully";
						paceSuccessful = true;
					}
				}
				else {
					sw = Iso7816.SW_6A80_WRONG_DATA;
					note = "invalid password type: " + pacePassword.getClass().getSimpleName();
				}
			}
			else {
				// PACE failed
				log("Token received from PCD does NOT match expected one", LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
				if (pacePassword.getPasswordIdentifier() == Tr03110.ID_PIN) {
					ResponseData pinResponse = getMutualAuthenticatePinManagementResponseCEFailed((PasswordAuthObjectWithRetryCounter) pacePassword, cardState);
					sw = pinResponse.getStatusWord();
					note = pinResponse.getResponse();
				}
				else if (pacePassword.getPasswordIdentifier() == Tr03110.ID_PUK) {
					ResponseData pukResponse = getMutualAuthenticatePukResponsePaceFailed(pacePassword, protocolName);
					sw = pukResponse.getStatusWord();
					note = pukResponse.getResponse();
				}
				else {
					sw = Iso7816.SW_6300_AUTHENTICATION_FAILED;
					note = "authentication token received from PCD does NOT match expected one";
				}
			}

			ResponseApdu responseApdu;

			if (paceSuccessful) {
				ConstructedTlvDataObject responseContent = buildMutualAuthenticateResponse(piccToken);
				if (setSmDataProvider()) {
					responseApdu = doSmDataProviderHandling(sw, responseContent);
				}
				else {
					return;
				}
			}
			else {
				responseApdu = new ResponseApdu(sw);
			}
			this.processingData.updateResponseAPDU(this, note, responseApdu);

			/*
			 * Request removal of this instance from the stack.
			 * Protocol either successfully completed or failed.
			 * In either case protocol is completed.
			 */
			processingData.addUpdatePropagation(this, "Command MutualAuthenticate successfully processed - Protocol " + protocolName + " completed", new ProtocolUpdate(true));

		}
		catch (ProcessingException e) {
			ResponseApdu resp = new ResponseApdu(e.getStatusWord());
			processingData.updateResponseAPDU(this, e.getMessage(), resp);
		}
	}

	protected byte[] computeSharedSecret(KeyAgreement keyAgreement)
	{
		return keyAgreement.generateSecret();
	}

	protected boolean isValidPasswordType()
	{
		// all known password types are allowed
		return true;
	}

	protected ResponseApdu doSmDataProviderHandling(short sw, ConstructedTlvDataObject responseContent)
	{
		ResponseApdu responseApdu;
		KeyPair unmapped = mappingResult instanceof MappingResultGm ? ((MappingResultGm) mappingResult).getKeyPairPiccUnmapped() : null;
		PaceMechanism paceMechanism = new PaceMechanism(paceOid, pacePassword, unmapped, paceDomainParametersMapped.comp(ephemeralKeyPairPicc.getPublic()),
				paceDomainParametersMapped.comp(ephemeralPublicKeyPcd), terminalTypeOid);
		processingData.addUpdatePropagation(this, "Security status updated with " + protocolName + " mechanism", new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, paceMechanism));

		ConfinedAuthorizationMechanism newAuthMechanism;

		if (authorizationStore == null) {
			authorizationStore = new AuthorizationStore();
		}

		newAuthMechanism = new ConfinedAuthorizationMechanism(authorizationStore);

		processingData.addUpdatePropagation(this, "Security status updated with authorization mechanism", new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, newAuthMechanism));

		responseApdu = new ResponseApdu(new TlvDataObjectContainer(responseContent), sw);

		// store the new session context id (0 for default session context)
		SessionContextIdMechanism scim = new SessionContextIdMechanism(0);
		processingData.addUpdatePropagation(this, "Security status updated with SessionContextIdMechanism", new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, scim));
		return responseApdu;
	}


	protected void addCars(ConstructedTlvDataObject constructed7c)
	{
		// add CARs to response data if available
		if (trustPoint != null) {
			if (trustPoint.getCurrentCertificate() != null && trustPoint.getCurrentCertificate().getCertificateHolderReference() instanceof PublicKeyReference) {
				constructed7c.addTlvDataObject(new PrimitiveTlvDataObject(TAG_87, trustPoint.getCurrentCertificate().getCertificateHolderReference().getBytes()));
				if (trustPoint.getPreviousCertificate() != null && trustPoint.getPreviousCertificate().getCertificateHolderReference() instanceof PublicKeyReference) {
					constructed7c.addTlvDataObject(new PrimitiveTlvDataObject(TAG_88, trustPoint.getPreviousCertificate().getCertificateHolderReference().getBytes()));
				}
			}
		}
	}

	protected boolean setSmDataProvider()
	{

		try {
			// create and propagate new secure messaging data provider
			SmDataProviderTr03110 smDataProvider = new SmDataProviderTr03110(this.secretKeySpecENC, this.secretKeySpecMAC);
			processingData.addUpdatePropagation(this, "init SM after successful " + protocolName, smDataProvider);

			return true;
		}
		catch (CryptoException e) {
			logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			ResponseApdu failureResponse = new ResponseApdu(Iso7816.SW_6FFF_IMPLEMENTATION_ERROR);
			processingData.updateResponseAPDU(this, "Unable to initialize new secure messaging", failureResponse);
			return false;
		}
	}

	protected ConstructedTlvDataObject buildMutualAuthenticateResponse(byte[] piccToken)
	{
		PrimitiveTlvDataObject primitive86;
		ConstructedTlvDataObject constructed7C;
		primitive86 = new PrimitiveTlvDataObject(TAG_86, piccToken);
		constructed7C = new ConstructedTlvDataObject(TAG_7C);
		constructed7C.addTlvDataObject(primitive86);

		addCars(constructed7C);

		return constructed7C;
	}


	protected ResponseData getMutualAuthenticatePinManagementResponseCEFailed(PasswordAuthObjectWithRetryCounter pacePasswordPin, CardStateAccessor cardState)
	{
		return getMutualAuthenticatePinManagementResponsePaceFailed(pacePasswordPin, cardState, getProtocolName());
	}


	/**
	 * This method returns data required to send a response APDU for Mutual Authenticate if PACE was performed using
	 * PIN as password and failed.
	 * <p>
	 * A suspended PIN (retry counter 1) that was not resumed by a preceding PACE with the CAN rejects the attempt
	 * with 6985 and leaves the counter alone, as it does for the right PIN. BSI TR-03110-2, 2.2.3: the token "MUST
	 * reject authentication attempts until the password is resumed", which protects a contactless token against
	 * being blocked without the CAN. Only a resumed PIN is decreased to 0 by a wrong attempt.
	 *
	 * @param cardState the card state, to check whether the PIN was resumed with the CAN
	 * @return data required to send a response APDU for Mutual Authenticate
	 */
	public static ResponseData getMutualAuthenticatePinManagementResponsePaceFailed(PasswordAuthObjectWithRetryCounter pacePasswordPin, CardStateAccessor cardState, String protocolName)
	{
		return getMutualAuthenticatePinManagementResponsePaceFailed(pacePasswordPin, cardState, protocolName, isPinSuspensionSupported(cardState));
	}


	/**
	 * Returns whether this token suspends a PIN with retry counter 1. BSI TR-03110-2, 2.2.3 requires this of
	 * contactless eIDAS tokens.
	 *
	 * @param cardState the card state, to look for a mobileEIDTypeInfo in the master file
	 * @return true iff the PIN is suspended at retry counter 1
	 */
	public static boolean isPinSuspensionSupported(CardStateAccessor cardState)
	{
		MasterFile mf = cardState.getMasterFile();
		if (mf == null) {
			return true;
		}
		return mf.findChildren(new TypeIdentifier(SecInfoObject.class), new OidIdentifier(Tr03110.id_mobileEIDType)).isEmpty();
	}


	/**
	 * This method returns data required to send a response APDU if a PIN verification failed.
	 * <p>
	 * With pinSuspension a suspended PIN that was not resumed with the CAN is handled as described in
	 * {@link #getMutualAuthenticatePinManagementResponsePaceFailed(PasswordAuthObjectWithRetryCounter, CardStateAccessor, String)}.
	 * Without it, every wrong attempt decreases the retry counter down to 0.
	 *
	 * @param cardState     the card state, to check whether the PIN was resumed with the CAN
	 * @param pinSuspension whether a PIN with retry counter 1 is suspended (BSI TR-03110-2, 2.2.3)
	 * @return data required to send a response APDU
	 */
	public static ResponseData getMutualAuthenticatePinManagementResponsePaceFailed(PasswordAuthObjectWithRetryCounter pacePasswordPin, CardStateAccessor cardState, String protocolName, boolean pinSuspension)
	{
		int pinRetryCounter = pacePasswordPin.getRetryCounterCurrentValue();
		if (pinSuspension && pinRetryCounter == 1 && !isPinTemporarilyResumed(cardState, protocolName)) {
			String note = protocolName + " with PIN has failed - PIN is suspended and was not resumed with the CAN, retry counter stays at 1";
			log(note, LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			return new ResponseData(Iso7816.SW_6985_CONDITIONS_OF_USE_NOT_SATISFIED, note);
		}
		log(protocolName + " with PIN has failed - PIN retry counter will be decremented, current value is: " + pinRetryCounter, LogLevel.DEBUG,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		short sw;
		String note;
		if (pinRetryCounter > 0) {
			pacePasswordPin.decrementRetryCounter();
			pinRetryCounter = pacePasswordPin.getRetryCounterCurrentValue();

			sw = (short) 0x63C0;
			sw |= ((short) (pinRetryCounter & (short) 0x000F));

			note = protocolName + " with PIN has failed - PIN retry counter has been decremented, current value is: " + pinRetryCounter;
		}
		else {
			sw = (short) 0x6983;

			note = protocolName + " with PIN has failed - PIN retry counter could not be decremented; is already 0";
		}

		log(note, LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		return new ResponseData(sw, note);
	}


	/**
	 * This method returns data required to send a response APDU for Mutual Authenticate if PACE was performed using
	 * PUK as password and failed.
	 * <p>
	 * A wrong PUK costs nothing and is answered with the plain mismatch (6300), whatever the reset counter says.
	 * BSI TR-03127, 3.5.5: the PIN's reset counter allows at most ten resets of its retry counter with the help
	 * of the PUK, and "der PUK selbst hat keinen Fehlbedienungszähler". The counter therefore goes down only
	 * when the PIN is unblocked, see PinProtocol, which also reports a used-up PUK (6982 to the Reset Retry
	 * Counter). Only 6300 is returned here: a terminal running PACE accepts only 9000, 63C2, 63C1, 63C0 and 6300
	 * for Mutual Authenticate, and the AusweisApp turns anything else into a protocol error (KeyAgreement.cpp).
	 *
	 * @param pacePasswordPuk the card's PUK object PACE was performed with
	 * @param protocolName    the name of the protocol, for the log
	 * @return data required to send a response APDU for Mutual Authenticate
	 */
	public static ResponseData getMutualAuthenticatePukResponsePaceFailed(PasswordAuthObject pacePasswordPuk, String protocolName)
	{
		String note = protocolName + " with PUK has failed - the PUK has no retry counter, nothing is counted";
		log(note, LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		return new ResponseData(Iso7816.SW_6300_AUTHENTICATION_FAILED, note);
	}


	protected ResponseData getMutualAuthenticatePinManagementResponseCESuccessful(PasswordAuthObjectWithRetryCounter pacePasswordPin, CardStateAccessor cardState)
	{
		return getMutualAuthenticatePinManagementResponsePaceSuccessful(pacePasswordPin, cardState, getProtocolName());
	}

	/**
	 * This method returns data required to send a response APDU for Mutual Authenticate if PACE was performed using PIN as password and succeeded.
	 *
	 * @responseData the response data to be sent with the response APDU
	 * @return data required to send a response APDU for Mutual Authenticate
	 */
	public static ResponseData getMutualAuthenticatePinManagementResponsePaceSuccessful(PasswordAuthObject password, CardStateAccessor cardState, String protocolName)
	{
		return getMutualAuthenticatePinManagementResponsePaceSuccessful(password, cardState, protocolName, isPinSuspensionSupported(cardState));
	}

	/**
	 * This method returns data required to send a response APDU if a PIN verification succeeded. Without
	 * pinSuspension the right PIN at retry counter 1 resets the counter like at any other count, see
	 * {@link #getMutualAuthenticatePinManagementResponsePaceFailed(PasswordAuthObjectWithRetryCounter, CardStateAccessor, String, boolean)}.
	 *
	 * @param pinSuspension whether a PIN with retry counter 1 is suspended (BSI TR-03110-2, 2.2.3)
	 * @return data required to send a response APDU
	 */
	public static ResponseData getMutualAuthenticatePinManagementResponsePaceSuccessful(PasswordAuthObject password, CardStateAccessor cardState, String protocolName, boolean pinSuspension)
	{
		short sw;
		String note;

		if (password.getLifeCycleState() == Iso7816LifeCycleState.OPERATIONAL_ACTIVATED) {
			PasswordAuthObjectWithRetryCounter pacePasswordPin = (PasswordAuthObjectWithRetryCounter) password;
			int pinRetryCounter = pacePasswordPin.getRetryCounterCurrentValue();
			int pinRetryCounterDefault = pacePasswordPin.getRetryCounterDefaultValue();

			if (isReported(pinRetryCounter, pinRetryCounterDefault)) {
				if (pinSuspension && pinRetryCounter == 1) {
					if (isPinTemporarilyResumed(cardState, protocolName)) {
						// everything ok, password is PIN, PIN activated, retry counter is not default value, retry counter == 1, PIN is suspended, PIN is temporarily resumed
						pacePasswordPin.resetRetryCounterAfterCorrectPassword(Tr03110.PIN_RETRY_COUNTER);
						sw = Iso7816.SW_9000_NO_ERROR;
						note = "MutualAuthenticate processed successfully with password PIN after CAN - PIN retry counter has been reset from: " + pinRetryCounter + " to: "
								+ pacePasswordPin.getRetryCounterCurrentValue();
					}
					else {
						// everything ok, password is PIN, PIN activated, retry counter is not default value, retry counter == 1, PIN is suspended, PIN is not temporarily resumed
						sw = Iso7816.SW_6985_CONDITIONS_OF_USE_NOT_SATISFIED;
						note = "MutualAuthenticate processed successfully but PIN is suspended";
					}
				}
				else if (pinRetryCounter == 0) {
					// everything ok, password is PIN, PIN activated, retry counter is not default value, retry counter == 0, PIN is blocked
					sw = Iso7816.SW_6983_FILE_INVALID;
					note = "MutualAuthenticate processed successfully but PIN is blocked";
				}
				else {
					// everything ok, password is PIN, PIN activated, retry counter is not default value, retry counter > 1
					pacePasswordPin.resetRetryCounterAfterCorrectPassword(Tr03110.PIN_RETRY_COUNTER);

					sw = Iso7816.SW_9000_NO_ERROR;
					note = "MutualAuthenticate processed successfully with password PIN - PIN retry counter has been reset from: " + pinRetryCounter + " to: "
							+ pacePasswordPin.getRetryCounterCurrentValue();
				}
			}
			else {
				// everything ok, password is PIN, PIN activated, retry counter is default value
				sw = Iso7816.SW_9000_NO_ERROR;
				note = "MutualAuthenticate processed successfully";
			}
		}
		else {
			// everything ok, password is PIN, PIN deactivated
			sw = Iso7816.SW_6984_REFERENCE_DATA_NOT_USABLE;
			note = "MutualAuthenticate processed successfully but PIN is deactivated";
		}

		return new ResponseData(sw, note);
	}

	/**
	 * This method returns the name of the password associated with the currently used password identifier.
	 *
	 * @return the name of the used password
	 */
	public String getPasswordName()
	{
		return getPasswordName(pacePassword.getPasswordIdentifier());
	}

	/**
	 * This method returns the name of the password associated with the provided password identifier.
	 *
	 * @pwdIdentifier the password identifier
	 * @return the name of the used password
	 */
	public static String getPasswordName(int pwdIdentifier)
	{
		switch (pwdIdentifier) {
			case Tr03110.ID_CAN:
				return "CAN";
			case Tr03110.ID_MRZ:
				return "MRZ";
			case Tr03110.ID_PIN:
				return "PIN";
			case Tr03110.ID_PUK:
				return "PUK";
			default:
				return "unknown password identifier " + pwdIdentifier;
		}
	}

	@Override
	public void initialize()
	{

	}

	/**
	 * This method checks whether PACE has previously been run with CAN.
	 *
	 * @return true if PACE has previously been run with CAN, otherwise false
	 */
	public static boolean isPinTemporarilyResumed(CardStateAccessor cardState, String protocolName)
	{
		HashSet<Class<? extends SecMechanism>> paceMechanisms = new HashSet<>();
		paceMechanisms.add(PaceMechanism.class);

		Collection<SecMechanism> currentMechanisms = cardState.getCurrentMechanisms(SecContext.APPLICATION, paceMechanisms);
		if (!currentMechanisms.isEmpty()) {
			PaceMechanism paceMechanism = (PaceMechanism) currentMechanisms.toArray()[0];
			PasswordAuthObject previouslyUsedPwd = paceMechanism.getUsedPassword();
			int previouslyUsedPasswordIdentifier = previouslyUsedPwd.getPasswordIdentifier();
			log("last successful " + protocolName + " run used " + getPasswordName(previouslyUsedPasswordIdentifier) + " as password with value " + HexString.encode(previouslyUsedPwd.getPassword()),
					LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			return previouslyUsedPasswordIdentifier == Tr03110.ID_CAN;
		}
		else {
			return false;
		}
	}

	/**
	 * This method performs all necessary steps to react to interrupted chaining.
	 */
	public void processChainingInterrupted()
	{
		ResponseApdu resp = new ResponseApdu(SW_6883_LAST_COMMAND_EXPECTED);
		processingData.updateResponseAPDU(this, "chaining interrupted", resp);
	}

	@Override
	public Collection<TlvDataObject> getSecInfos(SecInfoPublicity publicity, MasterFile mf)
	{
		OidIdentifier paceOidIdentifier = new OidIdentifier(prefixOid);

		Collection<CardObject> domainParameterCardObjects = mf.findChildren(new DomainParameterSetIdentifier(), paceOidIdentifier);

		HashSet<TlvDataObject> secInfos = new HashSet<TlvDataObject>();

		for (CardObject curDomainParam : domainParameterCardObjects) {
			TlvDataObject paceInfo = domainParameterCardObjectToPaceInfo(curDomainParam);
			if (paceInfo != null) {
				secInfos.add(paceInfo);
			}
		}

		createDomainParameterInfo(secInfos, paceOidIdentifier, domainParameterCardObjects);

		// handle duplicates?

		return secInfos;
	}


	/**
	 * This method converts the given {@link CardObject} containing domain parameters to a PACEInfo TLV structure.
	 *
	 * @param curDomainParam
	 * @return
	 */
	protected TlvDataObject domainParameterCardObjectToPaceInfo(CardObject curDomainParam)
	{
		Collection<CardObjectIdentifier> identifiers = curDomainParam.getAllIdentifiers();

		// extract domainParameterId
		int parameterId = -1;
		for (CardObjectIdentifier curIdentifier : identifiers) {
			if (curIdentifier instanceof DomainParameterSetIdentifier) {
				parameterId = ((DomainParameterSetIdentifier) curIdentifier).getDomainParameterId();
				break;
			}
		}
		if (parameterId == -1)
			return null;

		// construct and add PaceInfos
		for (CardObjectIdentifier curIdentifier : identifiers) {
			if (curIdentifier instanceof OidIdentifier) {
				Oid curOid = ((OidIdentifier) curIdentifier).getOid();
				if (curOid.startsWithPrefix(prefixOid)) {
					ConstructedTlvDataObject paceInfo = new ConstructedTlvDataObject(TAG_SEQUENCE);
					paceInfo.addTlvDataObject(new PrimitiveTlvDataObject(TAG_OID, getOidBytesForPaceInfo(curOid)));
					paceInfo.addTlvDataObject(new PrimitiveTlvDataObject(TAG_INTEGER, new byte[] { 2 }));
					paceInfo.addTlvDataObject(new PrimitiveTlvDataObject(TAG_INTEGER, new byte[] { (byte) parameterId }));

					return (paceInfo);
				}
			}
		}

		return null;
	}

	/**
	 * This converts the OID found in a domain parameter set for use in a PACEInfo.
	 *
	 * @param curOid
	 * @return
	 */
	protected byte[] getOidBytesForPaceInfo(Oid curOid)
	{
		return curOid.toByteArray();
	}

	/**
	 * This method creates security infos for proprietary domain parameter
	 *
	 * @param secInfos
	 *            HashSet with all security infos
	 * @param paceOidIdentifier
	 *            the pace oid identifier
	 * @param domainParameterCardObjects
	 *            collection of card objects which matches the paceOidIdentifier
	 */
	public void createDomainParameterInfo(HashSet<TlvDataObject> secInfos, OidIdentifier paceOidIdentifier, Collection<CardObject> domainParameterCardObjects)
	{

		// IMPL add required domainParameterInfo elemtens here

	}

}
