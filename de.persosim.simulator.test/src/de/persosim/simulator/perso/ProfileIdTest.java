package de.persosim.simulator.perso;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

import de.persosim.simulator.test.PersoSimTestCase;

/**
 * Holds the profile table against the files it describes, and the constant root element against a real
 * profile.
 * <p>
 * {@link ProfileId} is the one place where a profile's id, its personalization class and its shipped
 * file hang together, so the artifact tests, the overlay naming and {@code loadperso} cannot disagree
 * about it.
 */
public class ProfileIdTest extends PersoSimTestCase {

	/** The shipped profiles, relative to this bundle (the working directory of a test run). */
	private static final Path PROFILES_DIR = Path.of("../de.persosim.simulator/personalization/profiles");

	/** Every shipped {@code .perso} file is in the table, and every entry of the table is shipped. */
	@Test
	public void testTheTableAndTheProfileDirectoryAgree() throws IOException {
		List<String> shipped = new ArrayList<>();
		try (var files = Files.list(PROFILES_DIR)) {
			files.map(path -> path.getFileName().toString()).filter(name -> name.endsWith(".perso")).sorted()
					.forEach(shipped::add);
		}
		assertFalse("no profile files found in " + PROFILES_DIR.toAbsolutePath(), shipped.isEmpty());

		for (String fileName : shipped) {
			ProfileId profile = ProfileId.of(fileName);
			assertNotNull("the shipped profile '" + fileName + "' is in no ProfileId entry", profile);
			assertEquals("wrong file name for " + profile, fileName, profile.fileName());
		}
		for (ProfileId profile : ProfileId.values()) {
			assertTrue("the file of " + profile + " is not shipped: " + profile.fileName(),
					shipped.contains(profile.fileName()));
		}
	}

	/** Every file really holds the personalization class the table names for it. */
	@Test
	public void testEveryFileHoldsTheClassTheTableNames() {
		for (ProfileId profile : ProfileId.values()) {
			String rootType = PersonalizationFactory.readRootType(PROFILES_DIR.resolve(profile.fileName()));
			assertNotNull("cannot read the root element of " + profile.fileName(), rootType);
			ProfileId fromFile = ProfileId.of(rootType);
			assertEquals("the root element of " + profile.fileName() + " says '" + rootType + "'", profile,
					fromFile);
		}
	}

	/** Ids, classes and file names each identify exactly one profile. */
	@Test
	public void testTheTableIsFreeOfDuplicates() {
		Set<String> ids = new HashSet<>();
		Set<String> fileNames = new HashSet<>();
		Set<Class<?>> classes = new HashSet<>();
		for (ProfileId profile : ProfileId.values()) {
			assertTrue("the id '" + profile.id() + "' is used twice", ids.add(profile.id()));
			assertTrue("the file '" + profile.fileName() + "' is used twice", fileNames.add(profile.fileName()));
			assertTrue("the class " + profile.clazz() + " is used twice", classes.add(profile.clazz()));
		}
	}

	/** What a caller may write down to name a profile. */
	@Test
	public void testWhatResolvesToAProfile() {
		assertEquals(ProfileId.NPA_01, ProfileId.of("nPA_01"));
		assertEquals(ProfileId.NPA_01, ProfileId.of("nPA_01_E-MUSTERMANN.perso"));
		assertEquals(ProfileId.NPA_01, ProfileId.of("nPA_01_E-MUSTERMANN"));
		assertEquals(ProfileId.NPA_01, ProfileId.of("ProfileNPA01"));
		assertEquals(ProfileId.NPA_01, ProfileId.of("de.persosim.simulator.perso.ProfileNPA01"));
		assertEquals("the name the class has in older PersoSim versions still resolves",
				ProfileId.NPA_01, ProfileId.of("Profile01"));
		assertEquals(ProfileId.NPA_01, ProfileId.of("de.persosim.simulator.perso.Profile01"));
		assertEquals(ProfileId.EAT_02, ProfileId.of("ProfileAT02"));
		assertEquals(ProfileId.SP_01, ProfileId.of("ProfileSP01"));
		assertEquals("a hand-typed identifier is not case-sensitive", ProfileId.NPA_01, ProfileId.of("npa_01"));
		assertEquals("surrounding blanks do not matter", ProfileId.NPA_01, ProfileId.of("  nPA_01  "));
		assertEquals(ProfileId.EAT_04, ProfileId.of("eAT_04"));
		assertEquals(ProfileId.SP_01, ProfileId.of("SP_01_UNSUPPORTED_CHARACTERS_1.perso"));

		assertNull(ProfileId.of("nPA_99"));
		assertNull(ProfileId.of("Profile99"));
		assertNull(ProfileId.of((String) null));
		assertNull(ProfileId.of("   "));
	}

