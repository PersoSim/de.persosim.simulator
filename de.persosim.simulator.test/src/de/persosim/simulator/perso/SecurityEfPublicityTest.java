package de.persosim.simulator.perso;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.globaltester.cryptoprovider.Crypto;
import org.junit.BeforeClass;
import org.junit.Test;

import de.persosim.simulator.cardobjects.ElementaryFile;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.platform.CommandProcessor;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.protocols.Protocol;
import de.persosim.simulator.protocols.SecInfoPublicity;
import de.persosim.simulator.protocols.Tr03110;
import de.persosim.simulator.seccondition.OrSecCondition;
import de.persosim.simulator.seccondition.TaSecurityCondition;
import de.persosim.simulator.seccondition.SecCondition;
import de.persosim.simulator.secstatus.SecMechanism;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.tlv.Asn1;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;
import de.persosim.simulator.tlv.TlvConstants;
import de.persosim.simulator.tlv.TlvDataObject;
import de.persosim.simulator.tlv.TlvTag;
import de.persosim.simulator.utils.HexString;

/**
 * Checks the three security EFs of every shipped profile against the publicity each of them stands for. This guards
 * against a swap of the two signed files, where EF.CardSecurity (readable after any Terminal Authentication)
 * would carry the PRIVILEGED set while EF.ChipSecurity, reserved for an IS or an AT holding the privileged bit, carried
 * the AUTHENTICATED one: an ordinary AT could then read the privileged chip authentication key and the hashes of the
 * eID data groups.
 * <p>
 * Three things have to agree, and all three are asserted against the artifacts, i.e. the shipped bytes:
 * <ul>
 * <li>what a profile produces at a publicity: the SecInfos its protocols emit
 * ({@link Protocol#getSecInfos(SecInfoPublicity, MasterFile)}), collected the same way the signing code collects
 * them,</li>
 * <li>what each file stores (for the two signed ones, the eContent inside the CMS wrapper),</li>
 * <li>the read condition each file carries, which decides who gets that content.</li>
 * </ul>
 * The test compares the protocol OIDs of the SecInfos, not their whole encoding: a swap changes which OIDs are in a
 * file (only the privileged set carries the EIDSecurityInfo and the second chip authentication key), while the
 * known-stale data group hashes of a few profiles leave the OIDs untouched. Those hashes are a separate defect and must
 * not make this test fail.
 */
public class SecurityEfPublicityTest extends PersoSimTestCase {

	/** EF.CardAccess: unsigned, readable by anybody. */
	private static final int FID_CARD_ACCESS = 0x011C;
	/** EF.CardSecurity: signed, readable after any Terminal Authentication. */
	private static final int FID_CARD_SECURITY = 0x011D;
	/** EF.ChipSecurity: signed, readable by an IS or an AT holding the privileged bit. */
	private static final int FID_CHIP_SECURITY = 0x011B;

	/** {@code id-eIDSecurity} - the SecInfo carrying the hashes of the eID data groups. */
	private static final String OID_EID_SECURITY = HexString.encode(Tr03110.id_eIDSecurity.toByteArray());
	/**
	 * {@code id-PK}. A ChipAuthenticationPublicKeyInfo is this OID plus exactly one byte naming the agreement
	 * (01 = DH, 02 = ECDH), as {@code AbstractCaProtocol} builds it. The length matters because {@code id-PK} is also
	 * the start of other OIDs in the tree: EF.CardSecurity carries 04007F0007020201 02 (the key) next to
	 * 04007F0007020201 03 02 (the pseudonymous signature). Both start with {@code id-PK} (04007F0007020201), so a
	 * prefix match alone counts one key too many.
	 */
	private static final String OID_PUBLIC_KEY = HexString.encode(Tr03110.id_PK.toByteArray());

	/**
	 * {@code id-PT}: the container that holds the privileged chip authentication key. It is already in the
	 * PUBLIC set. Only the key inside it appears at PRIVILEGED.
	 */
	private static final String OID_PRIVILEGED_TERMINAL = "04007F0007020208";

	/** {@code id-messageDigest}, 1.2.840.113549.1.9.4: the CMS attribute that binds signature to content. */
	private static final String OID_MESSAGE_DIGEST = "2A864886F70D010904";

	private static final TlvTag TAG_CONTEXT_0 = new TlvTag((byte) 0xA0);
	private static final TlvTag TAG_SEQUENCE = new TlvTag((byte) 0x30);
	private static final TlvTag TAG_SET = new TlvTag((byte) 0x31);
	private static final TlvTag TAG_OID = new TlvTag((byte) 0x06);
	private static final TlvTag TAG_OCTET_STRING = new TlvTag((byte) 0x04);

