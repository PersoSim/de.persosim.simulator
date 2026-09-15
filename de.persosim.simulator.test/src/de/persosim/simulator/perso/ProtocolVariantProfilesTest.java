package de.persosim.simulator.perso;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import de.persosim.simulator.cardobjects.CardObjectUtils;
import de.persosim.simulator.cardobjects.ElementaryFile;
import de.persosim.simulator.cardobjects.FileIdentifier;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.platform.CommandProcessor;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.protocols.Protocol;
import de.persosim.simulator.protocols.SecInfoPublicity;
import de.persosim.simulator.protocols.ca.CaProtocol;
import de.persosim.simulator.protocols.ca3.Ca3Protocol;
import de.persosim.simulator.protocols.ca3.PsaProtocol;
import de.persosim.simulator.protocols.ta.TaProtocol;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.tlv.Asn1;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;
import de.persosim.simulator.tlv.TlvTag;
import de.persosim.simulator.utils.HexString;

/**
 * The four profiles that differ in their protocol list: SP_03 offers only Chip Authentication v2, SP_04 only
 * CA v3, SP_05 no Chip Authentication at all and SP_06 no Terminal Authentication. Everything else is ProfileNPA01's.
 * <p>
 * The test checks the two things a terminal depends on: which protocols the card actually runs, and that EF.CardAccess
 * (the unsigned file a terminal reads first) announces exactly those and nothing more. Both are read from the shipped
 * artifact, not from the class, so a stale artifact fails here.
 * <p>
 * All three security EFs carry the profile's own set since 2026-09-15, the two signed ones included. The DS certificate
 * and the signature value are taken over from ProfileNPA01 unchanged, because the private DS key is never in this
 * checkout and the files are signed externally afterwards.
 */
public class ProtocolVariantProfilesTest extends PersoSimTestCase {

	/** EF.CardAccess: unsigned, readable by anybody, and the file a terminal decides on. */
	private static final int FID_CARD_ACCESS = 0x011C;

	private static final Path PROFILES = Path.of("../de.persosim.simulator/personalization/profiles");

	/** Which of the three authentication protocols each profile has to offer. */
	private static final List<ProfileId> WITHOUT_CA_V3 = List.of(ProfileId.SP_03);
	private static final List<ProfileId> WITHOUT_CA_V2 = List.of(ProfileId.SP_04, ProfileId.SP_05);
	private static final List<ProfileId> WITHOUT_CA = List.of(ProfileId.SP_05);
	private static final List<ProfileId> WITHOUT_TA = List.of(ProfileId.SP_06);

	/**
	 * PSA follows CA v3, although it is no chip authentication itself: it demands exactly one preceding
	 * ChipAuthentication3Mechanism, so a profile that cannot run CA v3 could never run PSA and must not
	 * announce it. Note the difference to SP_06: there every protocol is on the card and only the TA that
	 * CA and PSA build on cannot be run, so nothing is taken out of the list.
	 */
	private static final List<ProfileId> WITHOUT_PSA = List.of(ProfileId.SP_03, ProfileId.SP_05);

	/** The profiles of this test, in the order of their numbers. */
	private static final List<ProfileId> VARIANTS = List.of(ProfileId.SP_03, ProfileId.SP_04, ProfileId.SP_05,
			ProfileId.SP_06);

	/**
	 * Each profile runs exactly the protocols its name claims. Read from the artifact, because the application loads
	 * the artifact.
	 */
	@Test
	public void testEachProfileRunsTheProtocolsItsNameClaims() throws IOException {
		for (ProfileId profile : VARIANTS) {
			List<Class<?>> protocols = protocolsOf(profile);

			assertEquals(profile.id() + ": Chip Authentication v2", !WITHOUT_CA_V2.contains(profile),
					holdsExactly(protocols, CaProtocol.class));
			assertEquals(profile.id() + ": Chip Authentication v3", !WITHOUT_CA_V3.contains(profile)
					&& !WITHOUT_CA.contains(profile), protocols.contains(Ca3Protocol.class));
			assertEquals(profile.id() + ": Terminal Authentication", !WITHOUT_TA.contains(profile),
					protocols.contains(TaProtocol.class));
			assertEquals(profile.id() + ": Pseudonymous Signature Authentication",
					!WITHOUT_PSA.contains(profile), protocols.contains(PsaProtocol.class));
		}
	}

