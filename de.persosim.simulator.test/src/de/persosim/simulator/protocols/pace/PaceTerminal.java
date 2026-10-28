package de.persosim.simulator.protocols.pace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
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

import de.persosim.simulator.PersoSim;
import de.persosim.simulator.crypto.CryptoSupport;
import de.persosim.simulator.crypto.CryptoUtil;
import de.persosim.simulator.crypto.DomainParameterSet;
import de.persosim.simulator.crypto.KeyDerivationFunction;
import de.persosim.simulator.crypto.StandardizedDomainParameters;
import de.persosim.simulator.protocols.RoleOid;
import de.persosim.simulator.protocols.Tr03110Utils;
import de.persosim.simulator.securemessaging.SecureMessaging;
import de.persosim.simulator.securemessaging.SmDataProviderTr03110;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;
import de.persosim.simulator.tlv.PrimitiveTlvDataObject;
import de.persosim.simulator.tlv.TlvDataObject;
import de.persosim.simulator.tlv.TlvDataObjectContainer;
import de.persosim.simulator.tlv.TlvPath;
import de.persosim.simulator.tlv.TlvTag;
import de.persosim.simulator.utils.HexString;

/**
 * The terminal side of PACE for tests: MSE:Set AT and the four steps of General Authenticate with generic mapping
 * on brainpoolP256r1, built on the card's own primitives. After a successful run every further command, a further
 * PACE included, goes through that run's secure messaging, as the AusweisApp does
 * ({@code CardConnectionWorker::establishPaceChannel}).
 */
final class PaceTerminal {

	static final PaceOid OID = Pace.id_PACE_ECDH_GM_AES_CBC_CMAC_128;
	static final int DOMAIN_PARAMETERS = 13;
	private static final TlvTag TAG_7C = new TlvTag((byte) 0x7C);

	/** The CHAT of an authentication terminal reading data, without the "CAN allowed" right (rights 000513FF00). */
	static final byte[] CHAT_AT = chat(HexString.toByteArray("000513FF00"));

	private final PersoSim persoSim;
	private final SecureRandom random = new SecureRandom();
	/** The secure messaging channel of the last successful PACE, as a terminal keeps it, or null before that. */
	private Channel channel;

	PaceTerminal(PersoSim persoSim) {
		this.persoSim = persoSim;
	}

	/**
	 * What the card answered in one PACE run.
	 *
	 * @param setAtStatusWord the status word of MSE:Set AT. A terminal reads the PIN's retry counter from it
	 * @param statusWord      the status word of Mutual Authenticate
	 * @param car             the CAR of the trust point the answer named (tag 87), or {@code null}
	 */
	record Answer(String setAtStatusWord, String statusWord, byte[] car) {
	}

	/**
	 * Runs PACE as a terminal: MSE:Set AT, then the four steps of General Authenticate with generic mapping.
	 *
	 * @param passwordReference the password the card is asked to use
	 * @param password          the password the terminal knows. A wrong one makes the last step fail
	 * @param chat              the CHAT to send, or {@code null}
	 * @return the card's answer to Mutual Authenticate
	 */
	Answer pace(byte passwordReference, String password, byte[] chat) throws Exception {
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
			return new Answer(mseSw, sw, null);
		}
		// As the AusweisApp does (CardConnectionWorker::establishPaceChannel), the next commands, a further PACE
		// included, go through the secure messaging this run established.
		channel = new Channel(encKey, macKey);
		TlvDataObject car = new TlvDataObjectContainer(Arrays.copyOf(response, response.length - 2))
				.getTlvDataObject(new TlvPath(TAG_7C, new TlvTag((byte) 0x87)));
		return new Answer(mseSw, sw, car == null ? null : car.getValueField());
	}

	byte[] transmit(byte[] command) {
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
			// A command without data and without an expected length is the bare four header bytes.
			int lc = plain.length > 4 ? plain[4] & 0xFF : 0;
			ByteArrayOutputStream body = new ByteArrayOutputStream();
			if (lc > 0) {
				byte[] data = Arrays.copyOfRange(plain, 5, 5 + lc);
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
			// The MAC covers the padded header followed by the padded data objects. Without any data object, the
			// padded header alone. Padding it once more would put a block into the MAC the card does not expect.
			byte[] macInput = body.size() == 0 ? paddedHeader
					: concat(paddedHeader, CryptoUtil.padData(body.toByteArray(), BLOCK));
			byte[] mac = CryptoSupport.mac(provider.getMac(), provider.getMacAuxiliaryData(), provider.getCipher(),
					macInput, provider.getKeyMac(), provider.getMacLength());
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

	static String statusWord(byte[] response) {
		return HexString.encode(Arrays.copyOfRange(response, response.length - 2, response.length));
	}

	static byte[] chat(byte[] rights) {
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
