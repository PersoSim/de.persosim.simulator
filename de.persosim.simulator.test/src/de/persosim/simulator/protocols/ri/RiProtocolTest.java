package de.persosim.simulator.protocols.ri;

import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.security.KeyPair;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import javax.crypto.KeyAgreement;

import org.globaltester.cryptoprovider.Crypto;
import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.apdu.CommandApdu;
import de.persosim.simulator.apdu.CommandApduFactory;
import de.persosim.simulator.cardobjects.KeyIdentifier;
import de.persosim.simulator.cardobjects.KeyPairObject;
import de.persosim.simulator.crypto.certificates.CertificateExtension;
import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.platform.Iso7816;
import de.persosim.simulator.processing.ProcessingData;
import de.persosim.simulator.protocols.Oid;
import de.persosim.simulator.protocols.pace.TestCardStateAccessor;
import de.persosim.simulator.protocols.pace.TestMasterFile;
import de.persosim.simulator.protocols.ta.Authorization;
import de.persosim.simulator.protocols.RoleOid;
import de.persosim.simulator.protocols.ta.TerminalAuthenticationMechanism;
import de.persosim.simulator.protocols.ta.TerminalType;
import de.persosim.simulator.secstatus.AuthorizationStore;
import de.persosim.simulator.secstatus.EffectiveAuthorizationMechanism;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;
import de.persosim.simulator.tlv.TlvConstants;
import de.persosim.simulator.tlv.TlvDataObject;
import de.persosim.simulator.utils.BitField;
import de.persosim.simulator.utils.HexString;
import de.persosim.simulator.utils.Utils;

/**
 * Restricted Identification as a terminal drives it: MSE:Set AT selects the card's RI key, General
 * Authenticate hands over the sector's public key and gets the sector-specific identifier back.
 * <p>
 * What this test does: The card's key pair is generated, the sector key is the one the command carries,
 * and the expected identifier is computed here with plain JCE - {@code SHA-256(ECDH(card private key, sector public key))} -
 * so the test says what the protocol has to compute.
 */
public class RiProtocolTest extends PersoSimTestCase {

	/** The key reference of the card's RI key, as the MSE command names it. */
	private static final int RI_KEY_ID = 1;
	/** What {@code id-RI-ECDH-SHA-256} (…2.2.5.2.3) prescribes. The command below carries that OID. */
	private static final String HASH_ALGORITHM = "SHA-256";

	/**
	 * General Authenticate with the sector public key of the first sector (tag A0): the RI OID, the
	 * brainpoolP256r1 domain parameters and the sector's public point.
	 */
	private static final String GENERAL_AUTHENTICATE = "00 86 00 00 00 01 25 7C 82 01 21 A0 82 01 1D 06 0A 04 00"
			+ " 7F 00 07 02 02 05 02 03 81 20 A9 FB 57 DB A1 EE A9 BC 3E 66 0A 90 9D 83 8D 72 6E 3B F6 23 D5 26"
			+ " 20 28 20 13 48 1D 1F 6E 53 77 82 20 7D 5A 09 75 FC 2C 30 57 EE F6 75 30 41 7A FF E7 FB 80 55 C1"
			+ " 26 DC 5C 6C E9 4A 4B 44 F3 30 B5 D9 83 20 26 DC 5C 6C E9 4A 4B 44 F3 30 B5 D9 BB D7 7C BF 95 84"
			+ " 16 29 5C F7 E1 CE 6B CC DC 18 FF 8C 07 B6 84 41 04 8B D2 AE B9 CB 7E 57 CB 2C 4B 48 2F FC 81 B7"
			+ " AF B9 DE 27 E1 E3 BD 23 C2 3A 44 53 BD 9A CE 32 62 54 7E F8 35 C3 DA C4 FD 97 F8 46 1A 14 61 1D"
			+ " C9 C2 77 45 13 2D ED 8E 54 5C 1D 54 C7 2F 04 69 97 85 20 A9 FB 57 DB A1 EE A9 BC 3E 66 0A 90 9D"
			+ " 83 8D 71 8C 39 7A A3 B5 61 A6 F7 90 1E 0E 82 97 48 56 A7 86 41 04 5D 3B 49 C8 EE 25 02 95 F7 C0"
			+ " EF 6A 1A E8 10 C4 B9 E1 F5 F8 0D 31 6D C9 AD AD 16 08 0C 17 84 CF 88 1E E0 A3 75 BC A1 B5 3C 98"
			+ " F3 AC 39 FD 0C A9 0C E3 1D 2D 82 76 D3 CF B3 2B 31 6B A0 22 10 23 87 01 01 00 00";

	/** MSE:Set AT naming the RI OID (tag 80) and the key reference (tag 84). */
	private static final String SET_AT = "00 22 41 A4 0F 80 0A 04 00 7F 00 07 02 02 05 02 03 84 01 01";

	private TestMasterFile testMf;
	private TestCardStateAccessor testCardState;
	private RiProtocol protocol;
	private KeyPair cardKeyPair;