	/**
	 * A plain number is the historic {@code loadperso 1} form and means the nPA profile of that number.
	 * It must not be built from a file-name pattern such as {@code ProfileNPA01.perso}, a file that does not exist.
	 */
	@Test
	public void testAPlainNumberIsAnNpaProfile() {
		assertEquals(ProfileId.NPA_01, ProfileId.of("1"));
		assertEquals(ProfileId.NPA_01, ProfileId.of("01"));
		assertEquals(ProfileId.NPA_09, ProfileId.of("9"));
		assertEquals("the numeric form must also cover two-digit ids above 11", ProfileId.NPA_13, ProfileId.of("13"));
		assertNull(ProfileId.of("15"));
		assertNull(ProfileId.of("0"));
	}

	/**
	 * The name every class has in older PersoSim versions. It is kept only to find an overlay profile
	 * that an older PersoSim wrote.
	 */
	@Test
	public void testTheClassNameFromBeforeTheRename() {
		assertEquals("Profile01", ProfileId.NPA_01.classNameBeforeTheRename());
		assertEquals("Profile13", ProfileId.NPA_13.classNameBeforeTheRename());
		assertEquals("ProfileAT04", ProfileId.EAT_04.classNameBeforeTheRename());
		assertEquals("ProfileSP01", ProfileId.SP_01.classNameBeforeTheRename());
		assertEquals("the UB profiles were not renamed", "ProfileUB03", ProfileId.UB_03.classNameBeforeTheRename());
		assertEquals("nor was the reference card", "DefaultPersoGt", ProfileId.GT_REF.classNameBeforeTheRename());

		for (ProfileId profile : ProfileId.values()) {
			assertNotNull(profile + " has no class name of older PersoSim versions", profile.classNameBeforeTheRename());
			assertTrue(profile + "'s old name is no Java identifier: " + profile.classNameBeforeTheRename(),
					profile.classNameBeforeTheRename().matches("[A-Za-z][A-Za-z0-9]*"));
			assertEquals("the old name has to resolve to the profile again", profile,
					ProfileId.of(profile.classNameBeforeTheRename()));
		}
	}

	/**
	 * The class is matched exactly: {@link DefaultPersoGt} extends {@link ProfileNPA01}, so matching by
	 * assignability would answer with the wrong profile, and with it the wrong file and the wrong overlay.
	 */
	@Test
	public void testTheClassIsMatchedExactly() {
		assertEquals(ProfileId.NPA_01, ProfileId.of(ProfileNPA01.class));
		assertEquals(ProfileId.GT_REF, ProfileId.of(DefaultPersoGt.class));
		assertTrue("DefaultPersoGt must extend ProfileNPA01, otherwise this test proves nothing",
				ProfileNPA01.class.isAssignableFrom(DefaultPersoGt.class));

		assertNull(ProfileId.of(AbstractProfile.class));
		assertNull(ProfileId.of((Class<?>) null));
	}