	/**
	 * Where CA v3 is removed, PSA is removed with it, both from the list and from the announcement. A separate test,
	 * because PSA is the only protocol removed for a reason other than its own name.
	 */
	@Test
	public void testPsaIsGoneWhereChipAuthenticationV3Is() throws IOException {
		// id-PSA-ECDH-ECSchnorr-SHA-256 = 0.4.0.127.0.7.2.2.11.1.2.3, as PsProtocol announces it.
		String psaInfo = "060B04007F000702020B010203";

		for (ProfileId profile : VARIANTS) {
			boolean runsCaV3 = protocolsOf(profile).contains(Ca3Protocol.class);
			boolean runsPsa = protocolsOf(profile).contains(PsaProtocol.class);

			assertEquals(profile.id() + ": PSA is offered exactly where CA v3 is", runsCaV3, runsPsa);
			assertEquals(profile.id() + ": EF.CardAccess announces PSA exactly where it is offered",
					runsPsa, cardAccessOf(profile).contains(psaInfo));
		}
		assertTrue("ProfileNPA01 announces PSA", cardAccessOf(ProfileId.NPA_01).contains(psaInfo));
	}

	/**
	 * Only the protocols in question were removed: every protocol ProfileNPA01 runs and the profile does not is one of
	 * the three, and nothing was added.
	 */
	@Test
	public void testOnlyTheNamedProtocolsAreMissing() throws IOException {
		List<Class<?>> reference = protocolsOf(ProfileId.NPA_01);

		for (ProfileId profile : VARIANTS) {
			List<Class<?>> protocols = protocolsOf(profile);
			List<Class<?>> missing = new ArrayList<>(reference);
			missing.removeAll(protocols);
			List<Class<?>> added = new ArrayList<>(protocols);
			added.removeAll(reference);

			assertTrue(profile.id() + " is missing more than the authentication protocols: " + missing,
					missing.stream().allMatch(protocol -> protocol == CaProtocol.class
							|| protocol == Ca3Protocol.class || protocol == TaProtocol.class
							|| protocol == PsaProtocol.class));
			assertTrue(profile.id() + " runs something ProfileNPA01 does not: " + added, added.isEmpty());
		}
	}

	/**
	 * EF.CardAccess announces exactly the profile's own protocols. This file had to be regenerated: taken over from
	 * ProfileNPA01 it would make a card offer CA v3 in writing and answer every attempt with an error.
	 */
	@Test
	public void testTheAnnouncementMatchesTheProtocolList() throws IOException {
		for (ProfileId profile : VARIANTS) {
			Personalization perso = load(profile);
			CommandProcessor processor = processorOf(perso);
			ConstructedTlvDataObject announced = new ConstructedTlvDataObject(new TlvTag(Asn1.SET));
			for (Protocol protocol : processor.getProtocolList()) {
				announced.addAll(protocol.getSecInfos(SecInfoPublicity.PUBLIC, processor.getObjectTree()));
			}
			ElementaryFile cardAccess = (ElementaryFile) CardObjectUtils.findObject(processor.getObjectTree(),
					new FileIdentifier(FID_CARD_ACCESS));

			assertEquals(profile.id() + ": EF.CardAccess does not announce this profile's protocols",
					HexString.encode(announced.toByteArray()),
					HexString.encode(contentOf(cardAccess)));
		}
	}

