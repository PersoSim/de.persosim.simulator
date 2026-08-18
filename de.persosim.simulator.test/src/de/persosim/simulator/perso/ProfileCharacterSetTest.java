package de.persosim.simulator.perso;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.junit.BeforeClass;
import org.junit.Test;

import de.persosim.simulator.cardobjects.CardObjectIdentifier;
import de.persosim.simulator.cardobjects.DedicatedFileIdentifier;
import de.persosim.simulator.cardobjects.ElementaryFile;
import de.persosim.simulator.cardobjects.FileIdentifier;
import de.persosim.simulator.checkers.Din91379CharacterSet;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.perso.export.OrderedFileList;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;
import de.persosim.simulator.tlv.PrimitiveTlvDataObject;
import de.persosim.simulator.tlv.TlvConstants;
import de.persosim.simulator.tlv.TlvDataObject;
import de.persosim.simulator.tlv.TlvDataObjectFactory;
import de.persosim.simulator.tlv.TlvTag;
import de.persosim.simulator.utils.HexString;

/**
 * Checks the two profiles with the permitted character set: {@link Profile12} and
 * {@link Profile13} together have to contain every character permitted for the eID data
 * groups, and each data group has to contain only such characters, in ascending order. These are the
 * requirements behind those two profiles.
 * <p>
 * The permitted characters are DIN 91379 datatype A (names of natural persons) and datatype B (places,
 * streets, titles) as the XhD schema of BSI TR-03123 part 3 restricts them. They are kept as the
 * character sets of {@link Din91379CharacterSet}, i.e. the same sets the field validation warns against,
 * generated from the schema. An entry can be more than one code point (a base character with its
 * combining marks), which is why the field values are tokenised with a longest-match rule instead of
 * being compared character by character.
 */
public class ProfileCharacterSetTest extends PersoSimTestCase {

	/**
	 * The data groups of a profile that contain characters: its file identifier, the datatype it has to
	 * obey and, for the Address (DG17), the tag of the sub-field within the place. The structural parts
	 * of DG17 (country code, ZIP) are not part of the listing and therefore not checked here. The order is
	 * the order the characters are listed in.
	 */
	private enum Field {
		DG5("DG5 family name", OrderedFileList.FID_DG5, "A", null),
		DG4("DG4 given names", OrderedFileList.FID_DG4, "A", null),
		DG13("DG13 birth name", OrderedFileList.FID_DG13, "A", null),
		DG9("DG9 place of birth", OrderedFileList.FID_DG9, "B", null),
		DG17_STREET("DG17 street", OrderedFileList.FID_DG17, "B", TlvConstants.TAG_AA),
		DG17_CITY("DG17 city", OrderedFileList.FID_DG17, "B", TlvConstants.TAG_AB),
		DG17_STATE("DG17 state", OrderedFileList.FID_DG17, "B", TlvConstants.TAG_AC),
		DG6("DG6 religious name", OrderedFileList.FID_DG6, "B", null),
		DG7("DG7 doctoral degree", OrderedFileList.FID_DG7, "B", null);

		private final String label;
		private final String fid;
		private final String datatype;
		private final TlvTag placeTag;

		Field(String label, String fid, String datatype, TlvTag placeTag) {
			this.label = label;
			this.fid = fid;
			this.datatype = datatype;
			this.placeTag = placeTag;
		}
	}

	/** The profiles that carry a character set, each with the resource holding its own set. */
	private enum CharacterSetProfile {
		PERMITTED_FIRST_HALF("Profile12", true), PERMITTED_SECOND_HALF("Profile13", true),
		NOT_PERMITTED("ProfileSpecial01", false);

		private final String name;
		private final boolean permitted;

		CharacterSetProfile(String name, boolean permitted) {
			this.name = name;
			this.permitted = permitted;
		}

		/** @return a fresh instance of the profile */
		Personalization create() throws ReflectiveOperationException {
			return (Personalization) Class.forName(Personalization.class.getPackageName() + "." + name)
					.getDeclaredConstructor().newInstance();
		}

		/** @return the character set deposited for this profile, in the order its fields list it */
		List<String> deposited() throws IOException {
			return readResource("charset-" + name + ".txt");
		}
	}

	private static List<String> permittedA;
	private static List<String> permittedB;

