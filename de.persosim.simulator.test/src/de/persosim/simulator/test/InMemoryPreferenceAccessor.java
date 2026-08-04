package de.persosim.simulator.test;

import java.util.HashMap;
import java.util.Map;

import de.persosim.simulator.preferences.PersoSimPreferenceManager;
import de.persosim.simulator.utils.PreferenceAccessor;

/**
 * Preference accessor for tests that keeps the values in memory.
 * <p>
 * {@link PersoSimPreferenceManager} keeps the first accessor it is given for the whole JVM, so all tests
 * have to share this one instance. A second test class would otherwise install its own store, which the manager
 * ignores, and both would then read the same values while each clears only its own map. For the same reason a test
 * must reset the data it uses through the API of the class under test, not by clearing a map here: in an OSGi test
 * run the accessor may already have been installed by a bundle activator.
 */
public class InMemoryPreferenceAccessor implements PreferenceAccessor {

	private static final Map<String, String> VALUES = new HashMap<>();

	/** Installs the in-memory store, unless an accessor is already available. */
	public static void install() {
		PersoSimPreferenceManager.setPreferenceAccessorIfNotAvailable(new InMemoryPreferenceAccessor());
	}

	@Override
	public void set(String key, String value) {
		VALUES.put(key, value);
	}

	@Override
	public String get(String key) {
		return VALUES.get(key);
	}
}