	private static final Path PROFILES = Path.of("../de.persosim.simulator/personalization/profiles");


	/** No security mechanism at all: the state a condition is checked against when nothing has run yet. */
	private static final Set<SecMechanism> NOTHING_SHOWN = Set.of();

	private static List<Path> profiles;

	@BeforeClass
	public static void readProfiles() throws IOException {
		try (Stream<Path> files = Files.list(PROFILES)) {
			profiles = files.filter(file -> file.getFileName().toString().endsWith(".perso")).sorted().toList();
		}
		assertFalse("no profile found below " + PROFILES.toAbsolutePath().normalize(), profiles.isEmpty());
	}

	/**
	 * Every file carries the set of its own publicity, which a swap violates. Checked per file and per profile, so a
	 * failure names both.
	 */
	@Test
	public void testEachFileStoresTheSetOfItsPublicity() {
		for (Path file : profiles) {
			Personalization perso = load(file);
			String profile = file.getFileName().toString();

			assertEquals(profile + ": EF.CardAccess does not carry the PUBLIC set",
					produced(perso, SecInfoPublicity.PUBLIC), stored(perso, FID_CARD_ACCESS));
			assertEquals(profile + ": EF.CardSecurity does not carry the AUTHENTICATED set, the two"
					+ " levels are swapped",
					produced(perso, SecInfoPublicity.AUTHENTICATED), stored(perso, FID_CARD_SECURITY));
			assertEquals(profile + ": EF.ChipSecurity does not carry the PRIVILEGED set, the two"
					+ " levels are swapped",
					produced(perso, SecInfoPublicity.PRIVILEGED), stored(perso, FID_CHIP_SECURITY));
		}
	}

	/**
	 * The hashes of the eID data groups are in EF.ChipSecurity and nowhere else: TR-03110 puts the
	 * EIDSecurityInfo in that file alone, because hashes over data groups with little entropy can be
	 * brute-forced and must not be open to every authenticated terminal.
	 */
	@Test
	public void testOnlyChipSecurityCarriesTheDataGroupHashes() {
		for (Path file : profiles) {
			Personalization perso = load(file);
			String profile = file.getFileName().toString();

			assertTrue(profile + ": EF.ChipSecurity carries no EIDSecurityInfo",
					stored(perso, FID_CHIP_SECURITY).containsKey(OID_EID_SECURITY));
			assertFalse(profile + ": EF.CardSecurity carries the data group hashes, which every terminal that"
					+ " ran a Terminal Authentication may read",
					stored(perso, FID_CARD_SECURITY).containsKey(OID_EID_SECURITY));
			assertFalse(profile + ": EF.CardAccess carries the data group hashes, which anybody may read",
					stored(perso, FID_CARD_ACCESS).containsKey(OID_EID_SECURITY));
		}
	}

	/**
	 * The privileged chip authentication key is published in EF.ChipSecurity only. For an ordinary card the counts are
	 * 0 / 1 / 2 (no key in EF.CardAccess, the unprivileged one in EF.CardSecurity, both in EF.ChipSecurity), and a swap
	 * reverses them.
	 * <p>
	 * The numbers are derived, not hard-coded, because they differ per card: a profile that offers only CA v3
	 * has no static chip key to publish (v3 agrees on two ephemeral keys), so it publishes none and carries no
	 * PrivilegedTerminalInfo either. This applies to SP_04 and SP_05. The rule holds for every profile: EF.CardAccess
	 * publishes no key, and EF.ChipSecurity publishes exactly the privileged key more than EF.CardSecurity, i.e. one
	 * more where the card has a privileged key and the same number where it has none.
	 */
	@Test
	public void testOnlyChipSecurityPublishesThePrivilegedKey() {
		for (Path file : profiles) {
			Personalization perso = load(file);
			String profile = file.getFileName().toString();

			ConstructedTlvDataObject open = storedSet(perso, FID_CARD_ACCESS);
			ConstructedTlvDataObject authenticated = storedSet(perso, FID_CARD_SECURITY);
			ConstructedTlvDataObject privileged = storedSet(perso, FID_CHIP_SECURITY);
			// The privileged key is published inside this container, so its presence says whether the card
			// has one at all.
			boolean hasPrivilegedKey = stored(perso, FID_CHIP_SECURITY).containsKey(OID_PRIVILEGED_TERMINAL);

			assertEquals(profile + ": EF.CardAccess publishes a chip authentication key - "
					+ oidsOf(open), 0, publicKeys(open));
			assertEquals(profile + ": EF.ChipSecurity does not publish exactly the privileged key more than"
					+ " EF.CardSecurity - " + oidsOf(privileged),
					publicKeys(authenticated) + (hasPrivilegedKey ? 1 : 0), publicKeys(privileged));
			assertTrue(profile + ": a card with a privileged terminal info must publish a key for it",
					!hasPrivilegedKey || publicKeys(privileged) > 0);
		}
	}