	@BeforeClass
	public static void readPermittedCharacters() throws IOException {
		permittedA = Din91379CharacterSet.A.getEntries();
		permittedB = Din91379CharacterSet.B.getEntries();
		assertTrue("the datatype A resource is missing entries", permittedA.size() > 100);
		assertTrue("datatype A has to be a subset of datatype B", permittedB.containsAll(permittedA));
	}

	/**
	 * Every profile contains exactly the character set stored for it: same entries, same order. This covers
	 * the requirement "each profile has its own character set" and, for the two permitted halves, the
	 * ascending listing without repetition.
	 */
	@Test
	public void testEveryProfileCarriesItsDepositedCharacterSet() throws Exception {
		for (CharacterSetProfile profile : CharacterSetProfile.values()) {
			List<String> deposited = profile.deposited();
			assertEquals(profile.name + " does not carry its deposited character set", deposited,
					entriesOf(profile.create(), deposited));
			assertEquals(profile.name + " lists a character more than once", deposited.size(),
					new LinkedHashSet<>(deposited).size());
		}
	}

	/** The two permitted halves together cover every permitted character. */
	@Test
	public void testThePermittedHalvesCoverThePermittedCharacters() throws Exception {
		Set<String> found = new LinkedHashSet<>();
		for (CharacterSetProfile profile : CharacterSetProfile.values()) {
			if (profile.permitted) {
				found.addAll(profile.deposited());
			}
		}

		Set<String> missing = new TreeSet<>(permittedB);
		missing.removeAll(found);
		assertTrue(missing.size() + " permitted characters are in neither profile: " + missing, missing.isEmpty());
		assertEquals("the profiles carry characters that are not permitted", permittedB.size(), found.size());
	}

	/** In the permitted profiles each field uses only characters its own datatype allows. */
	@Test
	public void testPermittedProfilesRespectTheDatatypeOfEveryField() throws Exception {
		for (CharacterSetProfile profile : CharacterSetProfile.values()) {
			if (!profile.permitted) {
				continue;
			}
			Personalization perso = profile.create();
			for (Field field : Field.values()) {
				String value = valueOf(perso, field);
				List<String> permitted = "A".equals(field.datatype) ? permittedA : permittedB;
				assertNotNull(profile.name + ", " + field.label + ": '" + value + "' contains characters that datatype "
						+ field.datatype + " does not permit", tokenise(value, permitted));
			}
		}
	}

	/** The profile of non-permitted characters must not contain a single permitted one. */
	@Test
	public void testTheNotPermittedProfileCarriesNothingPermitted() throws Exception {
		CharacterSetProfile profile = CharacterSetProfile.NOT_PERMITTED;
		List<String> entries = entriesOf(profile.create(), profile.deposited());

		assertFalse("no characters found at all", entries.isEmpty());
		for (String entry : entries) {
			assertFalse("'" + entry + "' is a permitted character and does not belong into " + profile.name,
					permittedB.contains(entry));
		}
	}

	/** Each field lists its characters in ascending order, so it is a listing and not a word. */
	@Test
	public void testEveryFieldListsItsCharactersInAscendingOrder() throws Exception {
		for (CharacterSetProfile profile : CharacterSetProfile.values()) {
			List<String> vocabulary = profile.deposited();
			Personalization perso = profile.create();
			for (Field field : Field.values()) {
				List<String> tokens = tokenise(valueOf(perso, field), vocabulary);
				assertNotNull(profile.name + ", " + field.label + " contains unknown characters", tokens);
				String previous = null;
				for (String token : tokens) {
					assertTrue(profile.name + ", " + field.label + ": '" + token + "' breaks the ascending order",
							previous == null || compareByCodePoints(previous, token) < 0);
					previous = token;
				}
			}
		}
	}

	/**
	 * @param first  one entry
	 * @param second another entry
	 * @return their order by code points, which is the order the characters are listed in
	 */
	private static int compareByCodePoints(String first, String second) {
		for (int i = 0; i < Math.min(first.length(), second.length()); i++) {
			if (first.charAt(i) != second.charAt(i)) {
				return Character.compare(first.charAt(i), second.charAt(i));
			}
		}
		return Integer.compare(first.length(), second.length());
	}

