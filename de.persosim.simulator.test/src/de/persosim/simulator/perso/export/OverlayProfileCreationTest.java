package de.persosim.simulator.perso.export;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.perso.ProfileId;
import de.persosim.simulator.test.PersoSimTestCase;

/**
 * Tests the creation of the missing overlay profiles, which the application runs at startup: a profile file it
 * cannot read has to be reported and skipped without stopping the others. One foreign or outdated {@code .perso},
 * or one whose personalization class is missing from the build, must not keep the application from starting.
 * <p>
 * The test uses the variant that takes both roots, so it works on its own directories and leaves the configured
 * profile paths (static state shared with the other tests) untouched.
 */
public class OverlayProfileCreationTest extends PersoSimTestCase {

	/** The profile that is copied around here. */
	private static final ProfileId PROFILE = ProfileId.NPA_01;

	/** A shipped profile to copy, relative to this bundle (the working directory of a test run). */
	private static final Path SHIPPED_PROFILE = Path
			.of("../de.persosim.simulator/personalization/profiles/" + PROFILE.fileName());

	/** The name that profile's overlay has: its id, not the name of its class. */
	private static final String OVERLAY = PROFILE.id() + ProfileHelper.OVERLAY_PROFILE_FILE_SUFFIX;

	/**
	 * The name of its overlay before the profiles had ids: named after the personalization class, under the name
	 * that class had before the rename of 2026-09-09. An overlay store written by an older PersoSim carries this
	 * name.
	 */
	private static final String OVERLAY_BEFORE_IDS = PROFILE.classNameBeforeTheRename()
			+ ProfileHelper.OVERLAY_PROFILE_FILE_SUFFIX;

	private Path profiles;
	private Path overlays;

	@Before
	public void createDirectories() throws IOException {
		Path root = Files.createTempDirectory("persosim-overlay-test");
		profiles = Files.createDirectories(root.resolve("profiles"));
		overlays = root.resolve("profiles_overlays");
	}

	/** A readable profile gets its overlay profile. */
	@Test
	public void testOverlayProfileIsCreated() throws IOException {
		copyShippedProfile(PROFILE.fileName());

		ProfileHelper.createAllMissingOverlayProfileFiles(profiles, overlays, false);

		assertTrue("no overlay profile was created", Files.exists(overlays.resolve(OVERLAY)));
	}

	/** An unreadable profile is skipped and does not keep the others from being processed. */
	@Test
	public void testUnreadableProfileIsSkipped() throws IOException {
		// A personalization class that does not exist: this is how an outdated profile file or one from another
		// build looks to the deserialization.
		Files.writeString(profiles.resolve("Broken.perso"),
				"<de.persosim.simulator.perso.ProfileDoesNotExist id=\"1\"/>\n", StandardCharsets.UTF_8);
		copyShippedProfile(PROFILE.fileName());

		ProfileHelper.createAllMissingOverlayProfileFiles(profiles, overlays, false);

		assertFalse("the unreadable profile must not get an overlay profile",
				Files.exists(overlays.resolve("Broken.json")));
		assertTrue("the readable profile was skipped as well", Files.exists(overlays.resolve(OVERLAY)));
	}

	/** An existing overlay profile is kept: only the missing ones are created. */
	@Test
	public void testExistingOverlayProfileIsKept() throws IOException {
		copyShippedProfile(PROFILE.fileName());
		Files.createDirectories(overlays);
		Path existing = overlays.resolve(OVERLAY);
		Files.writeString(existing, "{}", StandardCharsets.UTF_8);

		ProfileHelper.createAllMissingOverlayProfileFiles(profiles, overlays, false);

		assertEquals("the existing overlay profile was overwritten", "{}", Files.readString(existing));
	}

	/** Overlay profiles of profiles in sub-directories mirror that structure. */
	@Test
	public void testSubDirectoriesAreMirrored() throws IOException {
		Path subDirectory = Files.createDirectories(profiles.resolve("special"));
		Files.copy(SHIPPED_PROFILE, subDirectory.resolve(PROFILE.fileName()));

		ProfileHelper.createAllMissingOverlayProfileFiles(profiles, overlays, false);

		assertTrue("the overlay profile is not below the mirrored sub-directory",
				Files.exists(overlays.resolve("special").resolve(OVERLAY)));
	}

	/**
	 * An overlay written before the profiles had ids is named after the personalization class, under the name that
	 * class had at the time ({@code Profile01.json}). It has to count as the profile's overlay. Otherwise a fresh
	 * one would be created next to it, with newly generated RI keys, and the persisted keys would silently stop
	 * being used.
	 */
	@Test
	public void testAnOverlayFromBeforeTheIdsIsKept() throws IOException {
		copyShippedProfile(PROFILE.fileName());
		Files.createDirectories(overlays);
		Path fromBeforeTheIds = overlays.resolve(OVERLAY_BEFORE_IDS);
		Files.writeString(fromBeforeTheIds, "{}", StandardCharsets.UTF_8);

		ProfileHelper.createAllMissingOverlayProfileFiles(profiles, overlays, false);

		assertEquals("the overlay from before the ids was overwritten",
				"{}", Files.readString(fromBeforeTheIds));
		assertFalse("a second overlay was created next to the existing one",
				Files.exists(overlays.resolve(OVERLAY)));
	}

	private void copyShippedProfile(String name) throws IOException {
		assertTrue("the shipped profile is missing: " + SHIPPED_PROFILE.toAbsolutePath(),
				Files.exists(SHIPPED_PROFILE));
		Files.copy(SHIPPED_PROFILE, profiles.resolve(name));
	}
}
