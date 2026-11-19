package de.persosim.simulator.perso;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;
import de.persosim.simulator.preferences.ProfileHistory;
import de.persosim.simulator.test.InMemoryPreferenceAccessor;
import de.persosim.simulator.test.PersoSimTestCase;

/**
 * Tests {@link ProfileHelper#PREF_SHOW_HIDDEN_PROFILES}: the hidden profiles are offered only when it is
 * {@code true}, and the startup check removes them from the profile history otherwise.
 */
public class HiddenProfilesTest extends PersoSimTestCase {

	private static final String PROFILES = "/opt/persosim/personalization/profiles/";
	private static final String HIDDEN = PROFILES + "DefaultPersoGt.perso";
	private static final String DEFAULT = PROFILES + "nPA_01_E-MUSTERMANN.perso";
	private static final String OTHER = PROFILES + "UB_01_M-MUSTERMANN.perso";

	@Before
	public void setUp() {
		InMemoryPreferenceAccessor.install();
		clearHistory();
	}

	@After
	public void tearDown() {
		// The accessor is shared with the other tests, so the flag goes back to its initial value.
		PersoSimPreferenceManager.storePreference(ProfileHelper.PREF_SHOW_HIDDEN_PROFILES, "false", false);
		clearHistory();
	}

	@Test
	public void testHiddenProfileIsNotShownWithoutTheFlag() {
		PersoSimPreferenceManager.storePreference(ProfileHelper.PREF_SHOW_HIDDEN_PROFILES, "false", false);

		assertFalse(ProfileHelper.isProfileShown("DefaultPersoGt.perso"));
		assertTrue(ProfileHelper.isProfileShown("nPA_01_E-MUSTERMANN.perso"));
		assertEquals(ProfileHelper.PROFILES_NOT_SHOWN, ProfileHelper.profilesNotShown());
	}

	@Test
	public void testHiddenProfileIsShownWithTheFlag() {
		PersoSimPreferenceManager.storePreference(ProfileHelper.PREF_SHOW_HIDDEN_PROFILES, "true", false);

		assertTrue(ProfileHelper.isProfileShown("DefaultPersoGt.perso"));
		assertTrue(ProfileHelper.isProfileShown("nPA_01_E-MUSTERMANN.perso"));
		assertEquals(List.of(), ProfileHelper.profilesNotShown());
	}

	/** Anything but {@code true} keeps the profiles hidden. */
	@Test
	public void testOtherValuesKeepTheProfileHidden() {
		for (String value : new String[] { "", "yes", "1", "false " }) {
			PersoSimPreferenceManager.storePreference(ProfileHelper.PREF_SHOW_HIDDEN_PROFILES, value, false);
			assertFalse("value '" + value + "'", ProfileHelper.isProfileShown("DefaultPersoGt.perso"));
		}
	}

	@Test
	public void testStartupCheckRemovesHiddenProfilesFromTheHistoryWithoutTheFlag() {
		PersoSimPreferenceManager.storePreference(ProfileHelper.PREF_SHOW_HIDDEN_PROFILES, "false", false);
		ProfileHistory.remember(DEFAULT);
		ProfileHistory.remember(HIDDEN);
		ProfileHistory.remember(OTHER);

		ProfileHelper.checkHiddenProfilesSetting();

		assertEquals(List.of(OTHER, DEFAULT), ProfileHistory.get());
	}

	@Test
	public void testStartupCheckKeepsTheHistoryWithTheFlag() {
		PersoSimPreferenceManager.storePreference(ProfileHelper.PREF_SHOW_HIDDEN_PROFILES, "true", false);
		ProfileHistory.remember(DEFAULT);
		ProfileHistory.remember(HIDDEN);
		ProfileHistory.remember(OTHER);

		ProfileHelper.checkHiddenProfilesSetting();

		assertEquals(List.of(OTHER, HIDDEN, DEFAULT), ProfileHistory.get());
		assertEquals("true", PersoSimPreferenceManager.getPreference(ProfileHelper.PREF_SHOW_HIDDEN_PROFILES));
	}

	/** The startup check never changes a value that is already there. */
	@Test
	public void testStartupCheckKeepsAnExistingValue() {
		PersoSimPreferenceManager.storePreference(ProfileHelper.PREF_SHOW_HIDDEN_PROFILES, "true", false);

		ProfileHelper.checkHiddenProfilesSetting();

		assertEquals("true", PersoSimPreferenceManager.getPreference(ProfileHelper.PREF_SHOW_HIDDEN_PROFILES));
	}

	private static void clearHistory() {
		for (String path : new ArrayList<>(ProfileHistory.get())) {
			ProfileHistory.remove(path);
		}
	}
}
