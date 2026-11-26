package de.persosim.simulator.cardobjects;

import static org.globaltester.logging.BasicLogger.log;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

import org.globaltester.cryptoprovider.Crypto;
import org.globaltester.logging.tags.LogLevel;

import de.persosim.simulator.documents.Mrz;
import de.persosim.simulator.documents.MrzFactory;
import de.persosim.simulator.documents.MrzTD1;

/**
 * This authentication object constructs its returned password from a given MRZ.
 *
 * @author mboonk
 *
 */
//IMPL MrzAuthObject, relies on TD1 format
public class MrzAuthObject extends PasswordAuthObject {

	protected String mrz;
	protected byte[] idPicc;

	public MrzAuthObject(AuthObjectIdentifier identifier, String mrz, byte[] idPicc)
			throws NoSuchAlgorithmException {
		super(identifier, constructMrzPassword(mrz), "MRZ");
		this.mrz = mrz;
		this.idPicc = idPicc;
	}

	public MrzAuthObject(AuthObjectIdentifier identifier, String mrz)
			throws NoSuchAlgorithmException {
		this(identifier, mrz, extractIdPicc(mrz));
	}

	static byte[] extractIdPicc(String mrzString) {
		if (mrzString == null) {
			log(MrzAuthObject.class, "No MRZ given. Cannot extract IdPicc.", LogLevel.ERROR);
			return new byte[0];
		}
		Mrz mrz = null;
		try {
			mrz = MrzFactory.parseMrz(mrzString);
		} catch (IllegalArgumentException e) {
			log(MrzAuthObject.class, "Failed to parse MRZ", LogLevel.ERROR);
			throw new IllegalArgumentException("Failed to parse MRZ", e);
		}
		String documentNumber = mrz.getDocumentNumber();
		String documentNumberCheckDigit = mrz.getDocumentNumberCd();
		String documentNumberWithCheckDigit = documentNumber + documentNumberCheckDigit;

		return documentNumberWithCheckDigit.getBytes(StandardCharsets.UTF_8);
	}

	/**
	 * This method returns the input String used to compute the common secret
	 * from the MRZ
	 *
	 * @return the input String used to compute the common secret from the MRZ
	 * @throws NoSuchAlgorithmException
	 */
	@SuppressWarnings("java:S4790") // the MRZ password of PACE is a SHA-1 hash (BSI TR-03110)
	private static byte[] constructMrzPassword(String machineReadableZone)
			throws NoSuchAlgorithmException {
		byte[] digestInput = null;

		if (machineReadableZone == null) {
			log(MrzAuthObject.class, "No MRZ given. Cannot construct MRZ password.", LogLevel.ERROR);
			throw new IllegalArgumentException("No MRZ given. Cannot construct MRZ password.");
		}

		if (machineReadableZone.length() == 90) {
			digestInput = getDigestInputTd1(machineReadableZone);
		} else {
			digestInput = getDigestInputIdl(machineReadableZone);
		}

		MessageDigest md = MessageDigest.getInstance("SHA-1", Crypto.getCryptoProvider());
		return md.digest(digestInput);
	}

	static byte[] getDigestInputTd1(String machineReadableZone) {
		StringBuilder sb = new StringBuilder();
		Mrz mrz = new MrzTD1(machineReadableZone);

		/* document number */
		sb.append(mrz.getDocumentNumber());
		/* document number check digit */
		sb.append(mrz.getDocumentNumberCd());

		/* date of birth */
		sb.append(mrz.getDateOfBirth());
		/* date of birth check digit */
		sb.append(mrz.getDateOfBirthCd());

		/* Date of expiry */
		sb.append(mrz.getDateOfExpiry());
		/* Date of expiry check digit */
		sb.append(mrz.getDateOfExpiryCd());

		return sb.toString().getBytes(StandardCharsets.UTF_8);
	}

	static byte[] getDigestInputIdl(String machineReadableZone) {
		return machineReadableZone.substring(1, 29).getBytes(StandardCharsets.UTF_8);
	}

	public String getMrz() {
		return mrz;
	}

	public byte[] getIdPicc() {
		if (idPicc == null ){
			idPicc = extractIdPicc(mrz);
		}
		return Arrays.copyOf(idPicc, idPicc.length);
	}

}
