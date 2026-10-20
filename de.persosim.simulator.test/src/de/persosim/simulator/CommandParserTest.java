package de.persosim.simulator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Test;

import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.ProfileId;
import de.persosim.simulator.test.PersoSimTestCase;

public class CommandParserTest extends PersoSimTestCase {

	/**
	 * A profile that is always there: the shipped artifact of {@link ProfileId#NPA_01}, relative to this bundle
	 * (the working directory of a test run). Loading a personalization reconstructs its key pairs, so this class
	 * needs the crypto provider of {@link PersoSimTestCase}.
	 */
	private static final Path SHIPPED_PROFILE = Path
			.of("../de.persosim.simulator/personalization/profiles", ProfileId.NPA_01.fileName());

	/**
	 * Positive test case: parse arguments from an empty String.
	 */
	@Test
	public void testParseCommandEmptyString() {
		String[] result = CommandParser.parseCommand("");

		assertEquals(0, result.length);
	}

	/**
	 * Negative test case: parse arguments from null.
	 */
	@Test(expected = NullPointerException.class)
	public void testParseCommandNull() {
		System.out.println("test007");
		CommandParser.parseCommand(null);
	}

	/**
	 * Positive test case: parse arguments from a String containing spaces only at start and end.
	 */
	@Test
	public void testParseCommand_UntrimmedCoherentString() {
		String arg = "string";
		String[] result = CommandParser.parseCommand(" " + arg + "  ");

		assertEquals(1, result.length);
		assertEquals(result[0], arg);
	}

	/**
	 * Positive test case: parse arguments from a String containing spaces not only at start and end.
	 */
	@Test
	public void testParseCommand_IncoherentString() {
		String arg1 = "string1";
		String arg2 = "string 2";
		String[] result = CommandParser.parseCommand(" " + arg1 + "  " + arg2);

		assertEquals(2, result.length);
		assertEquals(result[0], arg1);
		assertEquals(result[1], arg2);
	}

	/**
	 * Negative test case: parse personalization from a perso identifier without OSGi-Context
	 * @throws Exception
	 */
	@Test(expected = IllegalArgumentException.class)
	public void testGetPerso_ValidIdentifier() throws Exception {
		CommandParser.getPerso("01", true);
	}

	/**
	 * Positive test case: a path to an existing profile file is loaded and yields the profile in that file.
	 * {@link ProfileId} names the artifact of every profile, so such a file always exists.
	 *
	 * @throws Exception if the profile cannot be loaded
	 */
	@Test
	public void testGetPerso_ValidFile() throws Exception {
		assertTrue("the shipped profile is not where it is expected: "
				+ SHIPPED_PROFILE.toAbsolutePath().normalize(), Files.isRegularFile(SHIPPED_PROFILE));

		Personalization perso = CommandParser.getPerso(SHIPPED_PROFILE.toString(), false);

		assertNotNull("the profile did not load from its path", perso);
		assertEquals("the file was loaded as another profile", ProfileId.NPA_01,
				ProfileId.of(perso.getClass()));
		assertFalse("the loaded personalization carries no layers", perso.getLayerList().isEmpty());
	}

	/**
	 * The same path with the overlay requested: without a configured overlay store there is nothing to overlay, so
	 * the profile arrives unchanged and the call does not fail. The console command ({@code loadperso <file>})
	 * takes this path, and it requests the overlay.
	 *
	 * @throws Exception if the profile cannot be loaded
	 */
	@Test
	public void testGetPerso_ValidFileAskingForTheOverlay() throws Exception {
		Personalization perso = CommandParser.getPerso(SHIPPED_PROFILE.toString(), true);

		assertNotNull("the profile did not load when the overlay was asked for", perso);
		assertEquals("the file was loaded as another profile", ProfileId.NPA_01,
				ProfileId.of(perso.getClass()));
	}

	/**
	 * Negative test case: parse personalization from a non-existing file.
	 * @throws Exception
	 */
	@Test(expected = IllegalArgumentException.class)
	public void testGetPerso_FileNotFound() throws Exception {
		CommandParser.getPerso("file not found", false);
	}

	/**
	 * Negative test case: parse personalization from an invalid existing file.
	 * @throws Exception
	 */
	@Test(expected = IllegalArgumentException.class)
	public void testGetPerso_InvalidFile() throws Exception {
		CommandParser.getPerso("src/de/persosim/simulator/PersoSimTest.java", false);
	}
}
