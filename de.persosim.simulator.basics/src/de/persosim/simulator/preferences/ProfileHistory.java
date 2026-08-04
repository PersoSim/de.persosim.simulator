package de.persosim.simulator.preferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The profiles selected last, across all sources (default profiles, UB profiles and profiles loaded
 * from a file): the {@value #MAX_ENTRIES} most recent ones, newest first and without duplicates.
 * Selecting a profile again moves it back to the top, and the oldest entry drops out. The
 * "Favourite Profile" radio offers this list.
 * <p>
 * Profiles are identified by their absolute path, so the list survives a restart (stored via
 * {@link PersoSimPreferenceManager}) and an entry can always be loaded again.
 */
public final class ProfileHistory {

	/** Number of profiles kept. */
	public static final int MAX_ENTRIES = 10;

	/** Preference holding the selected profiles, newest first. */
	private static final String CFG_PROFILE_HISTORY = "PROFILE_HISTORY";
	/** Separator between the stored paths. A line break cannot occur in a path. */
	private static final String SEPARATOR = "\n";

	private ProfileHistory() {
		// static use only
	}

	/**
	 * @return the absolute paths of the profiles selected last, newest first, or empty when there are none
	 */
	public static List<String> get() {
		String stored = PersoSimPreferenceManager.getPreference(CFG_PROFILE_HISTORY);
		if (stored == null || stored.isBlank()) {
			return List.of();
		}
		List<String> entries = new ArrayList<>();
		for (String entry : Arrays.asList(stored.split(SEPARATOR))) {
			String path = entry.trim();
			if (!path.isEmpty() && !entries.contains(path)) {
				entries.add(path);
			}
		}
		return entries;
	}

	/**
	 * Records a profile as the most recently selected one, dropping the oldest entry when the limit is
	 * reached. A blank path is ignored.
	 *
	 * @param absolutePath the profile's absolute path
	 */
	public static void remember(String absolutePath) {
		if (absolutePath == null || absolutePath.isBlank()) {
			return;
		}
		String path = absolutePath.trim();
		List<String> entries = new ArrayList<>(get());
		entries.remove(path); // selected again: move it back to the top
		entries.add(0, path);
		while (entries.size() > MAX_ENTRIES) {
			entries.remove(entries.size() - 1);
		}
		PersoSimPreferenceManager.storePreference(CFG_PROFILE_HISTORY, String.join(SEPARATOR, entries));
	}

	/**
	 * Removes a profile from the list, e.g. because its file has been deleted.
	 *
	 * @param absolutePath the profile's absolute path
	 */
	public static void remove(String absolutePath) {
		if (absolutePath == null) {
			return;
		}
		List<String> entries = new ArrayList<>(get());
		if (entries.remove(absolutePath.trim())) {
			PersoSimPreferenceManager.storePreference(CFG_PROFILE_HISTORY, String.join(SEPARATOR, entries));
		}
	}
}
