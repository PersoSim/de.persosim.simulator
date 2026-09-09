package de.persosim.simulator.preferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.test.InMemoryPreferenceAccessor;
import de.persosim.simulator.test.PersoSimTestCase;

/**
 * Tests the profile history behind the wizard's "Profile History" source: switching profiles
 * repeatedly across all sources, the limit of kept entries and what the dropdown then offers.
 */
public class ProfileHistoryTest extends PersoSimTestCase {

	/** Folder of the profiles shipped with the simulator, as the wizard sees them. */
	private static final String BUNDLED = "/opt/persosim/personalization/profiles/";
	/** A profile the user picked from somewhere else. */
	private static final String OWN = "/home/stefan/own/";

	@Before
	public void setUp() {
		InMemoryPreferenceAccessor.install();
		// Reset through the API under test: the accessor is shared with the other tests (and may even be
		// the real one in an OSGi run), so clearing a map of our own would not be enough.
		for (String path : new ArrayList<>(ProfileHistory.get())) {
			ProfileHistory.remove(path);
		}
	}

	/** Profiles from all sources land in one list, most recently selected first. */
	@Test
	public void testSelectionsAcrossAllSourcesAreKeptNewestFirst() {
		ProfileHistory.remember(BUNDLED + "ProfileNPA01.perso");
		ProfileHistory.remember(BUNDLED + "ProfileUB01.perso");
		ProfileHistory.remember(OWN + "Testcard.perso");
		ProfileHistory.remember(BUNDLED + "ProfileNPA05.perso");

		assertEquals(List.of(BUNDLED + "ProfileNPA05.perso", OWN + "Testcard.perso", BUNDLED + "ProfileUB01.perso",
				BUNDLED + "ProfileNPA01.perso"), ProfileHistory.get());
		// What the dropdown lists.
		assertEquals(List.of("ProfileNPA05.perso", "Testcard.perso", "ProfileUB01.perso", "ProfileNPA01.perso"),
				fileNames());
	}

	/** Selecting a profile again moves it back to the top without duplicating it. */
	@Test
	public void testKnownProfileMovesToTheTop() {
		ProfileHistory.remember(BUNDLED + "ProfileNPA01.perso");
		ProfileHistory.remember(BUNDLED + "ProfileUB01.perso");
		ProfileHistory.remember(BUNDLED + "ProfileNPA01.perso");

		assertEquals(List.of(BUNDLED + "ProfileNPA01.perso", BUNDLED + "ProfileUB01.perso"), ProfileHistory.get());
	}

	/** Beyond the limit the oldest entries drop out. */
	@Test
	public void testOnlyTheLastProfilesAreKept() {
		for (int i = 1; i <= ProfileHistory.MAX_ENTRIES + 3; i++) {
			ProfileHistory.remember(BUNDLED + String.format("Profile%02d.perso", i));
		}

		List<String> entries = ProfileHistory.get();
		assertEquals(ProfileHistory.MAX_ENTRIES, entries.size());
		assertEquals(BUNDLED + String.format("Profile%02d.perso", ProfileHistory.MAX_ENTRIES + 3), entries.get(0));
		assertTrue("the first selections must have dropped out",
				entries.stream().noneMatch(entry -> entry.endsWith("ProfileNPA01.perso")
						|| entry.endsWith("ProfileNPA02.perso") || entry.endsWith("ProfileNPA03.perso")));
	}

	/**
	 * Two profiles of the same name in different folders are separate entries. This is why the
	 * dropdown resolves its selection by index, not by name.
	 */
	@Test
	public void testSameFileNameFromDifferentFolders() {
		ProfileHistory.remember(BUNDLED + "ProfileNPA01.perso");
		ProfileHistory.remember(OWN + "ProfileNPA01.perso");

		assertEquals(List.of(OWN + "ProfileNPA01.perso", BUNDLED + "ProfileNPA01.perso"), ProfileHistory.get());
		assertEquals(List.of("ProfileNPA01.perso", "ProfileNPA01.perso"), fileNames());
	}

	/** An entry can be removed again, e.g. because the profile file was deleted. */
	@Test
	public void testRemove() {
		ProfileHistory.remember(BUNDLED + "ProfileNPA01.perso");
		ProfileHistory.remember(OWN + "Testcard.perso");

		ProfileHistory.remove(OWN + "Testcard.perso");

		assertEquals(List.of(BUNDLED + "ProfileNPA01.perso"), ProfileHistory.get());
	}

	/** Nothing to remember: an empty history offers nothing, blank paths are ignored. */
	@Test
	public void testEmptyHistoryAndBlankPaths() {
		assertTrue(ProfileHistory.get().isEmpty());

		ProfileHistory.remember(null);
		ProfileHistory.remember("   ");

		assertTrue(ProfileHistory.get().isEmpty());
	}

	/** @return the file names the dropdown shows, in the order of the stored entries */
	private static List<String> fileNames() {
		List<String> names = new ArrayList<>();
		for (String path : ProfileHistory.get()) {
			names.add(path.substring(path.lastIndexOf('/') + 1));
		}
		return names;
	}
}