	@Before
	public void setUp() throws Exception {
		testMf = new TestMasterFile();
		testCardState = new TestCardStateAccessor(testMf);
		protocol = new RiProtocol();
		protocol.setCardStateAccessor(testCardState);

		cardKeyPair = ProfileHelper.generateNewECKeyPair();
		testMf.addChild(new KeyPairObject(cardKeyPair, new KeyIdentifier(RI_KEY_ID)));

		// The state a Terminal Authentication leaves behind: the terminal type, the hash algorithm for the sector keys
		// and the hash of the key the command below carries. Without both mechanisms the protocol answers 6985, which
		// the negative cases use.
		givenTerminalAuthentication(TerminalType.AT, sectorPublicKeyHash());
	}

	/**
	 * The card returns the hashed shared secret of its own key and the sector's key. This is the pseudonym a sector
	 * gets, and the reason a profile must not share its RI keys.
	 */
	@Test
	public void testTheSectorIdentifierIsTheHashedSharedSecret() throws Exception {
		process(SET_AT);

		ProcessingData response = process(GENERAL_AUTHENTICATE);

		assertEquals("Statusword is not 9000", Iso7816.SW_9000_NO_ERROR,
				response.getResponseApdu().getStatusWord());
		ConstructedTlvDataObject answer = new ConstructedTlvDataObject(
				response.getResponseApdu().getData().toByteArray());
		TlvDataObject identifier = answer.getTlvDataObject(TlvConstants.TAG_81);
		assertNotNull("the answer carries no sector identifier: " + answer, identifier);
		assertArrayEquals("the sector identifier is not SHA-256 over the shared secret",
				expectedSectorIdentifier(), identifier.getValueField());
	}

	/** MSE:Set AT selects the key by its reference. Without it General Authenticate has nothing to compute with. */
	@Test
	public void testGeneralAuthenticateNeedsTheSelectedKey() throws Exception {
		ProcessingData selection = process(SET_AT);
		assertEquals("MSE:Set AT was not accepted", Iso7816.SW_9000_NO_ERROR,
				selection.getResponseApdu().getStatusWord());

		protocol.reset();
		RiProtocol withoutSelection = new RiProtocol();
		withoutSelection.setCardStateAccessor(testCardState);
		ProcessingData processingData = new ProcessingData();
		processingData.updateCommandApdu(this, "general authenticate APDU",
				CommandApduFactory.createCommandApdu(HexString.toByteArray(GENERAL_AUTHENTICATE)));
		withoutSelection.process(processingData);

		assertNotEquals("a General Authenticate without a selected key was answered with 9000",
				Iso7816.SW_9000_NO_ERROR,
				processingData.getResponseApdu().getStatusWord());
	}

	/**
	 * The sector key has to be the one whose hash the terminal committed during Terminal Authentication.
	 * Otherwise a terminal could ask for the pseudonym of a sector it never proved to belong to.
	 */
	@Test
	public void testASectorKeyThatWasNotCommittedIsRefused() throws Exception {
		byte[] otherHash = sectorPublicKeyHash();
		otherHash[0] ^= 0xFF;
		givenTerminalAuthentication(TerminalType.AT, otherHash);
		process(SET_AT);

		ProcessingData response = process(GENERAL_AUTHENTICATE);

		assertArrayEquals("a sector key that was not committed was accepted",
				Utils.toUnsignedByteArray(Iso7816.SW_6A80_WRONG_DATA),
				response.getResponseApdu().toByteArray());
	}

	/** Restricted Identification is for authentication terminals: any other type is refused. */
	@Test
	public void testOnlyAnAuthenticationTerminalMayAsk() throws Exception {
		givenTerminalAuthentication(TerminalType.IS, sectorPublicKeyHash());
		process(SET_AT);

		ProcessingData response = process(GENERAL_AUTHENTICATE);

		assertArrayEquals("Statusword is not 6985",
				Utils.toUnsignedByteArray(Iso7816.SW_6985_CONDITIONS_OF_USE_NOT_SATISFIED),
				response.getResponseApdu().toByteArray());
	}

	/** It also requires a Terminal Authentication: an empty security status is no basis for a pseudonym. */
	@Test
	public void testWithoutAPrecedingTerminalAuthentication() throws Exception {
		testCardState = new TestCardStateAccessor(testMf);
		protocol = new RiProtocol();
		protocol.setCardStateAccessor(testCardState);
		process(SET_AT);

		ProcessingData response = process(GENERAL_AUTHENTICATE);

		assertArrayEquals("Statusword is not 6985",
				Utils.toUnsignedByteArray(Iso7816.SW_6985_CONDITIONS_OF_USE_NOT_SATISFIED),
				response.getResponseApdu().toByteArray());
	}

