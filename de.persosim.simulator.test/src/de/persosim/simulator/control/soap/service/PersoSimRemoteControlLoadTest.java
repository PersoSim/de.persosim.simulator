package de.persosim.simulator.control.soap.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import de.persosim.simulator.perso.ProfileId;
import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;
import de.persosim.simulator.test.InMemoryPreferenceAccessor;

/**
 * What the remote control answers for a profile it cannot load: the part of
 * {@link PersoSimRemoteControlImpl#loadPerso(String)} that is reachable without an OSGi environment.
 * <p>
 * The method resolves the name first and only then reaches for the simulator through the bundle
 * activator, so each of its early exits can be driven from a plain test. A successful load cannot be
 * shown here. The resolution behind it is covered by {@code perso.export.ShippedProfileResolutionTest}.
 */
public class PersoSimRemoteControlLoadTest {

	/** The preference that decides whether the application may open dialogs. */
	private static final String PREF_NON_INTERACTIVE = "PREF_NON_INTERACTIVE";

	private final PersoSimRemoteControlImpl remoteControl = new PersoSimRemoteControlImpl();

	/** A name that means no shipped profile and no existing file is reported as missing. */
	@Test
	public void testANameThatMeansNothingIsReportedAsMissing() {
		PersoSimRemoteControlResult result = remoteControl.loadPerso("nPA_99");

		assertEquals(PersoSimRemoteControlImpl.RESULT_NO_SUCH_FILE, result.getResultCode());
		assertTrue("the answer does not say what is wrong: " + result.getResultMessage(),
				result.getResultMessage().contains("File does not exist."));
		assertTrue("the answer does not name what was asked for: " + result.getResultMessage(),
				result.getResultMessage().contains("nPA_99"));
	}

	/**
	 * A remote call leaves PersoSim in the mode it found it in.
	 * <p>
	 * While the call runs the application is switched to non-interactive mode, so a failed command does
	 * not open a modal error dialog nobody is there to click
	 * ({@code de.persosim.simulator.ui.Activator.executeUserCommands}). The mode is restored in a
	 * {@code finally}, so an exception cannot leave PersoSim non-interactive for the rest of the session,
	 * and it is restored to its previous value, not to {@code false}.
	 */
	@Test
	public void testTheModeIsRestoredAfterACall() {
		InMemoryPreferenceAccessor.install();
		for (String before : new String[] { Boolean.FALSE.toString(), Boolean.TRUE.toString() }) {
			PersoSimPreferenceManager.storePreference(PREF_NON_INTERACTIVE, before);

			remoteControl.loadPerso("nPA_99");

			assertEquals("the mode was not restored after loadPerso", before,
					PersoSimPreferenceManager.getPreference(PREF_NON_INTERACTIVE));
		}
	}

	/**
	 * A name that is no valid path at all is refused with its own reason. Reachable because
	 * {@code Path.of} throws an {@code InvalidPathException} for it, which is an
	 * {@link IllegalArgumentException} - the type the method catches.
	 */
	@Test
	public void testAnInvalidPathIsReportedAsSuch() {
		String noPath = "a" + (char) 0 + "b";

		PersoSimRemoteControlResult result = remoteControl.loadPerso(noPath);

		assertEquals(PersoSimRemoteControlImpl.RESULT_NO_SUCH_FILE, result.getResultCode());
		assertTrue("the answer does not say that the path is invalid: " + result.getResultMessage(),
				result.getResultMessage().contains("Invalid file path"));
	}

	/** A directory is refused with its own reason instead of being loaded. */
	@Test
	public void testADirectoryIsRefused() {
		PersoSimRemoteControlResult result = remoteControl.loadPerso(System.getProperty("java.io.tmpdir"));

		assertEquals(PersoSimRemoteControlImpl.RESULT_NO_SUCH_FILE, result.getResultCode());
		assertTrue("a directory must be refused as one: " + result.getResultMessage(),
				result.getResultMessage().contains("Path is a directory."));
	}

	/**
	 * The identifier of a shipped profile is resolved before the file is looked for, provided a profile
	 * root is configured. Without one (as in this test run) the resolution finds nothing, so the message
	 * names the identifier unchanged.
	 */
	@Test
	public void testTheResolutionIsAskedBeforeTheFileIsLookedFor() {
		String identifier = ProfileId.NPA_03.id();

		if (ProfileHelper.getRootPathPersoFiles() == null) {
			PersoSimRemoteControlResult result = remoteControl.loadPerso(identifier);
			assertEquals("without a profile root there is nothing to resolve with",
					PersoSimRemoteControlImpl.RESULT_NO_SUCH_FILE, result.getResultCode());
			assertTrue("the answer does not name the identifier: " + result.getResultMessage(),
					result.getResultMessage().contains(identifier));
		}
		else {
			assertEquals("with a root configured the id has to resolve to the shipped file",
					ProfileHelper.getRootPathPersoFiles().resolve(ProfileId.NPA_03.fileName()).toAbsolutePath(),
					ProfileHelper.resolveShippedProfile(identifier));
		}
	}
}
