package de.persosim.simulator.protocols.ca;

import static de.persosim.simulator.protocols.Tr03110Utils.buildAuthenticationTokenInput;
import static org.globaltester.logging.BasicLogger.log;
import static org.globaltester.logging.BasicLogger.logException;

import java.security.InvalidKeyException;
import java.security.KeyPair;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

import javax.crypto.KeyAgreement;
import javax.crypto.spec.SecretKeySpec;

import org.globaltester.cryptoprovider.Crypto;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.simulator.apdu.ResponseApdu;
import de.persosim.simulator.cardobjects.CardObject;
import de.persosim.simulator.cardobjects.CardObjectIdentifier;
import de.persosim.simulator.cardobjects.KeyIdentifier;
import de.persosim.simulator.cardobjects.KeyObject;
import de.persosim.simulator.cardobjects.KeyPairObject;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.cardobjects.OidIdentifier;
import de.persosim.simulator.crypto.CryptoSupport;
import de.persosim.simulator.crypto.DomainParameterSet;
import de.persosim.simulator.crypto.KeyDerivationFunction;
import de.persosim.simulator.crypto.StandardizedDomainParameters;
import de.persosim.simulator.exception.CryptoException;
import de.persosim.simulator.exception.ProcessingException;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.platform.Iso7816;
import de.persosim.simulator.platform.PlatformUtil;
import de.persosim.simulator.protocols.AbstractProtocolStateMachine;
import de.persosim.simulator.protocols.Oid;
import de.persosim.simulator.protocols.ProtocolUpdate;
import de.persosim.simulator.protocols.RoleOid;
import de.persosim.simulator.protocols.SecInfoPublicity;
import de.persosim.simulator.protocols.Tr03110;
import de.persosim.simulator.protocols.Tr03110Utils;
import de.persosim.simulator.protocols.ta.Authorization;
import de.persosim.simulator.protocols.ta.TerminalAuthenticationMechanism;
import de.persosim.simulator.secstatus.AbstractSecMechanism;
import de.persosim.simulator.secstatus.EffectiveAuthorizationMechanism;
import de.persosim.simulator.secstatus.SecMechanism;
import de.persosim.simulator.secstatus.SecStatus.SecContext;
import de.persosim.simulator.secstatus.SecStatusMechanismUpdatePropagation;
import de.persosim.simulator.secstatus.SecStatusStoreUpdatePropagation;
import de.persosim.simulator.secstatus.SecurityEvent;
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
import de.persosim.simulator.utils.Utils;

/**
 * This class is part of the implementation of the Chip Authentication (CA)
 * protocol version 2 and implements basic methods to be used by
 * {@link DefaultCaProtocol}.
 *
 * @author slutters
 *
 */
public abstract class AbstractCaProtocol extends AbstractProtocolStateMachine implements Ca, TlvConstants
{
	protected CaOid caOid;

	private static final String BYTES_LENGTH_IS = " bytes length is: ";

	protected DomainParameterSet caDomainParameters;
	protected String keyAgreementAlgorithmName;

	protected CryptoSupport cryptoSupport;

	protected int keyReference;
	protected KeyPair staticKeyPairPicc;

	protected SecretKeySpec secretKeySpecMAC;
	protected SecretKeySpec secretKeySpecENC;

	protected int sessionContextIdentifier = CONTEXT_SESSION_ID_FOR_VOLATILE_SESSIONS;

	private int numberOfKeyObjects = 0;


	protected AbstractCaProtocol()
	{
		super("CA");
	}

	@Override
	public void initialize()
	{

	}

	/**
	 * @param bytes
	 *            the OID given in the SET AT command
	 * @return the CaOid helper class to be used by this protocol
	 */
	protected CaOid getOid(byte[] bytes)
	{
		return new CaOid(bytes);
	}

