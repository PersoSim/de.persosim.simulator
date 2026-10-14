package de.persosim.simulator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.junit.After;
import org.junit.Test;

import de.persosim.simulator.perso.ProfileId;

/**
 * Which file the user interface is told about after a command loaded a personalization. This hook makes
 * a "loadperso" of the PersoSimController show up on the Profile Selection page. Display-free: the loading
 * itself needs the OSGi simulator service, so the test covers the notification it ends in.
 */
public class PersonalizationLoadedListenerTest {

	/** The shipped artifact of {@link ProfileId#NPA_01}, relative to this bundle (the working directory). */
	private static final Path SHIPPED_PROFILE = Path
			.of("../de.persosim.simulator/personalization/profiles", ProfileId.NPA_01.fileName());

	private final List<Consumer<Path>> registered = new ArrayList<>();

	@After
	public void tearDown() {
		registered.forEach(CommandParser::removePersonalizationLoadedListener);
	}

	private void register(Consumer<Path> listener) {
		registered.add(listener);
		CommandParser.addPersonalizationLoadedListener(listener);
	}

	/** A file named by its path is reported by its absolute, normalised path. */
	@Test
	public void testAFileIsReportedByItsAbsolutePath() {
		List<Path> told = new ArrayList<>();
		register(told::add);

		CommandParser.notifyPersonalizationLoaded("../de.persosim.simulator/./personalization/profiles/"
				+ ProfileId.NPA_01.fileName());

		assertEquals(List.of(SHIPPED_PROFILE.toAbsolutePath().normalize()), told);
	}

	/** Something that names no file is not reported, because there is nothing the interface could select. */
	@Test
	public void testANameWithoutAFileIsNotReported() {
		List<Path> told = new ArrayList<>();
		register(told::add);

		CommandParser.notifyPersonalizationLoaded("no-such-profile.perso");
		CommandParser.notifyPersonalizationLoaded("");
		CommandParser.notifyPersonalizationLoaded(null);

		assertTrue("told about " + told, told.isEmpty());
		assertNull(CommandParser.loadedProfilePath("../de.persosim.simulator/personalization/profiles"));
	}

	/** A failing listener is logged and does not keep the others from being told. */
	@Test
	public void testAFailingListenerDoesNotStopTheOthers() {
		List<Path> told = new ArrayList<>();
		register(path -> {
			throw new IllegalStateException("failing listener");
		});
		register(told::add);

		CommandParser.notifyPersonalizationLoaded(SHIPPED_PROFILE.toString());

		assertEquals(1, told.size());
	}

	/** A listener registered twice is told once, and a removed one not at all. */
	@Test
	public void testRegistrationAndRemoval() {
		List<Path> told = new ArrayList<>();
		Consumer<Path> listener = told::add;
		register(listener);
		CommandParser.addPersonalizationLoadedListener(listener);

		CommandParser.notifyPersonalizationLoaded(SHIPPED_PROFILE.toString());
		assertEquals("told more than once", 1, told.size());

		CommandParser.removePersonalizationLoadedListener(listener);
		CommandParser.notifyPersonalizationLoaded(SHIPPED_PROFILE.toString());
		assertEquals("told after the removal", 1, told.size());
	}
}
