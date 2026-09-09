package de.persosim.simulator.perso.export;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Assume;
import org.junit.BeforeClass;
import org.junit.Test;

import de.persosim.simulator.perso.ProfileId;

/**
 * Which name means which shipped profile: the resolution the remote control uses to turn a name a caller wrote into a
 * file it can load.
 * <p>
 * {@code PersoSimRemoteControlImpl.loadPerso} must resolve names through {@link ProfileId}, the same
 * set the console's {@code loadperso} accepts. A literal check for "starts with {@code Profile} and ends with
 * {@code .perso}" matches none of the shipped files, which are called {@code nPA_…}, {@code eAT_…}, {@code UB_…},
 * {@code SP_…}. The documented form {@code loadperso nPA_03_J-MUSTERMANN.perso} was then looked up relative to the
 * working directory of the PersoSim process, reported as missing, and would not have had its overlay applied either.
 * <p>
 * The resolution is asked with the profile root given explicitly, so the test works against the real profile directory
 * without touching the configured (static, shared) paths.
 */
public class ShippedProfileResolutionTest {

	/** The shipped profiles, relative to this bundle (the working directory of a test run). */
	private static final Path PROFILES_DIR = Path.of("../de.persosim.simulator/personalization/profiles");

	/** The profile the cases below are about. */
	private static final ProfileId PROFILE = ProfileId.NPA_03;

	@BeforeClass
	public static void checkTheProfileDirectory() {
		Assume.assumeTrue("the profile directory is missing: " + PROFILES_DIR.toAbsolutePath(),
				Files.isDirectory(PROFILES_DIR));
	}

	/** The expected answer: the profile's own file, below the given root, absolute and normalised. */
	private static Path expected() {
		return PROFILES_DIR.resolve(PROFILE.fileName()).toAbsolutePath().normalize();
	}

	/** The file name, the form the controller's usage information advertises. */
	@Test
	public void testTheShippedFileNameResolves() {
		assertEquals(expected(), ProfileHelper.resolveShippedProfile(PROFILE.fileName(), PROFILES_DIR));
		assertTrue("the resolved file does not exist",
				Files.exists(ProfileHelper.resolveShippedProfile(PROFILE.fileName(), PROFILES_DIR)));
	}

	/** The id: the shortest form, and the name the profile is known by everywhere else. */
	@Test
	public void testTheIdResolves() {
		assertEquals(expected(), ProfileHelper.resolveShippedProfile(PROFILE.id(), PROFILES_DIR));
		assertEquals("the file name without its suffix as well", expected(),
				ProfileHelper.resolveShippedProfile("nPA_03_J-MUSTERMANN", PROFILES_DIR));
	}

	/** The personalization class, under its current and under its pre-rename name. */
	@Test
	public void testTheClassNameResolves() {
		assertEquals(expected(),
				ProfileHelper.resolveShippedProfile(PROFILE.clazz().getSimpleName(), PROFILES_DIR));
		assertEquals("the name the class had before 2026-09-09", expected(),
				ProfileHelper.resolveShippedProfile(PROFILE.classNameBeforeTheRename(), PROFILES_DIR));
	}

	/** A plain number, as in {@code loadperso 3}. */
	@Test
	public void testAProfileNumberResolves() {
		assertEquals(expected(), ProfileHelper.resolveShippedProfile("3", PROFILES_DIR));
		assertEquals(expected(), ProfileHelper.resolveShippedProfile("03", PROFILES_DIR));
	}

	/** Every shipped profile is reachable by its id and by its file name. */
	@Test
	public void testEveryShippedProfileIsReachable() {
		for (ProfileId profile : ProfileId.values()) {
			Path byId = ProfileHelper.resolveShippedProfile(profile.id(), PROFILES_DIR);
			Path byFileName = ProfileHelper.resolveShippedProfile(profile.fileName(), PROFILES_DIR);
			assertEquals(profile + " is not reachable by its id", byFileName, byId);
			assertTrue(profile + " resolves to a file that does not exist: " + byId, Files.exists(byId));
		}
	}

	/**
	 * A path is left to the caller: it is not a name of a shipped profile, and the caller has to be
	 * able to load a file from anywhere.
	 */
	@Test
	public void testAPathIsNotResolved() {
		assertNull(ProfileHelper.resolveShippedProfile(expected().toString(), PROFILES_DIR));
		assertNull(ProfileHelper.resolveShippedProfile("subdir/" + PROFILE.fileName(), PROFILES_DIR));
		assertNull(ProfileHelper.resolveShippedProfile("C:\\dir\\" + PROFILE.fileName(), PROFILES_DIR));
	}

	/** A name that means no shipped profile, and the cases where there is nothing to resolve with. */
	@Test
	public void testWhatResolvesToNothing() {
		assertNull(ProfileHelper.resolveShippedProfile("nPA_99", PROFILES_DIR));
		assertNull(ProfileHelper.resolveShippedProfile("my own profile.perso", PROFILES_DIR));
		assertNull(ProfileHelper.resolveShippedProfile(null, PROFILES_DIR));
		assertNull(ProfileHelper.resolveShippedProfile("   ", PROFILES_DIR));
		assertNull("without a profile root nothing can be resolved",
				ProfileHelper.resolveShippedProfile(PROFILE.id(), null));
	}
}