	protected CaOid extractCaOidFromCommandData(TlvDataObjectContainer commandData)
	{
		/* CA OID */
		/* Check for the CA OID for itself */
		/* tlvObject will never be null if APDU passed check against APDU specification */
		TlvDataObject tlvObject = commandData.getTlvDataObject(TAG_80);

		CaOid extractedOid;

		try {
			extractedOid = getOid(tlvObject.getValueField());
			// rejects OIDs without (supported) symmetric cipher, e.g. id-CA-ECDH
			extractedOid.getCryptoSupport();
		}
		catch (RuntimeException e) {
			throw processingException(PlatformUtil.SW_4A80_WRONG_DATA, e.getMessage(), e);
		}

		log("new OID is " + extractedOid, LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		return extractedOid;
	}

	protected KeyIdentifier extractKeyIdentifierFromCommandData(TlvDataObjectContainer commandData)
	{
		/* key reference */
		/* tlvObject may be null if key material is to be implicitly selected */
		TlvDataObject tlvObject = commandData.getTlvDataObject(TAG_84);

		if (tlvObject == null) {
			return new KeyIdentifier();
		}

		// the key reference is the keyId of the SecurityInfos as unsigned integer
		byte[] keyReference = tlvObject.getValueField();
		if (keyReference.length == 0 || keyReference.length > 4 || (keyReference.length == 4 && (keyReference[0] & 0x80) != 0)) {
			throw new ProcessingException(Iso7816.SW_6A80_WRONG_DATA, "invalid private key reference " + HexString.encode(keyReference));
		}
		return new KeyIdentifier(keyReference);
	}

	/**
	 * Returns the identifier that restricts the key selection to the keys of this protocol. Keys
	 * of other protocols (e.g. Restricted Identification) neither make an implicit selection
	 * ambiguous nor collide with an explicit key reference.
	 *
	 * @return the identifier all selectable keys have to match
	 */
	protected CardObjectIdentifier getKeyFamilyIdentifier()
	{
		return new OidIdentifier(id_CA);
	}

	/**
	 * @param key a key matching the key reference and {@link #getKeyFamilyIdentifier()}
	 * @return true if this protocol can use the given key
	 */
	protected boolean isSelectableKey(CardObject key)
	{
		return key instanceof KeyPairObject;
	}

	/**
	 * Selects the key referenced by the private key reference (tag 84). Without key reference the
	 * key is selected implicitly, which requires that exactly one key of this protocol exists.
	 *
	 * @param keyIdentifier the key reference, may match all keys
	 * @param cardObjectIdentifier further identifiers the selected key has to match
	 * @return the selected key
	 */
	protected KeyObject getkeyObjectForKeyIdentifier(KeyIdentifier keyIdentifier, CardObjectIdentifier... cardObjectIdentifier)
	{
		ArrayList<KeyObject> candidates = new ArrayList<>();
		for (CardObject cardObject : cardState.getMasterFile().findChildren(keyIdentifier, getKeyFamilyIdentifier())) {
			if (isSelectableKey(cardObject)) {
				candidates.add((KeyObject) cardObject);
			}
		}

		if (candidates.isEmpty()) {
			throw new ProcessingException(Iso7816.SW_6A88_REFERENCE_DATA_NOT_FOUND, "no fitting key object found");
		}
		if (candidates.size() > 1) {
			throw new ProcessingException(Iso7816.SW_6A88_REFERENCE_DATA_NOT_FOUND, "key selection is ambiguous, key reference required");
		}

		KeyObject keyObject = candidates.get(0);
		if (cardObjectIdentifier != null) {
			for (CardObjectIdentifier coi : cardObjectIdentifier) {
				if (!coi.matches(keyObject)) {
					throw new ProcessingException(Iso7816.SW_6985_CONDITIONS_OF_USE_NOT_SATISFIED, "invalid key reference");
				}
			}
		}

		if (keyObject.isPrivilegedOnly() && !isPrivilegedTerminal()) {
			throw new ProcessingException(Iso7816.SW_6982_SECURITY_STATUS_NOT_SATISFIED, "key is restricted to privileged terminals");
		}

		return keyObject;
	}

	/**
	 * Inspection Systems and Authentication Terminals with the effective authorization
	 * "Privileged Terminal" are privileged terminals, Signature Terminals never (TR-03110-2 2.1.4).
	 *
	 * @return true if Terminal Authentication was performed by a privileged terminal
	 */
	protected boolean isPrivilegedTerminal()
	{
		HashSet<Class<? extends SecMechanism>> wantedMechanisms = new HashSet<>();
		wantedMechanisms.add(TerminalAuthenticationMechanism.class);
		wantedMechanisms.add(EffectiveAuthorizationMechanism.class);
		Collection<SecMechanism> currentMechanisms = cardState.getCurrentMechanisms(SecContext.APPLICATION, wantedMechanisms);

		TerminalAuthenticationMechanism taMechanism = null;
		EffectiveAuthorizationMechanism authMechanism = null;
		for (SecMechanism mechanism : currentMechanisms) {
			if (mechanism instanceof TerminalAuthenticationMechanism ta) {
				taMechanism = ta;
			}
			if (mechanism instanceof EffectiveAuthorizationMechanism auth) {
				authMechanism = auth;
			}
		}

		if (taMechanism == null || taMechanism.getTerminalType() == null) {
			return false;
		}
		switch (taMechanism.getTerminalType()) {
		case IS:
			return true;
		case AT:
			Authorization authorization = authMechanism == null ? null : authMechanism.getAuthorization(RoleOid.id_AT);
			return authorization != null && authorization.getAuthorization().getBit(Tr03110Utils.ACCESS_RIGHTS_AT_PRIVILEGED_TERMINAL_BIT);
		default:
			return false;
		}
	}

	/**
	 * This method searches for the Session Context ID in the MSE: SetAT
	 *
	 * @return the ID as int or -1 if no ID was attached to the Command APDU
	 */
	protected int extractSessionContextId(TlvDataObjectContainer commandData)
	{
		ConstructedTlvDataObject constructedTlvContextIdentifier = (ConstructedTlvDataObject) commandData.getTlvDataObject(TlvConstants.TAG_E0);
		TlvDataObject tlvContextIdentifier = null;

		if (constructedTlvContextIdentifier != null) {
			tlvContextIdentifier = constructedTlvContextIdentifier.getTlvDataObject(TlvConstants.TAG_81);
			String hex = HexString.encode(tlvContextIdentifier.getTlvValue().toByteArray());
			return Integer.decode("0x" + hex);
		}
		return -1; // no ID found
	}

	/**
	 * This method performs the processing of the CA Set AT command.
	 */
	public void processCommandSetAT()
	{
		try {
			// get commandDataContainer
			TlvDataObjectContainer commandData = processingData.getCommandApdu().getCommandDataObjectContainer();

			// extract Session Context ID from APDU
			sessionContextIdentifier = extractSessionContextId(commandData);

			caOid = extractCaOidFromCommandData(commandData);

			KeyIdentifier keyIdentifier = extractKeyIdentifierFromCommandData(commandData);
			OidIdentifier caOidIdentifier = new OidIdentifier(caOid);
			KeyObject keyObject = getkeyObjectForKeyIdentifier(keyIdentifier, caOidIdentifier);

			if (keyObject instanceof KeyPairObject keyPairObject) {
				staticKeyPairPicc = keyPairObject.getKeyPair();
			}
			else {
				ResponseApdu resp = new ResponseApdu(PlatformUtil.SW_4984_REFERENCE_DATA_NOT_USABLE);
				processingData.updateResponseAPDU(this, "The domain parameters could not be extracted from the referenced key", resp);
				return;
			}

			keyReference = keyObject.getPrimaryIdentifier().getInteger();

			/* CA domain parameters */
			caDomainParameters = Tr03110Utils.getDomainParameterSetFromKey(staticKeyPairPicc.getPublic());

			cryptoSupport = caOid.getCryptoSupport();

			ResponseApdu resp = new ResponseApdu(Iso7816.SW_9000_NO_ERROR);
			processingData.updateResponseAPDU(this, "Command Set AT successfully processed", resp);
		}
		catch (ProcessingException e) {
			logException(e.getMessage(), e, LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			ResponseApdu resp = new ResponseApdu(PlatformUtil.convertTo4xxxStatusWord(e.getStatusWord()));
			processingData.updateResponseAPDU(this, e.getMessage(), resp);
		}
	}

	/**
	 * This method reconstructs the PCD's public key sent with General Authenticate
	 *
	 * @param publicKeyMaterialPcd
	 *            encoded kley material of the PCD's public key
	 * @return the PCD's public key
	 */
	protected PublicKey reconstructEphemeralPublicKeyPcd(byte[] publicKeyMaterialPcd)
	{
		PublicKey ephemeralPublicKeyPcd;

		try {
			ephemeralPublicKeyPcd = caDomainParameters.reconstructPublicKey(publicKeyMaterialPcd);
			log("PCD's  ephemeral public " + keyAgreementAlgorithmName + " key is " + new TlvDataObjectContainer(ephemeralPublicKeyPcd.getEncoded()), LogLevel.TRACE,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		}
		catch (IllegalArgumentException e) {
			throw processingException(Iso7816.SW_6A80_WRONG_DATA, e.getMessage(), e);
		}
		catch (RuntimeException e) {
			throw processingException(Iso7816.SW_6FFF_IMPLEMENTATION_ERROR, e.getMessage(), e);
		}

		return ephemeralPublicKeyPcd;
	}

	/**
	 * This method checks that the PCD's public key matches the compressed key received during previous TA
	 *
	 * @param ephemeralPublicKeyPcd
	 *            the PCD's public key
	 */
	protected void assertEphemeralPublicKeyPcdMatchesCompressedKeyReceivedDuringTa(PublicKey ephemeralPublicKeyPcd)
	{
		// compare expected PCD's (compressed) public key with the key previously received during TA
		byte[] ephemeralPublicKeyPcdCompressedExpected;

		ephemeralPublicKeyPcdCompressedExpected = caDomainParameters.comp(ephemeralPublicKeyPcd);

		byte[] ephemeralPublicKeyPcdCompressedReceived = getEphemeralPublicKeyPcdFromTa();

		if (ephemeralPublicKeyPcdCompressedReceived == null) {
			throw new ProcessingException(Iso7816.SW_6982_SECURITY_STATUS_NOT_SATISFIED, "PICC's compressed ephemeral public key from TA is missing. Maybe TA was not performed.");
		}

		log("expected compressed PCD's ephemeral public " + keyAgreementAlgorithmName + " key of " + ephemeralPublicKeyPcdCompressedExpected.length + BYTES_LENGTH_IS
				+ HexString.encode(ephemeralPublicKeyPcdCompressedExpected), LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		log("received compressed PCD's ephemeral public " + keyAgreementAlgorithmName + " key of " + ephemeralPublicKeyPcdCompressedReceived.length + BYTES_LENGTH_IS
				+ HexString.encode(ephemeralPublicKeyPcdCompressedReceived), LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

		if (Arrays.equals(ephemeralPublicKeyPcdCompressedExpected, ephemeralPublicKeyPcdCompressedReceived)) {
			log("compressed representation of PCD's ephemeral public " + caDomainParameters.getKeyAgreementAlgorithm() + " key matches the one received during previous TA", LogLevel.DEBUG,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		}
		else {
			throw new ProcessingException(Iso7816.SW_6984_REFERENCE_DATA_NOT_USABLE,
					"compressed representation of PCD's public " + keyAgreementAlgorithmName + " key does NOT match the one received during previous TA");
		}
	}

	/**
	 * This method performs the ca key agreement
	 *
	 * @param staticPrivateKeyPicc
	 *            the private key to use
	 * @param ephemeralPublicKeyPcd
	 *            the public key to use
	 * @return the shared secret
	 */
	protected byte[] performKeyAgreement(PrivateKey staticPrivateKeyPicc, PublicKey ephemeralPublicKeyPcd)
	{
		// perform key agreement
		KeyAgreement keyAgreement;
		byte[] sharedSecret = null;

		try {
			keyAgreement = KeyAgreement.getInstance(caOid.getKeyAgreementName(), Crypto.getCryptoProvider());
			keyAgreement.init(staticPrivateKeyPicc);
			keyAgreement.doPhase(ephemeralPublicKeyPcd, true);
			sharedSecret = keyAgreement.generateSecret();
		}
		catch (InvalidKeyException e) {
			throw processingException(Iso7816.SW_6A80_WRONG_DATA, "invalid key", e);
		}
		catch (NoSuchAlgorithmException | IllegalStateException e) {
			throw processingException(Iso7816.SW_6FFF_IMPLEMENTATION_ERROR, e.getMessage(), e);
		}

		log("shared secret K of " + sharedSecret.length + BYTES_LENGTH_IS + HexString.encode(sharedSecret), LogLevel.DEBUG,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

		return sharedSecret;
	}

	/**
	 * This method computes the CA session keys
	 *
	 * @param sharedSecret
	 *            the shared secret used to compute the session keys
	 * @param rPiccNonce
	 *            the PICC's nonce r used to generate the session keys
	 */
	protected void computeSessionKeys(byte[] sharedSecret, byte[] rPiccNonce)
	{
		// compute session keys
		int keyLengthInBytes = caOid.getSymmetricCipherKeyLengthInBytes();
		KeyDerivationFunction kdf = new KeyDerivationFunction(keyLengthInBytes);

		log("computing " + getIDString() + " session keys", LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		log("shared secret is: " + HexString.encode(sharedSecret), LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		log("nonce is        : " + HexString.encode(rPiccNonce), LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		log("key length specified by " + getIDString() + " OID " + caOid + " is: " + keyLengthInBytes, LogLevel.DEBUG,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

		byte[] keyMaterialMac = kdf.deriveMAC(sharedSecret, rPiccNonce);
		byte[] keyMaterialEnc = kdf.deriveENC(sharedSecret, rPiccNonce);

		log("chip's session key for MAC of " + keyMaterialMac.length + BYTES_LENGTH_IS + HexString.encode(keyMaterialMac), LogLevel.DEBUG,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		log("chip's session key for ENC of " + keyMaterialMac.length + BYTES_LENGTH_IS + HexString.encode(keyMaterialEnc), LogLevel.DEBUG,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

		secretKeySpecMAC = cryptoSupport.generateSecretKeySpecMac(keyMaterialMac);
		secretKeySpecENC = cryptoSupport.generateSecretKeySpecCipher(keyMaterialEnc);
	}

	/**
	 * This method generates the PICC's nonce r
	 *
	 * @return the PICC's nonce r
	 */
	protected byte[] generateRPiccNonce()
	{
		// get nonce r_PICC
		int nonceSizeInBytes = 8;
		byte[] rPiccNonce = new byte[nonceSizeInBytes];
		Crypto.getSecureRandom().nextBytes(rPiccNonce);
		log("nonce r_PICC of " + nonceSizeInBytes + BYTES_LENGTH_IS + HexString.encode(rPiccNonce), LogLevel.DEBUG,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		return rPiccNonce;
	}

	/**
	 * This method computes the PICC's authentication token
	 *
	 * @param caDomainParameters
	 *            the domain parameters to be used
	 * @param caOid
	 *            the CA OID to be used
	 * @param ephemeralPublicKeyPcd
	 *            the PCD's ephemeral public key
	 * @param cryptoSupport
	 *            the crypto support to be used
	 * @param secretKeySpecMAC
	 *            the MAC secret key spec to be used
	 * @return the PICC's authentication token
	 */
	protected static byte[] computeAuthenticationTokenTpicc(DomainParameterSet caDomainParameters, CaOid caOid, PublicKey ephemeralPublicKeyPcd, CryptoSupport cryptoSupport,
			SecretKeySpec secretKeySpecMAC)
	{
		// compute authentication token T_PICC
		TlvDataObjectContainer authenticationTokenInput = buildAuthenticationTokenInput(ephemeralPublicKeyPcd, caDomainParameters, caOid);
		log(AbstractCaProtocol.class, "authentication token raw data " + authenticationTokenInput, LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		byte[] authenticationTokenTpicc = Arrays.copyOf(cryptoSupport.macAuthenticationToken(authenticationTokenInput.toByteArray(), secretKeySpecMAC), 8);
		log(AbstractCaProtocol.class, "PICC's authentication token T_PICC of " + authenticationTokenTpicc.length + BYTES_LENGTH_IS + HexString.encode(authenticationTokenTpicc), LogLevel.DEBUG,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

		return authenticationTokenTpicc;
	}

	/**
	 * This method computes the PICC's authentication token
	 *
	 * @param ephemeralPublicKeyPcd
	 *            the PCD's ephemeral public key
	 * @return the PICC's authentication token
	 */
	protected byte[] computeAuthenticationTokenTpicc(PublicKey ephemeralPublicKeyPcd)
	{
		return computeAuthenticationTokenTpicc(caDomainParameters, caOid, ephemeralPublicKeyPcd, cryptoSupport, secretKeySpecMAC);
	}

	/**
	 * This method prepares the response data to be sent within the response APDU
	 *
	 * @param rPiccNonce
	 *            the PICC's nonce r
	 * @param authenticationTokenTpicc
	 *            the PICC's authentication token
	 * @return the response data to be sent within the response APDU
	 */
	protected TlvValue prepareResponseData(byte[] rPiccNonce, byte[] authenticationTokenTpicc)
	{
		// create and prepare response APDU
		ConstructedTlvDataObject constructed7C = new ConstructedTlvDataObject(TAG_7C);

		if (rPiccNonce != null) {
			PrimitiveTlvDataObject primitive81 = new PrimitiveTlvDataObject(TAG_81, rPiccNonce);
			log("primitive tag 81 is: " + primitive81, LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			constructed7C.addTlvDataObject(primitive81);
		}

		if (authenticationTokenTpicc != null) {
			PrimitiveTlvDataObject primitive82 = new PrimitiveTlvDataObject(TAG_82, authenticationTokenTpicc);
			log("primitive tag 82 is: " + primitive82, LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			constructed7C.addTlvDataObject(primitive82);
		}

		log("response data to be sent is: " + constructed7C, LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

		// create and propagate response APDU
		return new TlvDataObjectContainer(constructed7C);
	}

	/**
	 * This method propagates the session keys to be used for secure messaging
	 */
	protected void propagateSessionKeys()
	{
		// create and propagate new secure messaging data provider
		SmDataProviderTr03110 smDataProvider;
		try {
			smDataProvider = new SmDataProviderTr03110(this.secretKeySpecENC, this.secretKeySpecMAC);
			processingData.addUpdatePropagation(this, "init SM after successful CA", smDataProvider);
		}
		catch (CryptoException e) {
			throw processingException(Iso7816.SW_6FFF_IMPLEMENTATION_ERROR, "Unable to initialize new secure messaging", e);
		}
	}

	/**
	 * This method retrieves the PCD's public key material from the received General Authenticate APDU
	 *
	 * @return the PCD's public key material
	 */
	protected byte[] getPcdPublicKeyMaterialFromApdu()
	{
		// retrieve command data
		TlvDataObjectContainer commandData = processingData.getCommandApdu().getCommandDataObjectContainer();

		// retrieve PCD's public key
		TlvDataObject tlvObject = commandData.getTlvDataObject(getPathToPublicKeyTag());

		if (tlvObject == null) {
			throw new ProcessingException(Iso7816.SW_6A88_REFERENCE_DATA_NOT_FOUND, "Missing required public key data");
		}

		byte[] pcdPublicKeyMaterial = tlvObject.getValueField();

		keyAgreementAlgorithmName = caDomainParameters.getKeyAgreementAlgorithm();
		log("PCD's ephemeral public " + keyAgreementAlgorithmName + " key material of " + pcdPublicKeyMaterial.length + BYTES_LENGTH_IS + HexString.encode(pcdPublicKeyMaterial), LogLevel.TRACE,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));

		return pcdPublicKeyMaterial;
	}

	/**
	 * This method returns the {@link TlvPath} referencing the public key reference tag in a command data object.
	 *
	 * @return the {@link TlvPath} referencing the public key reference tag in a command data object.
	 */
	public TlvPath getPathToPublicKeyTag()
	{
		return new TlvPath(new TlvTag((byte) 0x7C), new TlvTag((byte) 0x80));
	}

	/**
	 * This method performs the processing of the CA General Authenticate
	 * command.
	 */
	public void processCommandGeneralAuthenticate()
	{
		try {
			byte[] pcdPublicKeyMaterial = getPcdPublicKeyMaterialFromApdu();
			PublicKey ephemeralPublicKeyPcd = reconstructEphemeralPublicKeyPcd(pcdPublicKeyMaterial);
			assertEphemeralPublicKeyPcdMatchesCompressedKeyReceivedDuringTa(ephemeralPublicKeyPcd);
			byte[] sharedSecret = performKeyAgreement(staticKeyPairPicc.getPrivate(), ephemeralPublicKeyPcd);
			byte[] rPiccNonce = generateRPiccNonce();
			computeSessionKeys(sharedSecret, rPiccNonce);
			byte[] authenticationTokenTpicc = computeAuthenticationTokenTpicc(ephemeralPublicKeyPcd);
			propagateSessionKeys();

			storeCurrentSessionContext();

			AbstractSecMechanism mechanism = createSecMechanism(caOid, keyReference, ephemeralPublicKeyPcd);
			processingData.addUpdatePropagation(this, "Updated security status with chip authentication information", new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, mechanism));

			TlvValue responseData = prepareResponseData(rPiccNonce, authenticationTokenTpicc);

			publishSessionContextId();

			ResponseApdu resp = new ResponseApdu(responseData, Iso7816.SW_9000_NO_ERROR);
			processingData.updateResponseAPDU(this, "Command General Authenticate successfully processed", resp);

			/*
			 * Request removal of this instance from the stack.
			 * Protocol either successfully completed or failed.
			 * In either case protocol is completed.
			 */
			processingData.addUpdatePropagation(this, "Command General Authenticate successfully processed - Protocol CAv" + getVersion() + " completed", new ProtocolUpdate(true));
		}
		catch (ProcessingException e) {
			logException(e.getMessage(), e, LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			ResponseApdu resp = new ResponseApdu(e.getStatusWord());
			processingData.updateResponseAPDU(this, e.getMessage(), resp);
		}
	}

	/**
	 * This method creates the {@link AbstractSecMechanism} to be set by this protocol.
	 *
	 * @param caOid
	 *            the used CA OID
	 * @param keyReference
	 *            the used PICC's public key reference
	 * @param ephemeralPublicKeyPcd
	 *            the used PCD's public key
	 * @return the resulting container object
	 */
	public AbstractSecMechanism createSecMechanism(CaOid caOid, int keyReference, PublicKey ephemeralPublicKeyPcd)
	{
		return new ChipAuthenticationMechanism(caOid, keyReference, ephemeralPublicKeyPcd);
	}

	/**
	 * This method tries to store the currently active session context.
	 * The session context is stored for a session context identifier >= 0.
	 * The session context is not stored for a session context identifier < 0 indicating that no identifier has been provided.
	 */
	protected void storeCurrentSessionContext()
	{
		int currentSessionContextId = getCurrentSessionContextId();

		if (currentSessionContextId >= 0) {
			// save current session if it defines a session ID (default session always provides 0)
			log("currently active session (" + currentSessionContextId + ") will be stored", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
			processingData.addUpdatePropagation(this, "Inform the SecStatus to store the session context",
					new SecStatusStoreUpdatePropagation(SecurityEvent.STORE_SESSION_CONTEXT, currentSessionContextId));
		}
		else {
			log("currently active session will NOT be stored", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		}
	}

	/**
	 * This method publishes the CA session context id.
	 * The session context id is published for a session context identifier > 0.
	 * The session context id is not published for a session context identifier < 0 indicating that no identifier has been provided.
	 * An error is thrown for a session context identifier 0 as this MUST NOT be used to store a CA session context.
	 */
	protected void publishSessionContextId()
	{
		// store the new session context id provided in MSE: setAT
		if (sessionContextIdentifier == 0) {
			// TR-03110 Part 3, Draft 3, B.11.3.
			// "The identifier 0 is reserved for the default Session Context and MUST NOT be used for storing a Chip Authentication Session Context"
			throw new ProcessingException(SW_6A80_WRONG_DATA, "The identifier 0 is reserved for the default Session Context and MUST NOT be used for storing a Chip Authentication Session Context");
		}
		else {
			SessionContextIdMechanism scim = new SessionContextIdMechanism(sessionContextIdentifier);
			processingData.addUpdatePropagation(this, "Security status updated with SessionContextIdMechanism", new SecStatusMechanismUpdatePropagation(SecContext.APPLICATION, scim));
		}
	}

	/**
	 * Returns the current Session Context ID to use from the SecStatus
	 *
	 * @return the Session Context ID
	 */
	protected int getCurrentSessionContextId()
	{
		int id = CONTEXT_SESSION_ID_FOR_VOLATILE_SESSIONS;

		Collection<Class<? extends SecMechanism>> wantedMechanisms = new HashSet<>();
		wantedMechanisms.add(SessionContextIdMechanism.class);
		Collection<SecMechanism> currentMechanisms = cardState.getCurrentMechanisms(SecContext.APPLICATION, wantedMechanisms);

		for (SecMechanism secMechanism : currentMechanisms) {
			if (secMechanism instanceof SessionContextIdMechanism sessionContextIdMechanism) {
				id = sessionContextIdMechanism.getSessionContextId();
				break;
			}
		}

		return id;
	}

	/**
	 * This method retrieves the PCD's ephemeral public key material received during TA
	 *
	 * @return the PCD's ephemeral public key material
	 */
	protected byte[] getEphemeralPublicKeyPcdFromTa()
	{
		byte[] ephemeralPublicKeyPcdCompressedReceived = null;

		Collection<Class<? extends SecMechanism>> wantedMechanisms = new HashSet<>();
		wantedMechanisms.add(TerminalAuthenticationMechanism.class);
		Collection<SecMechanism> currentMechanisms = cardState.getCurrentMechanisms(SecContext.APPLICATION, wantedMechanisms);

		for (SecMechanism secMechanism : currentMechanisms) {
			if (secMechanism instanceof TerminalAuthenticationMechanism terminalAuthenticationMechanism) {
				ephemeralPublicKeyPcdCompressedReceived = terminalAuthenticationMechanism.getCompressedTerminalEphemeralPublicKey();
				break; // there is at most one TerminalAuthenticationMechanism
			}
		}

		return ephemeralPublicKeyPcdCompressedReceived;
	}

	/**
	 * This method returns the version of this protocol
	 *
	 * @return the version of this protocol
	 */
	protected byte getVersion()
	{
		return 2;
	}
	
	protected boolean isCaInfoNeededInPublicSecInfos() {
		return true;
	}

	/**
	 * Decides whether the {@link SecInfoPublicity#AUTHENTICATED} SecInfos (EF.CardSecurity) carry a
	 * PrivilegedTerminalInfo for privileged keys. TR-03110 v2.21 Part 3 A.1.2.2 only requires it there if
	 * EF.CardAccess contains none. Since the {@link SecInfoPublicity#PUBLIC} SecInfos always contain one, it is
	 * optional here.
	 *
	 * @return true if EF.CardSecurity repeats the PrivilegedTerminalInfo of EF.CardAccess, false if it omits it
	 */
	protected boolean isPrivilegedTerminalInfoInAuthenticatedSecInfos() {
		return true;
	}

	@Override
	public Collection<TlvDataObject> getSecInfos(SecInfoPublicity publicity, MasterFile mf)
	{

		OidIdentifier caOidIdentifier = new OidIdentifier(id_CA);

		Collection<CardObject> caKeyCardObjects = mf.findChildren(new KeyIdentifier(), caOidIdentifier);

		ArrayList<TlvDataObject> secInfos = new ArrayList<>();
		ArrayList<TlvDataObject> privilegedSecInfos = new ArrayList<>();
		ArrayList<TlvDataObject> unprivilegedPublicKeyInfos = new ArrayList<>();
		ArrayList<TlvDataObject> privilegedPublicKeyInfos = new ArrayList<>();

		HashMap<KeyPairObject, Integer> caKeyPairObjects = new HashMap<>();

		for (CardObject curObject : caKeyCardObjects) {
			if (curObject instanceof KeyPairObject curKey) {
				int keyId = getKeyId(curKey);
				// skip keys that dont't provide a keyId
				if (keyId != -1) {
					caKeyPairObjects.put(curKey, keyId);
				}
			}
		}

		numberOfKeyObjects = caKeyPairObjects.size();

		for (Map.Entry<KeyPairObject, Integer> caKeyPairEntry : caKeyPairObjects.entrySet()) {
			KeyPairObject curKey = caKeyPairEntry.getKey();

			// cached values
			byte[] genericCaOidBytes = null;
			int keyId = caKeyPairEntry.getValue();

			// construct and add ChipAuthenticationInfo object(s)
			Collection<CardObjectIdentifier> identifiers = curKey.getAllIdentifiers();
			for (CardObjectIdentifier curIdentifier : identifiers) {
				if (curIdentifier instanceof OidIdentifier oidIdentifier) {
					Oid curOid = oidIdentifier.getOid();
					if (curOid.startsWithPrefix(id_CA)) {
						byte[] oidBytes = curOid.toByteArray();
						genericCaOidBytes = Arrays.copyOfRange(oidBytes, 0, 9);

						ConstructedTlvDataObject caInfo = constructChipAuthenticationInfoObject(curOid, keyId);

						if (caInfo != null) {
							if (curKey.isPrivilegedOnly()) {
								privilegedSecInfos.add(caInfo);
							}
							else {
								if ((publicity == SecInfoPublicity.PUBLIC && isCaInfoNeededInPublicSecInfos()) || publicity != SecInfoPublicity.PUBLIC) {
									secInfos.add(caInfo);
									
								}
							}
						}
					}
				}
			}

			if (genericCaOidBytes == null) {
				log("CA key " + keyId + " has no CA OID, no SecInfos created for it", LogLevel.WARN, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
				continue;
			}

			// extract required data from curKey
			PublicKey publicKey = curKey.getKeyPair().getPublic();
			ConstructedTlvDataObject algorithmIdentifier = constructAlgorithmIdentifier(publicKey);
			PrimitiveTlvDataObject subjectPublicKey = constructSubjectPublicKey(publicKey);

			// using standardized domain parameters if possible
			algorithmIdentifier = simplifyAlgorithmIdentifier(algorithmIdentifier);

			ConstructedTlvDataObject chipAuthenticationDomainParameterInfo = constructChipAuthenticationDomainParameterInfo(genericCaOidBytes, algorithmIdentifier, keyId);

			if (chipAuthenticationDomainParameterInfo != null) {
				if (curKey.isPrivilegedOnly()) {
					privilegedSecInfos.add(chipAuthenticationDomainParameterInfo);
				}
				else {
					secInfos.add(chipAuthenticationDomainParameterInfo);
				}
			}

			ConstructedTlvDataObject subjectPublicKeyInfo = constructSubjectPublicKeyInfo(algorithmIdentifier, subjectPublicKey);

			if ((publicity == SecInfoPublicity.AUTHENTICATED) || (publicity == SecInfoPublicity.PRIVILEGED)) {
				// always set keyId even if truly optional/not mandatory
				// another version of CA may be present so keys are no longer unique and the keyId field becomes mandatory
				ConstructedTlvDataObject chipAuthenticationPublicKeyInfo = constructChipAuthenticationPublicKeyInfo(subjectPublicKeyInfo,
						Utils.concatByteArrays(Tr03110.id_PK.toByteArray(), new byte[] { genericCaOidBytes[8] }), keyId);
				if (chipAuthenticationPublicKeyInfo != null) {
					addChipAuthenticationPublicKeyInfo(curKey.isPrivilegedOnly(), privilegedPublicKeyInfos, unprivilegedPublicKeyInfos, chipAuthenticationPublicKeyInfo);
				}
			}

		}

		// add publicKeys if publicity allows
		if ((publicity == SecInfoPublicity.AUTHENTICATED) || (publicity == SecInfoPublicity.PRIVILEGED)) {
			secInfos.addAll(unprivilegedPublicKeyInfos);
		}

		// add PrivilegedTerminalInfo if privileged keys are available
		boolean privilegedTerminalInfoAllowed = publicity != SecInfoPublicity.AUTHENTICATED
				|| isPrivilegedTerminalInfoInAuthenticatedSecInfos();
		if (privilegedTerminalInfoAllowed && privilegedSecInfos.size() + privilegedPublicKeyInfos.size() > 0) {
			// assumption: authenticated (EF.CardSecurity) is actually only available to authenticated terminals
			// assumption: privileged keys are only used for CAv2

			ConstructedTlvDataObject privilegedTerminalInfo = new ConstructedTlvDataObject(TAG_SEQUENCE);
			privilegedTerminalInfo.addTlvDataObject(new PrimitiveTlvDataObject(TAG_OID, Tr03110.id_PT.toByteArray()));
			ConstructedTlvDataObject privilegedTerminaInfoSet = new ConstructedTlvDataObject(TAG_SET);
			privilegedTerminalInfo.addTlvDataObject(privilegedTerminaInfoSet);

			// add all privileged infos (TR-03110 v2.21 Part 3 A.1.1.9, A.1.2.1,2,3)
			privilegedTerminaInfoSet.addAll(privilegedSecInfos);

			// add privileged public keys if publicity allows
			if ((publicity == SecInfoPublicity.PRIVILEGED)) {
				privilegedTerminaInfoSet.addAll(privilegedPublicKeyInfos);
			}

			secInfos.add(privilegedTerminalInfo);
		}

		return secInfos;
	}

	protected void addChipAuthenticationPublicKeyInfo(boolean isPrivilegedOnly, ArrayList<TlvDataObject> privilegedPublicKeyInfos, ArrayList<TlvDataObject> unprivilegedPublicKeyInfos,
			ConstructedTlvDataObject caPublicKeyInfo)
	{
		if (isPrivilegedOnly) {
			privilegedPublicKeyInfos.add(caPublicKeyInfo);
		}
		else {
			unprivilegedPublicKeyInfos.add(caPublicKeyInfo);
		}
	}

	protected ConstructedTlvDataObject constructChipAuthenticationInfoObject(Oid oid, int keyId)
	{
		if (isKeyIdNeeded() || isKeyIdForced()) {
			return CaSecInfoHelper.constructChipAuthenticationInfoObject(oid, getVersion(), keyId);
		}
		return CaSecInfoHelper.constructChipAuthenticationInfoObject(oid, getVersion());
	}

	protected PrimitiveTlvDataObject constructSubjectPublicKey(PublicKey publicKey)
	{
		return CaSecInfoHelper.constructSubjectPublicKey(publicKey);
	}

	protected ConstructedTlvDataObject constructAlgorithmIdentifier(PublicKey publicKey)
	{
		return CaSecInfoHelper.constructAlgorithmIdentifier(publicKey);
	}

	protected ConstructedTlvDataObject constructChipAuthenticationDomainParameterInfo(byte[] genericCaOidBytes, TlvDataObject algorithmIdentifier, int keyId)
	{
		if (isKeyIdNeeded() || isKeyIdForced()) {
			return CaSecInfoHelper.constructChipAuthenticationDomainParameterInfo(genericCaOidBytes, algorithmIdentifier, keyId);
		}
		return CaSecInfoHelper.constructChipAuthenticationDomainParameterInfo(genericCaOidBytes, algorithmIdentifier);
	}

	protected ConstructedTlvDataObject constructSubjectPublicKeyInfo(ConstructedTlvDataObject algorithmIdentifier, PrimitiveTlvDataObject subjectPublicKey)
	{
		return CaSecInfoHelper.constructSubjectPublicKeyInfo(algorithmIdentifier, subjectPublicKey);
	}

	protected ConstructedTlvDataObject constructChipAuthenticationPublicKeyInfo(ConstructedTlvDataObject subjectPublicKeyInfo, byte[] objectIdentifierBytes, int keyId)
	{
		if (isKeyIdNeeded() || isKeyIdForced()) {
			return CaSecInfoHelper.constructChipAuthenticationPublicKeyInfo(subjectPublicKeyInfo, objectIdentifierBytes, keyId);
		}
		return CaSecInfoHelper.constructChipAuthenticationPublicKeyInfo(subjectPublicKeyInfo, objectIdentifierBytes);
	}

	protected ConstructedTlvDataObject simplifyAlgorithmIdentifier(ConstructedTlvDataObject algorithmIdentifier)
	{
		if (!isAlgorithmIdentifierSimplificationAllowed())
			return algorithmIdentifier;
		return StandardizedDomainParameters.simplifyAlgorithmIdentifier(algorithmIdentifier);
	}

	/**
	 * Marks creation of optional key ID entries as forced.
	 *
	 * @return
	 */
	protected boolean isKeyIdForced()
	{
		// always set keyId even if truly optional/not mandatory
		// another version of CA may be present so keys are no longer unique and the keyId field becomes mandatory
		return true;
	}

	/**
	 *
	 * @return If key IDs are needed (for example when multiple keys are in the personalization).
	 */
	private boolean isKeyIdNeeded()
	{
		return numberOfKeyObjects >= 2;
	}
	
	protected boolean isAlgorithmIdentifierSimplificationAllowed () {
		return true;
	}

	public SecretKeySpec getSecretKeySpecMAC()
	{
		return secretKeySpecMAC;
	}

	public SecretKeySpec getSecretKeySpecENC()
	{
		return secretKeySpecENC;
	}

	private static ProcessingException processingException(short statusWord, String message, Throwable cause) {
		ProcessingException exception = new ProcessingException(statusWord, message);
		exception.initCause(cause);
		return exception;
	}

	private static int getKeyId(KeyPairObject key) {
		for (CardObjectIdentifier curIdentifier : key.getAllIdentifiers()) {
			if (curIdentifier instanceof KeyIdentifier keyIdentifier) {
				return keyIdentifier.getKeyReference();
			}
		}
		return -1;
	}

}
