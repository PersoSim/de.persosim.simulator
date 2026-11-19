package de.persosim.simulator.perso;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.globaltester.cryptoprovider.Crypto;
import org.junit.Test;

import de.persosim.simulator.cardobjects.CardObject;
import de.persosim.simulator.cardobjects.CardObjectIdentifier;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.cardobjects.TrustPointCardObject;
import de.persosim.simulator.cardobjects.TrustPointIdentifier;
import de.persosim.simulator.crypto.CryptoUtil;
import de.persosim.simulator.crypto.certificates.CardVerifiableCertificate;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.protocols.ta.TaOid;
import de.persosim.simulator.protocols.ta.TerminalType;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;
import de.persosim.simulator.tlv.PrimitiveTlvDataObject;
import de.persosim.simulator.tlv.TlvConstants;

/**
 * Checks the GlobalTester default certificates in {@code personalization/gtCertificates} and the profiles that
 * trust them: each chain CVCA, DV and terminal verifies, every key file belongs to its certificate,
 * {@code DefaultPersoGt.perso} carries exactly the three CVCAs, and no other shipped profile carries any of them.
 */
public class GtCertificatesTest extends PersoSimTestCase {

	/** The personalization folder of the simulator, relative to this bundle (the working directory of a test run). */
	private static final Path PERSONALIZATION = Path.of("../de.persosim.simulator/personalization");
	private static final Path GT_CERTIFICATES = PERSONALIZATION.resolve("gtCertificates");
	private static final Path PROFILES = PERSONALIZATION.resolve("profiles");
	private static final String GT_PROFILE = ProfileId.GT_REF.fileName();

	/** CVCA, DV and terminal certificate of one terminal type. */
	private record Chain(CardVerifiableCertificate cvca, CardVerifiableCertificate dv,
			CardVerifiableCertificate terminal) {
	}

	@Test
	public void testChainsVerify() throws Exception {
		for (TerminalType type : TerminalType.values()) {
			Chain chain = chain(type);
			assertEquals(type + " CVCA is self-signed", chain.cvca().getCertificateHolderReference(),
					chain.cvca().getCertificationAuthorityReference());
			assertTrue(type + " CVCA signature", verifies(certificateFile(type, "CVCA_Cert_01"), chain.cvca()));
			assertEquals(type + " DV is issued by the CVCA", chain.cvca().getCertificateHolderReference(),
					chain.dv().getCertificationAuthorityReference());
			assertTrue(type + " DV signature", verifies(certificateFile(type, dvName(type)), chain.cvca()));
			assertEquals(type + " terminal is issued by the DV", chain.dv().getCertificateHolderReference(),
					chain.terminal().getCertificationAuthorityReference());
			assertTrue(type + " terminal signature", verifies(certificateFile(type, terminalName(type)), chain.dv()));
		}
	}

	@Test
	public void testKeyFilesBelongToTheirCertificates() throws Exception {
		for (TerminalType type : TerminalType.values()) {
			Chain chain = chain(type);
			String lowerType = type.name().toLowerCase();
			checkKeyFiles(type, "CVCA_KEY_01", chain.cvca());
			checkKeyFiles(type, "DV_Key_01_" + lowerType, chain.dv());
			checkKeyFiles(type, type.name() + "_Key_01_default", chain.terminal());
		}
	}

	@Test
	public void testDefaultPersoGtTrustsExactlyTheGtCvcas() throws Exception {
		Map<TerminalType, CardVerifiableCertificate> trustPoints = trustPoints(PROFILES.resolve(GT_PROFILE));

		assertEquals("trust points of " + GT_PROFILE, Arrays.asList(TerminalType.values()),
				new ArrayList<>(trustPoints.keySet()));
		for (TerminalType type : TerminalType.values()) {
			assertArrayEquals(type + " trust point of " + GT_PROFILE, Files.readAllBytes(certificateFile(type,
					"CVCA_Cert_01")), trustPoints.get(type).getEncoded().toByteArray());
		}
	}

	@Test
	public void testNoOtherProfileTrustsAGtCvca() throws Exception {
		List<PublicKey> gtCvcaKeys = new ArrayList<>();
		for (TerminalType type : TerminalType.values()) {
			gtCvcaKeys.add(chain(type).cvca().getPublicKey());
		}
		List<Path> others;
		try (var files = Files.list(PROFILES)) {
			others = files.filter(file -> file.getFileName().toString().endsWith(".perso"))
					.filter(file -> !file.getFileName().toString().equals(GT_PROFILE)).sorted().toList();
		}
		assertFalse("no profiles found in " + PROFILES.toAbsolutePath(), others.isEmpty());

		for (Path profile : others) {
			Map<TerminalType, CardVerifiableCertificate> trustPoints = trustPoints(profile);
			assertFalse(profile.getFileName() + " has no trust point to compare", trustPoints.isEmpty());
			for (Map.Entry<TerminalType, CardVerifiableCertificate> trustPoint : trustPoints.entrySet()) {
				ECPublicKey key = (ECPublicKey) trustPoint.getValue().getPublicKey();
				for (PublicKey gtKey : gtCvcaKeys) {
					assertFalse(profile.getFileName() + " trusts a GT CVCA as " + trustPoint.getKey(),
							((ECPublicKey) gtKey).getW().equals(key.getW()));
				}
			}
		}
	}