	/** What is published grows with the publicity: PUBLIC ⊂ AUTHENTICATED ⊂ PRIVILEGED, as stored. */
	@Test
	public void testTheContentGrowsWithThePublicity() {
		for (Path file : profiles) {
			Personalization perso = load(file);
			String profile = file.getFileName().toString();
			Map<String, Integer> open = stored(perso, FID_CARD_ACCESS);
			Map<String, Integer> authenticated = stored(perso, FID_CARD_SECURITY);
			Map<String, Integer> privileged = stored(perso, FID_CHIP_SECURITY);

			assertTrue(profile + ": EF.CardSecurity lacks something EF.CardAccess publishes",
					contains(authenticated, open));
			assertTrue(profile + ": EF.ChipSecurity lacks something EF.CardSecurity publishes",
					contains(privileged, authenticated));
			assertTrue(profile + ": EF.CardSecurity publishes no more than EF.CardAccess",
					total(authenticated) > total(open));
			assertTrue(profile + ": EF.ChipSecurity publishes no more than EF.CardSecurity",
					total(privileged) > total(authenticated));
		}
	}

	/**
	 * Content and read condition belong together: the more privileged content sits behind the stricter condition.
	 * EF.CardAccess is open, EF.CardSecurity requires a Terminal Authentication of any kind, and EF.ChipSecurity an IS
	 * or an AT with the privileged bit. Swapping the contents while leaving the conditions alone is therefore
	 * caught from this side as well.
	 */
	@Test
	public void testTheStricterConditionGuardsTheMorePrivilegedContent() {
		for (Path file : profiles) {
			Personalization perso = load(file);
			String profile = file.getFileName().toString();
			SecCondition cardAccess = readCondition(perso, FID_CARD_ACCESS);
			SecCondition cardSecurity = readCondition(perso, FID_CARD_SECURITY);
			SecCondition chipSecurity = readCondition(perso, FID_CHIP_SECURITY);

			// The condition comes out of the artifact, so XStream builds a separate instance and an identity check
			// would fail. It has to grant access without any mechanism.
			assertTrue(profile + ": EF.CardAccess is not readable by everybody",
					cardAccess.check(NOTHING_SHOWN));
			assertFalse(profile + ": EF.CardSecurity is readable without any authentication",
					cardSecurity.check(NOTHING_SHOWN));
			assertFalse(profile + ": EF.ChipSecurity is readable without any authentication",
					chipSecurity.check(NOTHING_SHOWN));
			assertTrue(profile + ": EF.CardSecurity is not guarded by a Terminal Authentication but by "
					+ cardSecurity.getClass().getSimpleName(), cardSecurity instanceof TaSecurityCondition);
			assertTrue(profile + ": EF.ChipSecurity is not guarded by the composed condition (IS or"
					+ " privileged AT) but by " + chipSecurity.getClass().getSimpleName(),
					chipSecurity instanceof OrSecCondition);
		}
	}

	// ---------------------------------------------------------------- the two sides

