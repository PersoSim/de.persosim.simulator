package de.persosim.simulator.adapter.socket.ui.parts;

import java.util.HashMap;
import java.util.Map;

import de.persosim.simulator.preferences.PersoSimPreferenceManager;
import de.persosim.simulator.utils.PreferenceAccessor;

/**
 * In-memory preferences for the panel tests: the configuration composites read their values through
 * {@link PersoSimPreferenceManager}, which needs an accessor.
 * <p>
 * The manager keeps the first accessor of the JVM, so all tests share this one, and each test sets the values
 * it needs explicitly.
 */
public final class TestPreferences implements PreferenceAccessor {

	private static final Map<String, String> VALUES = new HashMap<>();
	private static final TestPreferences INSTANCE = new TestPreferences();

	private TestPreferences() {
		// use install()
	}

	/** Installs the accessor if the JVM has none yet. */
	public static void install() {
		PersoSimPreferenceManager.setPreferenceAccessorIfNotAvailable(INSTANCE);
	}

	/**
	 * Sets a preference through the API under test, so it works with whichever accessor is installed.
	 *
	 * @param key   the preference key
	 * @param value the value to store
	 */
	public static void store(String key, String value) {
		PersoSimPreferenceManager.storePreference(key, value);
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