	/** A privileged key may only be used by a terminal carrying the Restricted Identification bit. */
	@Test
	public void testAPrivilegedKeyNeedsTheAuthorisationBit() throws Exception {
		testMf = new TestMasterFile();
		testMf.addChild(new KeyPairObject(cardKeyPair, new KeyIdentifier(RI_KEY_ID), true));
		testCardState = new TestCardStateAccessor(testMf);
		protocol = new RiProtocol();
		protocol.setCardStateAccessor(testCardState);
		givenTerminalAuthentication(TerminalType.AT, sectorPublicKeyHash(), new BitField(38));
		process(SET_AT);

		ProcessingData response = process(GENERAL_AUTHENTICATE);

		assertArrayEquals("a privileged key was used without the authorisation bit",
				Utils.toUnsignedByteArray(Iso7816.SW_6982_SECURITY_STATUS_NOT_SATISFIED),
				response.getResponseApdu().toByteArray());
	}

	/** Negative test: MSE:Set AT without tag 80 (cryptographic mechanism reference data). */
	@Test
	public void testManageSecurityEnvironment_MissingCryptoMechRefData() throws Exception {
		ProcessingData response = process("002241A403840129");

		assertArrayEquals("Statusword is not 6A88",
				Utils.toUnsignedByteArray(Iso7816.SW_6A88_REFERENCE_DATA_NOT_FOUND),
				response.getResponseApdu().toByteArray());
	}

	// ---------------------------------------------------------------- the fixture

	/** Puts the outcome of a Terminal Authentication into the security status, with the bit RI needs. */
	private void givenTerminalAuthentication(TerminalType terminalType, byte[] firstSectorPublicKeyHash) {
		givenTerminalAuthentication(terminalType, firstSectorPublicKeyHash, new BitField(38).flipBit(2));
	}

	private void givenTerminalAuthentication(TerminalType terminalType, byte[] firstSectorPublicKeyHash,
			BitField authorization) {
		testCardState.putSecMechanism(TerminalAuthenticationMechanism.class,
				new TerminalAuthenticationMechanism(new byte[] {}, terminalType, new ArrayList<>(),
						firstSectorPublicKeyHash, null, HASH_ALGORITHM, new ArrayList<CertificateExtension>()));
		Map<Oid, Authorization> byRole = new HashMap<>();
		byRole.put(RoleOid.id_AT, new Authorization(authorization));
		AuthorizationStore authorizations = new AuthorizationStore(byRole);
		testCardState.putSecMechanism(EffectiveAuthorizationMechanism.class,
				new EffectiveAuthorizationMechanism(authorizations));
	}

	/**
	 * @return the hash the terminal committed for the sector key of the command, built the way the card rebuilds it
	 *         (the key's elements under tag 7F49)
	 */
	private byte[] sectorPublicKeyHash() throws Exception {
		ConstructedTlvDataObject rebuilt = new ConstructedTlvDataObject(TlvConstants.TAG_7F49);
		for (TlvDataObject element : sectorPublicKeyData().getTlvDataObjectContainer()) {
			rebuilt.addTlvDataObject(element);
		}
		return MessageDigest.getInstance(HASH_ALGORITHM, Crypto.getCryptoProvider())
				.digest(rebuilt.toByteArray());
	}

	/**
	 * @return the sector key as the General Authenticate command carries it (tag A0) - taken out of the
	 *         parsed command, the way the protocol reads it, so no byte counting has to be right here
	 */
	private ConstructedTlvDataObject sectorPublicKeyData() {
		CommandApdu command = CommandApduFactory
				.createCommandApdu(HexString.toByteArray(GENERAL_AUTHENTICATE.replaceAll("\\s", "")));
		ConstructedTlvDataObject dynamicAuthenticationData = (ConstructedTlvDataObject) command
				.getCommandDataObjectContainer().getTlvDataObject(TlvConstants.TAG_7C);
		return (ConstructedTlvDataObject) dynamicAuthenticationData
				.getTlvDataObject(RiOid.RI_FIRST_SECTOR_KEY_TAG);
	}

	/**
	 * @return the identifier the card has to answer, computed here with plain JCE: the ECDH secret of the
	 *         card's private key and the sector's public key, hashed
	 */
	private byte[] expectedSectorIdentifier() throws Exception {
		RiOid oid = new RiOid(sectorPublicKeyData().getTlvDataObject(TlvConstants.TAG_06).getValueField());
		PublicKey sectorPublicKey = oid.parsePublicKey(sectorPublicKeyData());
		KeyAgreement agreement = KeyAgreement.getInstance("ECDH", Crypto.getCryptoProvider());
		agreement.init(cardKeyPair.getPrivate());
		agreement.doPhase(sectorPublicKey, true);
		return MessageDigest.getInstance(HASH_ALGORITHM, Crypto.getCryptoProvider())
				.digest(agreement.generateSecret());
	}

	private ProcessingData process(String apdu) {
		ProcessingData processingData = new ProcessingData();
		processingData.updateCommandApdu(this, "APDU under test",
				CommandApduFactory.createCommandApdu(HexString.toByteArray(apdu.replaceAll("\\s", ""))));
		protocol.process(processingData);
		return processingData;
	}
}