	/**
	 * @param profile    the profile to read
	 * @param vocabulary the entries its fields are made of
	 * @return the entries the profile's fields contain, in field order
	 */
	private static List<String> entriesOf(Personalization profile, List<String> vocabulary)
			throws AccessDeniedException {
		List<String> entries = new ArrayList<>();
		for (Field field : Field.values()) {
			List<String> tokens = tokenise(valueOf(profile, field), vocabulary);
			assertNotNull(profile.getClass().getSimpleName() + ", " + field.label
					+ " contains characters the deposited set does not have", tokens);
			entries.addAll(tokens);
		}
		return entries;
	}

	/**
	 * Splits a field value into permitted entries, longest match first.
	 *
	 * @param value     the field's content
	 * @param permitted the permitted entries
	 * @return the entries the value consists of, or {@code null} if it contains anything else
	 */
	private static List<String> tokenise(String value, List<String> permitted) {
		List<String> tokens = new ArrayList<>();
		int position = 0;
		while (position < value.length()) {
			String match = null;
			for (String candidate : permitted) {
				if (value.startsWith(candidate, position)
						&& (match == null || candidate.length() > match.length())) {
					match = candidate;
				}
			}
			if (match == null) {
				return null;
			}
			tokens.add(match);
			position += match.length();
		}
		return tokens;
	}

	/**
	 * Reads a field from the profile's object tree through the public API, so this works inside OSGi as
	 * well (the personalization's own container is not accessible across bundles).
	 *
	 * @param profile the profile to read
	 * @param field   the field to read
	 * @return its content, {@code ""} when the data group or sub-field is absent
	 * @throws AccessDeniedException if the data group cannot be read
	 */
	private static String valueOf(Personalization profile, Field field) throws AccessDeniedException {
		CardObjectIdentifier dfEid = new DedicatedFileIdentifier(
				HexString.toByteArray(DefaultPersonalization.AID_EID));
		ElementaryFile ef = PersonalizationHelper.getElementaryFileFromPerso(profile,
				new FileIdentifier(HexString.toByteArray(field.fid)).getFileIdentifier(), dfEid);
		if (ef == null) {
			return "";
		}
		TlvDataObject content = TlvDataObjectFactory.createTLVDataObject(ef.getContent());
		if (field.placeTag == null) {
			return firstString(content);
		}
		// DG17 carries a place (possibly in a SET), and the sub-fields sit under their own tags.
		TlvDataObject place = content;
		while (place instanceof ConstructedTlvDataObject constructed
				&& !constructed.getTlvDataObjectContainer().getTlvObjects().isEmpty()
				&& constructed.getTlvDataObject(field.placeTag) == null) {
			place = constructed.getTlvDataObjectContainer().getTlvObjects().get(0);
		}
		if (place instanceof ConstructedTlvDataObject constructed) {
			TlvDataObject part = constructed.getTlvDataObject(field.placeTag);
			return part == null ? "" : firstString(part);
		}
		return "";
	}

	/** @return the string of the first primitive part below the given TLV, {@code ""} if there is none */
	private static String firstString(TlvDataObject data) {
		if (data instanceof PrimitiveTlvDataObject primitive) {
			return new String(primitive.getValueField(), StandardCharsets.UTF_8);
		}
		if (data instanceof ConstructedTlvDataObject constructed) {
			for (TlvDataObject child : constructed.getTlvDataObjectContainer().getTlvObjects()) {
				String value = firstString(child);
				if (!value.isEmpty()) {
					return value;
				}
			}
		}
		return "";
	}

	private static String name(Personalization profile) {
		return profile.getClass().getSimpleName();
	}

	/** @return the entries of a character-set resource next to this class, in file order */
	private static List<String> readResource(String name) throws IOException {
		List<String> entries = new ArrayList<>();
		try (InputStream in = ProfileCharacterSetTest.class.getResourceAsStream(name)) {
			if (in == null) {
				throw new IOException(name + " is missing next to " + ProfileCharacterSetTest.class.getName());
			}
			try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
				String line;
				while ((line = reader.readLine()) != null) {
					if (line.startsWith("#") || line.isBlank()) {
						continue;
					}
					entries.add(line.substring(line.indexOf('\t') + 1));
				}
			}
		}
		return entries;
	}
}
