package de.persosim.simulator.protocols.pace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyPair;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.KeyAgreement;
import javax.crypto.spec.SecretKeySpec;

import org.globaltester.cryptoprovider.Crypto;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.PersoSim;
import de.persosim.simulator.crypto.CryptoSupport;
import de.persosim.simulator.crypto.CryptoUtil;
import de.persosim.simulator.crypto.DomainParameterSet;
import de.persosim.simulator.crypto.KeyDerivationFunction;
import de.persosim.simulator.crypto.StandardizedDomainParameters;
import de.persosim.simulator.perso.ProfileNPA01;
import de.persosim.simulator.protocols.RoleOid;
import de.persosim.simulator.protocols.Tr03110;
import de.persosim.simulator.protocols.Tr03110Utils;
import de.persosim.simulator.securemessaging.SecureMessaging;
import de.persosim.simulator.securemessaging.SmDataProviderTr03110;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;
import de.persosim.simulator.tlv.PrimitiveTlvDataObject;
import de.persosim.simulator.tlv.TlvDataObject;
import de.persosim.simulator.tlv.TlvDataObjectContainer;
import de.persosim.simulator.tlv.TlvPath;
import de.persosim.simulator.tlv.TlvTag;
import de.persosim.simulator.utils.HexString;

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

	private static final PaceOid OID = Pace.id_PACE_ECDH_GM_AES_CBC_CMAC_128;
	private static final int DOMAIN_PARAMETERS = 13;
	private static final TlvTag TAG_7C = new TlvTag((byte) 0x7C);
	private static final String WRONG_PIN = "999999";

	/** The CHAT of an authentication terminal reading data, without the "CAN allowed" right (rights 000513FF00). */
	private static final byte[] CHAT_AT = chat(HexString.toByteArray("000513FF00"));

	private PersoSim persoSim;
	private ProfileNPA01 profile;
	private final SecureRandom random = new SecureRandom();
	/** The secure messaging channel of the last successful PACE, as a terminal keeps it, or null before that. */
	private Channel channel;

	@Before
	public void setUp() {
		profile = new ProfileNPA01();
		persoSim = new PersoSim();
		persoSim.loadPersonalization(profile);
		persoSim.cardPowerUp();
	}

	@After
	public void tearDown() {
		persoSim.stopSimulator();
	}

	/** The positive control: PACE with the PIN and a CHAT is answered with the CAR of the trust point. */
	@Test
	public void testAPinRunWithAChatAnswersWithTheCar() throws Exception {
		Answer answer = pace(Tr03110.ID_PIN, profile.getPin(), CHAT_AT);

		assertEquals("PACE with the right PIN", "9000", answer.statusWord());
		assertNotNull("a run with a CHAT has to name the CAR of the trust point", answer.car());
	}

	/** A CAN run without a CHAT on a fresh card answers without a CAR. There is nothing to carry over. */
	@Test
	public void testACanRunWithoutAChatAnswersWithoutACar() throws Exception {
		Answer answer = pace(Tr03110.ID_CAN, profile.getCan(), null);

		assertEquals("PACE with the right CAN", "9000", answer.statusWord());
		assertNull("a run without a CHAT must not name a CAR", answer.car());
	}

	/**
	 * The reported scenario: two wrong PINs with a CHAT (63C2, 63C1, after which the PIN is suspended), then
	 * the right CAN without one. That CAN run resumes the PIN and must not look like an authentication with the CAN.
	 */
	@Test
	public void testTheCanAfterTwoWrongPinsDoesNotCarryTheChatOfThePinRuns() throws Exception {
		assertEquals("first wrong PIN", "63C2", pace(Tr03110.ID_PIN, WRONG_PIN, CHAT_AT).statusWord());
		assertEquals("second wrong PIN", "63C1", pace(Tr03110.ID_PIN, WRONG_PIN, CHAT_AT).statusWord());

		Answer can = pace(Tr03110.ID_CAN, profile.getCan(), null);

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
		pace(Tr03110.ID_PIN, WRONG_PIN, CHAT_AT);
		pace(Tr03110.ID_PIN, WRONG_PIN, CHAT_AT);
		pace(Tr03110.ID_CAN, profile.getCan(), null);

		Answer pin = pace(Tr03110.ID_PIN, profile.getPin(), CHAT_AT);

		assertEquals("PACE with the right PIN after the CAN", "9000", pin.statusWord());
		assertNotNull("the PIN run is the authentication and names the CAR", pin.car());
	}

	// ---------------------------------------------------------------- the terminal side of PACE

	/** The status word and the content of the answer to Mutual Authenticate. */
	private record Answer(String statusWord, byte[] car) {
	}

	/**
	 * Runs PACE as a terminal: MSE:Set AT, then the four steps of General Authenticate with generic mapping.
	 *
	 * @param passwordReference the password the card is asked to use
	 * @param password          the password the terminal knows. A wrong one makes the last step fail
	 * @param chat              the CHAT to send, or {@code null}
	 * @return the card's answer to Mutual Authenticate
	 */
	private Answer pace(byte passwordReference, String password, byte[] chat) throws Exception {
		TlvDataObjectContainer setAt = new TlvDataObjectContainer();
		setAt.addTlvDataObject(new PrimitiveTlvDataObject(new TlvTag((byte) 0x80), OID.toByteArray()));
		setAt.addTlvDataObject(new PrimitiveTlvDataObject(new TlvTag((byte) 0x83), new byte[] { passwordReference }));
		setAt.addTlvDataObject(new PrimitiveTlvDataObject(new TlvTag((byte) 0x84), new byte[] { DOMAIN_PARAMETERS }));
		byte[] setAtData = chat == null ? setAt.toByteArray() : concat(setAt.toByteArray(), chat);
		byte[] response = transmit(command(0x00, 0x22, 0xC1, 0xA4, setAtData, false));
		String mseSw = statusWord(response);
		assertTrue("MSE:Set AT was refused: " + mseSw, mseSw.equals("9000") || mseSw.startsWith("63"));

		CryptoSupport crypto = OID.getCryptoSupport();
		KeyDerivationFunction kdf = new KeyDerivationFunction(OID.getSymmetricCipherKeyLengthInBytes());
		DomainParameterSet unmapped = StandardizedDomainParameters.getDomainParameterSetById(DOMAIN_PARAMETERS);

		// Get Nonce
		byte[] encryptedNonce = data(transmit(generalAuthenticate(null, false)), 0x80);
		Key nonceKey = crypto.generateSecretKeySpecCipher(kdf.derivePI(password.getBytes(StandardCharsets.US_ASCII)));
		byte[] nonce = crypto.decryptWithIvZero(encryptedNonce, nonceKey);

		// Map Nonce
		GenericMapping mapping = (GenericMapping) OID.getMapping();
		KeyPair mappingKeys = CryptoUtil.generateKeyPair(unmapped, random);
		byte[] cardMappingKey = data(transmit(generalAuthenticate(
				new PrimitiveTlvDataObject(new TlvTag((byte) 0x81), unmapped.encodePublicKey(mappingKeys.getPublic())),
				false)), 0x82);
		byte[] secretPoint = mapping.performKeyAgreement(unmapped, mappingKeys.getPrivate(),
				unmapped.reconstructPublicKey(cardMappingKey));
		DomainParameterSet mapped = mapping.performMappingOfDomainParameters(unmapped, nonce, secretPoint);

		// Perform Key Agreement
		KeyPair ephemeralKeys = CryptoUtil.generateKeyPair(mapped, random);
		PublicKey cardKey = mapped.reconstructPublicKey(data(transmit(generalAuthenticate(
				new PrimitiveTlvDataObject(new TlvTag((byte) 0x83), mapped.encodePublicKey(ephemeralKeys.getPublic())),
				false)), 0x84));
		KeyAgreement agreement = KeyAgreement.getInstance(OID.getKeyAgreementName(), Crypto.getCryptoProvider());
		agreement.init(ephemeralKeys.getPrivate());
		agreement.doPhase(cardKey, true);
		byte[] sharedSecret = agreement.generateSecret();
		SecretKeySpec macKey = crypto.generateSecretKeySpecMac(kdf.deriveMAC(sharedSecret));
		SecretKeySpec encKey = crypto.generateSecretKeySpecCipher(kdf.deriveENC(sharedSecret));

		// Mutual Authenticate
		byte[] token = Arrays.copyOf(crypto.macAuthenticationToken(
				Tr03110Utils.buildAuthenticationTokenInput(cardKey, mapped, OID).toByteArray(), macKey), 8);
		response = transmit(generalAuthenticate(new PrimitiveTlvDataObject(new TlvTag((byte) 0x85), token), true));
		String sw = statusWord(response);
		if (!sw.equals("9000")) {
			return new Answer(sw, null);
		}
		// As the AusweisApp does (CardConnectionWorker::establishPaceChannel), the next commands, a further PACE
		// included, go through the secure messaging this run established.
		channel = new Channel(encKey, macKey);
		TlvDataObject car = new TlvDataObjectContainer(Arrays.copyOf(response, response.length - 2))
				.getTlvDataObject(new TlvPath(TAG_7C, new TlvTag((byte) 0x87)));
		return new Answer(sw, car == null ? null : car.getValueField());
	}

	private byte[] transmit(byte[] command) {
		if (channel == null) {
			return persoSim.processCommand(command);
		}
		return channel.unwrap(persoSim.processCommand(channel.wrap(command)));
	}

	/** The terminal side of TR-03110 secure messaging, built on the card's own provider and primitives. */
	private static final class Channel {

		private static final int BLOCK = 16;
		private final SmDataProviderTr03110 provider;

		Channel(SecretKeySpec encKey, SecretKeySpec macKey) {
			provider = new SmDataProviderTr03110(encKey, macKey);
		}

		/** @return the command protected: data as DO87, the expected length as DO97, the MAC as DO8E */
		byte[] wrap(byte[] plain) {
			provider.nextIncoming();
			byte[] header = { (byte) (plain[0] | 0x0C), plain[1], plain[2], plain[3] };
			int lc = plain[4] & 0xFF;
			byte[] data = Arrays.copyOfRange(plain, 5, 5 + lc);
			ByteArrayOutputStream body = new ByteArrayOutputStream();
			if (lc > 0) {
				byte[] encrypted = CryptoSupport.encrypt(provider.getCipher(), CryptoUtil.padData(data, BLOCK),
						provider.getKeyEnc(), provider.getCipherIv());
				body.writeBytes(new PrimitiveTlvDataObject(new TlvTag((byte) 0x87), concat(new byte[] { 0x01 }, encrypted))
						.toByteArray());
			}
			if (plain.length > 5 + lc) {
				body.writeBytes(new byte[] { (byte) 0x97, 0x01, 0x00 });
			}
			byte[] paddedHeader = Arrays.copyOf(header, BLOCK);
			paddedHeader[header.length] = (byte) 0x80;
			byte[] mac = CryptoSupport.mac(provider.getMac(), provider.getMacAuxiliaryData(), provider.getCipher(),
					CryptoUtil.padData(concat(paddedHeader, body.toByteArray()), BLOCK), provider.getKeyMac(),
					provider.getMacLength());
			body.writeBytes(new PrimitiveTlvDataObject(new TlvTag((byte) 0x8E), mac).toByteArray());
			return command(header[0], header[1], header[2], header[3], body.toByteArray(), true);
		}

		/** @return the plain answer: the decrypted DO87 followed by the status word of DO99 */
		byte[] unwrap(byte[] response) {
			provider.nextOutgoing();
			if (response.length == 2) {
				return response;
			}
			TlvDataObjectContainer content = new TlvDataObjectContainer(Arrays.copyOf(response, response.length - 2));
			byte[] statusWord = content.getTlvDataObject(new TlvTag((byte) 0x99)).getValueField();
			TlvDataObject cryptogram = content.getTlvDataObject(new TlvTag((byte) 0x87));
			if (cryptogram == null) {
				return statusWord;
			}
			byte[] encrypted = Arrays.copyOfRange(cryptogram.getValueField(), 1, cryptogram.getValueField().length);
			byte[] decrypted = SecureMessaging.unpadData(CryptoSupport.decrypt(provider.getCipher(), encrypted,
					provider.getKeyEnc(), provider.getCipherIv()), BLOCK);
			return concat(decrypted, statusWord);
		}
	}

	private static byte[] generalAuthenticate(TlvDataObject content, boolean last) {
		ConstructedTlvDataObject dynamicAuthenticationData = new ConstructedTlvDataObject(TAG_7C);
		if (content != null) {
			dynamicAuthenticationData.addTlvDataObject(content);
		}
		return command(last ? 0x00 : 0x10, 0x86, 0x00, 0x00, dynamicAuthenticationData.toByteArray(), true);
	}

	private static byte[] command(int cla, int ins, int p1, int p2, byte[] data, boolean expectData) {
		ByteArrayOutputStream apdu = new ByteArrayOutputStream();
		apdu.writeBytes(new byte[] { (byte) cla, (byte) ins, (byte) p1, (byte) p2, (byte) data.length });
		apdu.writeBytes(data);
		if (expectData) {
			apdu.write(0x00);
		}
		return apdu.toByteArray();
	}

	private static byte[] data(byte[] response, int tag) {
		assertEquals("General Authenticate was refused", "9000", statusWord(response));
		TlvDataObject found = new TlvDataObjectContainer(Arrays.copyOf(response, response.length - 2))
				.getTlvDataObject(new TlvPath(TAG_7C, new TlvTag((byte) tag)));
		assertNotNull("no tag " + Integer.toHexString(tag) + " in the answer", found);
		return found.getValueField();
	}

	private static String statusWord(byte[] response) {
		return HexString.encode(Arrays.copyOfRange(response, response.length - 2, response.length));
	}

	private static byte[] chat(byte[] rights) {
		ConstructedTlvDataObject chat = new ConstructedTlvDataObject(new TlvTag(new byte[] { 0x7F, 0x4C }));
		chat.addTlvDataObject(new PrimitiveTlvDataObject(new TlvTag((byte) 0x06), RoleOid.id_AT.toByteArray()));
		chat.addTlvDataObject(new PrimitiveTlvDataObject(new TlvTag((byte) 0x53), rights));
		return chat.toByteArray();
	}

	private static byte[] concat(byte[] first, byte[] second) {
		byte[] both = Arrays.copyOf(first, first.length + second.length);
		System.arraycopy(second, 0, both, first.length, second.length);
		return both;
	}
}