	/**
	 * The announcement is smaller than ProfileNPA01's and says so by the OID that is gone: a Chip
	 * Authentication that is not offered leaves no ChipAuthenticationInfo of its version behind, and a
	 * profile without Terminal Authentication no TerminalAuthenticationInfo.
	 */
	@Test
	public void testWhatTheAnnouncementNoLongerCarries() throws IOException {
		String reference = cardAccessOf(ProfileId.NPA_01);
		// A ChipAuthenticationInfo is id-CA (04007F00070202030202) plus the version. The OIDs are what
		// AbstractCaProtocol writes, and the version byte is the last one of the INTEGER behind it.
		String caV2 = "3012060A04007F0007020203020202010202";
		String caV3 = "3012060A04007F0007020203020202010302";
		String terminalAuthentication = "300D060804007F000702020202010" + "2";

		assertTrue("ProfileNPA01 announces both CA versions and TA",
				reference.contains(caV2) && reference.contains(caV3)
						&& reference.contains(terminalAuthentication));

		for (ProfileId profile : VARIANTS) {
			String announcement = cardAccessOf(profile);

			assertEquals(profile.id() + ": CAv2 announced", !WITHOUT_CA_V2.contains(profile),
					announcement.contains(caV2));
			assertEquals(profile.id() + ": CAv3 announced",
					!WITHOUT_CA_V3.contains(profile) && !WITHOUT_CA.contains(profile),
					announcement.contains(caV3));
			assertEquals(profile.id() + ": TA announced", !WITHOUT_TA.contains(profile),
					announcement.contains(terminalAuthentication));
		}
	}

	/** SP_05 offers no Chip Authentication at all, not one ChipAuthenticationInfo of either version. */
	@Test
	public void testTheProfileWithoutChipAuthenticationAnnouncesNone() throws IOException {
		String announcement = cardAccessOf(ProfileId.SP_05);

		assertFalse("SP_05 still announces a Chip Authentication",
				announcement.contains("060A04007F000702020302"));
	}

	/** Everything except the protocol list is ProfileNPA01's, as the data groups show. */
	@Test
	public void testTheDataAreTheOnesOfProfileNpa01() throws IOException {
		Personalization reference = load(ProfileId.NPA_01);

		for (ProfileId profile : VARIANTS) {
			Personalization perso = load(profile);
			for (int dataGroup : new int[] { 4, 5, 8, 9, 13, 17, 18 }) {
				assertEquals(profile.id() + ": DG" + dataGroup + " is not ProfileNPA01's",
						eidDataGroup(reference, dataGroup), eidDataGroup(perso, dataGroup));
			}
		}
	}

	// ---------------------------------------------------------------- reading the artifacts

	private static Personalization load(ProfileId profile) throws IOException {
		try (Reader reader = Files.newBufferedReader(PROFILES.resolve(profile.fileName()),
				StandardCharsets.UTF_8)) {
			return (Personalization) PersonalizationFactory.unmarshal(reader);
		}
	}

	private static CommandProcessor processorOf(Personalization perso) {
		return PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class);
	}

	private static List<Class<?>> protocolsOf(ProfileId profile) throws IOException {
		List<Class<?>> protocols = new ArrayList<>();
		for (Protocol protocol : processorOf(load(profile)).getProtocolList()) {
			protocols.add(protocol.getClass());
		}
		return protocols;
	}

	private static String cardAccessOf(ProfileId profile) throws IOException {
		ElementaryFile cardAccess = (ElementaryFile) CardObjectUtils.findObject(
				processorOf(load(profile)).getObjectTree(), new FileIdentifier(FID_CARD_ACCESS));
		return HexString.encode(contentOf(cardAccess));
	}

	/** Ca3Protocol extends CaProtocol, so "runs CA v2" is the exact class, never an instanceof. */
	private static boolean holdsExactly(List<Class<?>> protocols, Class<?> protocol) {
		return protocols.stream().anyMatch(candidate -> candidate == protocol);
	}

	private static String eidDataGroup(Personalization perso, int dataGroup) {
		ElementaryFile file = (ElementaryFile) CardObjectUtils.findObject(
				PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class)
						.getObjectTree(),
				new FileIdentifier(0x0100 | dataGroup));
		return HexString.encode(contentOf(file));
	}

	private static byte[] contentOf(ElementaryFile file) {
		try {
			return file.getContent();
		} catch (AccessDeniedException e) {
			throw new IllegalStateException("the file cannot be read during the personalization phase", e);
		}
	}
}