	/** @return the SecInfos the profile's protocols emit at that publicity, as a map from OID to count */
	private static Map<String, Integer> produced(Personalization perso, SecInfoPublicity publicity) {
		CommandProcessor processor = PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(),
				CommandProcessor.class);
		// Collected exactly as SecInfoFileUpdater does, so this is the set the signing machinery would write.
		ConstructedTlvDataObject secInfos = new ConstructedTlvDataObject(new TlvTag(Asn1.SET));
		for (Protocol protocol : processor.getProtocolList()) {
			secInfos.addAll(protocol.getSecInfos(publicity, processor.getObjectTree()));
		}
		return oidsOf(secInfos);
	}

	/** @return the SecInfos the file actually carries, as a map from OID to count */
	private static Map<String, Integer> stored(Personalization perso, int fileIdentifier) {
		return oidsOf(storedSet(perso, fileIdentifier));
	}

	/**
	 * A signed file is consistent with itself: the messageDigest attribute of the signedAttrs is the digest
	 * of the eContent stored next to it.
	 * <p>
	 * This is what stays true while the signature does not: the private DS key belongs to the
	 * issuer and is never in this checkout, so a profile whose content was regenerated keeps the DS
	 * certificate and the signature value of the file it was built from until the issuer signs it. The
	 * content is what has to be right beforehand, and everything the checkout can keep right, it keeps.
	 * This test is that line.
	 */
	@Test
	public void testTheMessageDigestBelongsToTheStoredContent() throws Exception {
		for (Path file : profiles) {
			Personalization perso = load(file);
			String profile = file.getFileName().toString();

			for (int fid : new int[] { FID_CARD_SECURITY, FID_CHIP_SECURITY }) {
				ConstructedTlvDataObject outer = new ConstructedTlvDataObject(fileOf(perso, fid).getContent());
				assertTrue(profile + ": " + name(fid) + " is not signed at all", isSigned(outer));

				byte[] eContent = eContentOf(outer).toByteArray();
				byte[] attribute = messageDigestAttribute(outer);
				String algorithm = attribute.length == 32 ? "SHA-256" : attribute.length == 48 ? "SHA-384"
						: "SHA-512";
				assertArrayEquals(profile + ": the messageDigest of " + name(fid) + " does not belong to the"
						+ " content stored next to it",
						MessageDigest.getInstance(algorithm, Crypto.getCryptoProvider()).digest(eContent),
						attribute);
			}
		}
	}

	/** @return the value of the messageDigest attribute (1.2.840.113549.1.9.4) of the single signerInfo */
	private static byte[] messageDigestAttribute(ConstructedTlvDataObject wrapper) {
		ConstructedTlvDataObject signedData = (ConstructedTlvDataObject)
				((ConstructedTlvDataObject) wrapper.getTlvDataObject(TAG_CONTEXT_0)).getTlvDataObject(TAG_SEQUENCE);
		ConstructedTlvDataObject signerInfos = null;
		int position = 0;
		for (TlvDataObject part : signedData) {
			position++;
			// version, digestAlgorithms, encapContentInfo, [0] certificates, signerInfos: the SET that is not the
			// second element is the signerInfos.
			if (position > 2 && part.getTlvTag().equals(TAG_SET)) {
				signerInfos = (ConstructedTlvDataObject) part;
			}
		}
		ConstructedTlvDataObject signerInfo = (ConstructedTlvDataObject) signerInfos.iterator().next();
		ConstructedTlvDataObject signedAttrs = (ConstructedTlvDataObject) signerInfo
				.getTlvDataObject(TAG_CONTEXT_0);
		for (TlvDataObject attribute : signedAttrs) {
			ConstructedTlvDataObject attr = (ConstructedTlvDataObject) attribute;
			if (OID_MESSAGE_DIGEST.equals(HexString.encode(attr.getTlvDataObject(TAG_OID).getValueField()))) {
				return ((ConstructedTlvDataObject) attr.getTlvDataObject(TAG_SET))
						.getTlvDataObject(TAG_OCTET_STRING).getValueField();
			}
		}
		throw new IllegalStateException("the signed attributes carry no messageDigest");
	}

	/** @return the SET of SecInfos the file carries, unwrapped from the CMS for a signed file */
	private static ConstructedTlvDataObject storedSet(Personalization perso, int fileIdentifier) {
		byte[] content;
		try {
			content = fileOf(perso, fileIdentifier).getContent();
		} catch (Exception e) {
			throw new IllegalStateException("cannot read " + name(fileIdentifier), e);
		}
		ConstructedTlvDataObject outer = new ConstructedTlvDataObject(content);
		return isSigned(outer) ? eContentOf(outer) : outer;
	}

	/**
	 * @param content the content of a security EF
	 * @return whether it is a CMS wrapper. EF.CardAccess stores the SecInfos directly, the two signed files wrap them
	 *         in a SignedData. The tag decides (SET versus SEQUENCE), so the result does not depend on which file is
	 *         which, since that is under test.
	 */
	private static boolean isSigned(ConstructedTlvDataObject content) {
		return TlvConstants.TAG_SEQUENCE.equals(content.getTlvTag());
	}

	/**
	 * Digs the signed set out of the wrapper: SEQUENCE { OID signedData, [0] { SEQUENCE { version,
	 * digestAlgorithms, SEQUENCE encapContentInfo { OID, [0] { OCTET STRING eContent } }, … } } }.
	 *
	 * @param wrapper the file content
	 * @return the SET of SecInfos that was signed
	 */
	private static ConstructedTlvDataObject eContentOf(ConstructedTlvDataObject wrapper) {
		ConstructedTlvDataObject signedData = (ConstructedTlvDataObject) constructed(wrapper, TlvConstants.TAG_A0)
				.getTlvDataObject(TlvConstants.TAG_SEQUENCE);
		// The first SEQUENCE of a SignedData is its encapContentInfo (version is an INTEGER and digestAlgorithms a
		// SET), and its [0] holds the eContent octet string.
		ConstructedTlvDataObject encapContentInfo = (ConstructedTlvDataObject) signedData
				.getTlvDataObject(TlvConstants.TAG_SEQUENCE);
		TlvDataObject eContent = constructed(encapContentInfo, TlvConstants.TAG_A0)
				.getTlvDataObject(TlvConstants.TAG_OCTET_STRING);
		return new ConstructedTlvDataObject(eContent.getValueField());
	}

	private static ConstructedTlvDataObject constructed(ConstructedTlvDataObject parent, TlvTag tag) {
		TlvDataObject child = parent.getTlvDataObject(tag);
		assertNotNull("the signed file has no " + tag, child);
		return (ConstructedTlvDataObject) child;
	}

	/** @return the protocol OID of every SecInfo of the set, mapped to how often it occurs */
	private static Map<String, Integer> oidsOf(ConstructedTlvDataObject secInfos) {
		Map<String, Integer> oids = new LinkedHashMap<>();
		for (TlvDataObject secInfo : secInfos.getTlvDataObjectContainer()) {
			TlvDataObject oid = ((ConstructedTlvDataObject) secInfo).getTlvDataObject(TlvConstants.TAG_OID);
			oids.merge(HexString.encode(oid.getValueField()), Integer.valueOf(1), Integer::sum);
		}
		return oids;
	}

	/**
	 * Counts the published chip authentication keys through the whole structure, not only at the top level: the
	 * privileged key is published inside the PrivilegedTerminalInfo, so the top level alone shows one key in
	 * every file and cannot distinguish the levels.
	 *
	 * @param secInfos the set a file carries
	 * @return how many ChipAuthenticationPublicKeyInfos it publishes, nested ones included
	 */
	private static int publicKeys(ConstructedTlvDataObject secInfos) {
		int keys = 0;
		for (TlvDataObject child : secInfos.getTlvDataObjectContainer()) {
			if (child instanceof ConstructedTlvDataObject constructed) {
				TlvDataObject oid = constructed.getTlvDataObject(TlvConstants.TAG_OID);
				if (oid != null && isPublicKeyInfo(HexString.encode(oid.getValueField()))) {
					keys++;
				}
				keys += publicKeys(constructed);
			}
		}
		return keys;
	}

	/** @return whether the OID names a chip authentication public key: id-PK plus exactly one byte */
	private static boolean isPublicKeyInfo(String oid) {
		return oid.startsWith(OID_PUBLIC_KEY) && oid.length() == OID_PUBLIC_KEY.length() + 2;
	}

	/** @return the condition guarding the file for reading, as the profile built it */
	private static SecCondition readCondition(Personalization perso, int fileIdentifier) {
		return fileOf(perso, fileIdentifier).getReadingConditions();
	}

	private static ElementaryFile fileOf(Personalization perso, int fileIdentifier) {
		ElementaryFile file = PersonalizationHelper.getElementaryFileFromPerso(perso, fileIdentifier, null);
		assertNotNull("the profile has no file " + name(fileIdentifier), file);
		return file;
	}

	/** @return the file identifier as it is written down, e.g. {@code 011D} */
	private static String name(int fileIdentifier) {
		return String.format("%04X", Integer.valueOf(fileIdentifier));
	}

	private static int total(Map<String, Integer> oids) {
		return oids.values().stream().mapToInt(Integer::intValue).sum();
	}

	/** @return whether every OID of {@code part} occurs in {@code whole} at least as often */
	private static boolean contains(Map<String, Integer> whole, Map<String, Integer> part) {
		for (Map.Entry<String, Integer> entry : part.entrySet()) {
			if (whole.getOrDefault(entry.getKey(), Integer.valueOf(0)).intValue() < entry.getValue().intValue()) {
				return false;
			}
		}
		return true;
	}

	private static Personalization load(Path file) {
		try {
			return (Personalization) PersonalizationFactory.unmarshal(file.toAbsolutePath().toString());
		} catch (FileNotFoundException e) {
			throw new IllegalStateException("the profile listed a moment ago is gone: " + file, e);
		}
	}
}