	/**
	 * A file name may contain hyphens, a Java class name may not. This is why the relation is a table
	 * and is never derived from a name.
	 */
	@Test
	public void testAFileNameWithHyphensNamesItsClassThroughTheTable() {
		ProfileId profile = ProfileId.of("nPA_06_H-VON-DREBENBUSCH-DALGOSSEN.perso");
		assertEquals(ProfileId.NPA_06, profile);
		assertEquals("ProfileNPA06", profile.clazz().getSimpleName());
		assertFalse("a class name cannot contain a hyphen", profile.clazz().getName().contains("-"));
		assertTrue("this profile's file name is the one with the hyphens", profile.fileName().contains("-"));
	}

	/** A profile is written under the constant root element and reads back as itself. */
	@Test
	public void testAProfileIsWrittenUnderTheConstantRootElement() {
		Personalization perso = new ProfileNPA01();

		StringWriter writer = new StringWriter();
		PersonalizationFactory.marshal(perso, writer);
		String xml = writer.toString();

		assertTrue("the root element is not the constant one: " + firstLine(xml),
				xml.startsWith("<" + PersonalizationFactory.ROOT_ELEMENT + " class=\"" + ProfileId.NPA_01.id() + "\""));
		assertFalse("the package and class name are still in the file", xml.contains(ProfileNPA01.class.getName()));

		Object read = PersonalizationFactory.unmarshal(new StringReader(xml));
		assertEquals(ProfileNPA01.class, read.getClass());
	}

	/**
	 * A file written before the constant root element existed still loads: its root element is the
	 * personalization class, and XStream falls back to the element name when there is no id.
	 */
	@Test
	public void testAFileWithTheClassAsItsRootElementStillLoads() {
		StringWriter writer = new StringWriter();
		PersonalizationFactory.marshal(new ProfileNPA01(), writer);
		String className = ProfileNPA01.class.getName();
		String asWrittenBefore = writer.toString()
				.replace("<" + PersonalizationFactory.ROOT_ELEMENT + " class=\"" + ProfileId.NPA_01.id() + "\"",
						"<" + className)
				.replace("</" + PersonalizationFactory.ROOT_ELEMENT + ">", "</" + className + ">");

		Object read = PersonalizationFactory.unmarshal(new StringReader(asWrittenBefore));
		assertEquals(ProfileNPA01.class, read.getClass());
	}

	/** The root element is read without deserializing the profile, in both notations. */
	@Test
	public void testReadingTheRootTypeOfAFile() throws IOException {
		Path file = Files.createTempFile("persosim-root-element", ".perso");
		Files.writeString(file, "<Profile class=\"nPA_02\" id=\"1\">\n  <layers/>\n</Profile>\n");
		assertEquals("nPA_02", PersonalizationFactory.readRootType(file));

		Files.writeString(file, "<de.persosim.simulator.perso.ProfileNPA02 id=\"1\"/>\n");
		assertEquals("de.persosim.simulator.perso.ProfileNPA02", PersonalizationFactory.readRootType(file));

		Files.writeString(file, "<?xml version=\"1.0\"?>\n<!-- a comment -->\n<Profile class=\"SP_01\">\n");
		assertEquals("an XML declaration and a comment are skipped", "SP_01",
				PersonalizationFactory.readRootType(file));

		// XStream escapes '$' as "_-" and '_' as "__" in an element name.
		Files.writeString(file, "<some.Outer_-Inner__1 id=\"1\"/>\n");
		assertEquals("some.Outer$Inner_1", PersonalizationFactory.readRootType(file));

		Files.writeString(file, "");
		assertNull("an empty file names nothing", PersonalizationFactory.readRootType(file));
		assertNull("a file that is not there names nothing",
				PersonalizationFactory.readRootType(file.resolveSibling("does-not-exist.perso")));
		Files.deleteIfExists(file);
	}

	private static String firstLine(String xml) {
		int end = xml.indexOf('\n');
		return end < 0 ? xml : xml.substring(0, end);
	}
}