	private static String dvName(TerminalType type) {
		return "dv_" + type.name().toLowerCase() + "_cert_1";
	}

	private static String terminalName(TerminalType type) {
		return type.name().toLowerCase() + "_cert_1";
	}

	private static Path certificateFile(TerminalType type, String name) {
		return GT_CERTIFICATES.resolve("CFG.DFLT.EAC." + type.name()).resolve(name + ".cvcert");
	}

	/**
	 * @return the chain of one terminal type, with the domain parameters of the CVCA added to the keys of DV and
	 *         terminal, whose certificates do not carry them
	 */
	private static Chain chain(TerminalType type) throws Exception {
		CardVerifiableCertificate cvca = certificate(certificateFile(type, "CVCA_Cert_01"));
		CardVerifiableCertificate dv = certificate(certificateFile(type, dvName(type)));
		CardVerifiableCertificate terminal = certificate(certificateFile(type, terminalName(type)));
		dv.getPublicKey().addKeyParameters(cvca.getPublicKey());
		terminal.getPublicKey().addKeyParameters(cvca.getPublicKey());
		return new Chain(cvca, dv, terminal);
	}

	private static CardVerifiableCertificate certificate(Path file) throws Exception {
		return new CardVerifiableCertificate(new ConstructedTlvDataObject(Files.readAllBytes(file)));
	}

	/**
	 * Verifies the signature of a certificate file as Terminal Authentication does: with the key of the signer
	 * and the algorithm its key names.
	 */
	private static boolean verifies(Path file, CardVerifiableCertificate signer) throws Exception {
		ConstructedTlvDataObject certificate = new ConstructedTlvDataObject(Files.readAllBytes(file));
		byte[] body = certificate.getTlvDataObject(TlvConstants.TAG_7F4E).toByteArray();
		byte[] signatureData = ((PrimitiveTlvDataObject) certificate.getTlvDataObject(TlvConstants.TAG_5F37))
				.getValueField();
		Signature signature = ((TaOid) signer.getPublicKey().getCvOid()).getSignature();
		signature.initVerify(signer.getPublicKey());
		signature.update(body);
		return signature.verify(CryptoUtil.restoreAsn1SignatureStructure(signatureData).toByteArray());
	}

	/**
	 * Checks the public key file ({@code .bin}) and the private key file ({@code .pkcs8}) of a certificate. The
	 * private key has to sign what the certificate's key verifies. A file that is not shipped is skipped.
	 */
	private static void checkKeyFiles(TerminalType type, String name, CardVerifiableCertificate certificate)
			throws IOException, GeneralSecurityException {
		Path folder = GT_CERTIFICATES.resolve("CFG.DFLT.EAC." + type.name());
		KeyFactory factory = KeyFactory.getInstance("EC", Crypto.getCryptoProvider());
		ECPublicKey certificateKey = (ECPublicKey) certificate.getPublicKey();

		Path publicKeyFile = folder.resolve(name + ".bin");
		assertTrue(publicKeyFile + " is missing", Files.exists(publicKeyFile));
		ECPublicKey publicKey = (ECPublicKey) factory
				.generatePublic(new X509EncodedKeySpec(Files.readAllBytes(publicKeyFile)));
		assertEquals(publicKeyFile.getFileName() + " is the key of the certificate", certificateKey.getW(),
				publicKey.getW());

		Path privateKeyFile = folder.resolve(name + ".pkcs8");
		if (!Files.exists(privateKeyFile)) {
			return; // DV_Key_01_at.pkcs8 is not shipped
		}
		PrivateKey privateKey = factory.generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(privateKeyFile)));
		byte[] data = name.getBytes(StandardCharsets.US_ASCII);
		Signature signer = Signature.getInstance("SHA256withECDSA", Crypto.getCryptoProvider());
		signer.initSign(privateKey);
		signer.update(data);
		byte[] signed = signer.sign();
		Signature verifier = Signature.getInstance("SHA256withECDSA", Crypto.getCryptoProvider());
		verifier.initVerify(certificateKey);
		verifier.update(data);
		assertTrue(privateKeyFile.getFileName() + " is the private key of the certificate", verifier.verify(signed));
	}

	/** @return the trust points stored in a profile file, by terminal type */
	private static Map<TerminalType, CardVerifiableCertificate> trustPoints(Path profile) throws IOException {
		Personalization perso = (Personalization) PersonalizationFactory.unmarshal(profile.toString());
		MasterFile masterFile = PersonalizationHelper.getMasterFile(perso);
		assertNotNull("no master file in " + profile, masterFile);
		Map<TerminalType, CardVerifiableCertificate> trustPoints = new EnumMap<>(TerminalType.class);
		for (CardObject child : masterFile.getChildren()) {
			if (child instanceof TrustPointCardObject trustPoint) {
				for (CardObjectIdentifier identifier : trustPoint.getAllIdentifiers()) {
					if (identifier instanceof TrustPointIdentifier trustPointIdentifier) {
						trustPoints.put(trustPointIdentifier.getTerminalType(), trustPoint.getCurrentCertificate());
					}
				}
			}
		}
		return trustPoints;
	}
}
