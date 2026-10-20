package de.persosim.simulator.perso;

import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.Test;

import de.persosim.simulator.cardobjects.KeyPairObject;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.perso.export.OrderedKeyList;
import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.utils.HexString;

/**
 * The Restricted Identification keys of the shipped profiles: every profile has both of them, and no two
 * profiles share one.
 * <p>
 * They must be individual: the sector-specific identifier a terminal computes is derived from the card's RI
 * private key, so two cards sharing a key pair cannot be distinguished. A profile copied from another one
 * brings its keys along, so every profile needs a pair of its own.
 * <p>
 * The only shared pair is `DefaultPersoGt`, the reference card the simulator loads itself: it has
 * `ProfileNPA01`'s data, keys included.
 */
public class ProfileRiKeysTest extends PersoSimTestCase {

	/** The shipped profiles, relative to this bundle (the working directory of a test run). */
	private static final Path PROFILES = Path.of("../de.persosim.simulator/personalization/profiles");
	/** The reference card and the profile it copies. They share their keys by design. */
	private static final List<String> SHARED_BY_DESIGN = List.of("DefaultPersoGt", "nPA_01_E-MUSTERMANN");

	/** Every shipped profile carries both RI key pairs, and both are usable EC key pairs. */
	@Test
	public void testEveryProfileHasBothRiKeys() throws IOException {
		for (Path file : profileFiles()) {
			MasterFile masterFile = masterFileOf(file);
			for (int riKeyId : new int[] { OrderedKeyList.ID_RI_1_SPERRMERKMAL, OrderedKeyList.ID_RI_2_PSEUDONYM }) {
				KeyPairObject keyPairObject = ProfileHelper.findRiKeyPairObject(masterFile, riKeyId);
				assertNotNull(file.getFileName() + " has no RI key " + riKeyId, keyPairObject);
				KeyPair keyPair = keyPairObject.getKeyPair();
				assertNotNull(file.getFileName() + ": RI key " + riKeyId + " is empty", keyPair);
				assertNotNull(file.getFileName() + ": RI key " + riKeyId + " has no private key",
						keyPair.getPrivate());
				assertNotNull(file.getFileName() + ": RI key " + riKeyId + " has no public key",
						keyPair.getPublic());
			}
		}
	}

	/**
	 * No two profiles share an RI key, except the reference card and the profile it copies, the only
	 * intended duplicate in the checkout.
	 */
	@Test
	public void testNoProfileSharesItsRiKeysWithAnother() throws IOException {
		Map<String, List<String>> profilesByKey = new HashMap<>();
		for (Path file : profileFiles()) {
			MasterFile masterFile = masterFileOf(file);
			String profile = file.getFileName().toString().replace(".perso", "");
			for (int riKeyId : new int[] { OrderedKeyList.ID_RI_1_SPERRMERKMAL, OrderedKeyList.ID_RI_2_PSEUDONYM }) {
				KeyPair keyPair = ProfileHelper.findRiKeyPairObject(masterFile, riKeyId).getKeyPair();
				String key = HexString.encode(keyPair.getPrivate().getEncoded());
				profilesByKey.computeIfAbsent(key, k -> new ArrayList<>()).add(profile);
			}
		}

		for (Map.Entry<String, List<String>> entry : profilesByKey.entrySet()) {
			List<String> profiles = entry.getValue();
			if (profiles.size() == 1) {
				continue;
			}
			assertEquals("an RI key is shared by " + profiles + " - every profile needs its own",
					SHARED_BY_DESIGN, profiles.stream().sorted().toList());
		}
	}

	/** The two keys of one profile are two different keys, not the same one twice. */
	@Test
	public void testTheTwoKeysOfAProfileDiffer() throws IOException {
		for (Path file : profileFiles()) {
			MasterFile masterFile = masterFileOf(file);
			String sperrmerkmal = HexString.encode(ProfileHelper
					.findRiKeyPairObject(masterFile, OrderedKeyList.ID_RI_1_SPERRMERKMAL).getKeyPair().getPrivate()
					.getEncoded());
			String pseudonym = HexString.encode(ProfileHelper
					.findRiKeyPairObject(masterFile, OrderedKeyList.ID_RI_2_PSEUDONYM).getKeyPair().getPrivate()
					.getEncoded());

			assertNotEquals(file.getFileName() + " uses the same key for Sperrmerkmal and Pseudonym",
					sperrmerkmal,
					pseudonym);
		}
	}

	private static MasterFile masterFileOf(Path file) throws IOException {
		Personalization perso = ProfileHelper.readPersoFromFile(file.toAbsolutePath().toString());
		assertNotNull(file.getFileName() + " could not be read", perso);
		return PersonalizationHelper.getMasterFile(perso);
	}

	private static List<Path> profileFiles() throws IOException {
		try (Stream<Path> files = Files.list(PROFILES)) {
			return files.filter(path -> path.getFileName().toString().endsWith(".perso")).sorted().toList();
		}
	}
}
