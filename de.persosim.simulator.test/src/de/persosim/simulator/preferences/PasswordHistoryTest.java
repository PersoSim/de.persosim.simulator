package de.persosim.simulator.preferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.checkers.PasswordChecker.PasswordType;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.utils.PreferenceAccessor;

/**
 * Tests the password history behind the Simulation page's PIN/CAN/PUK field: repeated entry, the
 * separation of the three types (what switching the type in the panel shows) and the list offered by
 * the drop-down.
 */
public class PasswordHistoryTest extends PersoSimTestCase {

	/** In-memory preferences, so the test does not touch the real ones. */
	private static final Map<String, String> PREFERENCES = new HashMap<>();

	static {
		// The manager keeps the first accessor it is given, so this has to happen once for the JVM.
		PersoSimPreferenceManager.setPreferenceAccessorIfNotAvailable(new PreferenceAccessor() {

			@Override
			public void set(String key, String value) {
				PREFERENCES.put(key, value);
			}

			@Override
			public String get(String key) {
				return PREFERENCES.get(key);
			}
		});
	}

	@Before
	public void setUp() {
		PREFERENCES.clear();
	}

	/** Entering several passwords keeps them most recent first. */
	@Test
	public void testRememberKeepsMostRecentFirst() {
		PasswordHistory.remember(PasswordType.PIN, "111111");
		PasswordHistory.remember(PasswordType.PIN, "222222");
		PasswordHistory.remember(PasswordType.PIN, "333333");

		assertEquals(List.of("333333", "222222", "111111"), PasswordHistory.get(PasswordType.PIN));
		// This is the value every automatic mechanism uses.
		assertEquals("333333", PasswordHistory.getMostRecent(PasswordType.PIN));
	}

	/** Entering more than the limit drops the oldest values. */
	@Test
	public void testRememberKeepsOnlyTheLastFive() {
		for (int i = 1; i <= PasswordHistory.MAX_ENTRIES + 3; i++) {
			PasswordHistory.remember(PasswordType.PIN, "10000" + i);
		}

		List<String> entries = PasswordHistory.get(PasswordType.PIN);
		assertEquals(PasswordHistory.MAX_ENTRIES, entries.size());
		assertEquals(List.of("100008", "100007", "100006", "100005", "100004"), entries);
	}

	/** Entering a stored password again moves it back to the top without duplicating it. */
	@Test
	public void testRememberMovesKnownValueToTheTop() {
		PasswordHistory.remember(PasswordType.PIN, "111111");
		PasswordHistory.remember(PasswordType.PIN, "222222");
		PasswordHistory.remember(PasswordType.PIN, "111111");

		assertEquals(List.of("111111", "222222"), PasswordHistory.get(PasswordType.PIN));
	}

	/** Each type has its own list, which switching the type in the panel shows. */
	@Test
	public void testTypesAreKeptApart() {
		PasswordHistory.remember(PasswordType.PIN, "123456");
		PasswordHistory.remember(PasswordType.CAN, "500540");
		PasswordHistory.remember(PasswordType.PUK, "9876543210");

		assertEquals(List.of("123456"), PasswordHistory.get(PasswordType.PIN));
		assertEquals(List.of("500540"), PasswordHistory.get(PasswordType.CAN));
		assertEquals(List.of("9876543210"), PasswordHistory.get(PasswordType.PUK));
		assertEquals("500540", PasswordHistory.getMostRecent(PasswordType.CAN));
	}

	/** Without a specific type all values are offered, PIN first and without duplicates. */
	@Test
	public void testUnknownTypeOffersEverything() {
		PasswordHistory.remember(PasswordType.PIN, "123456");
		PasswordHistory.remember(PasswordType.CAN, "500540");
		PasswordHistory.remember(PasswordType.CAN, "123456"); // same value as the PIN
		PasswordHistory.remember(PasswordType.PUK, "9876543210");

		assertEquals(List.of("123456", "500540", "9876543210"), PasswordHistory.get(PasswordType.UNKNOWN));
		assertEquals(PasswordHistory.get(PasswordType.UNKNOWN), PasswordHistory.getAll());
	}

	/** An empty history offers nothing and has no value for the automatic mechanisms. */
	@Test
	public void testEmptyHistory() {
		assertTrue(PasswordHistory.get(PasswordType.PIN).isEmpty());
		assertTrue(PasswordHistory.getAll().isEmpty());
		assertNull(PasswordHistory.getMostRecent(PasswordType.PIN));
	}

	/** Values that cannot be a password are ignored. */
	@Test
	public void testInvalidValuesAreIgnored() {
		PasswordHistory.remember(PasswordType.PIN, null);
		PasswordHistory.remember(PasswordType.PIN, "   ");
		PasswordHistory.remember(PasswordType.PIN, "12ab56");
		PasswordHistory.remember(PasswordType.UNKNOWN, "123456");

		assertTrue(PasswordHistory.get(PasswordType.PIN).isEmpty());
	}

	/** Replacing a list keeps its order, drops duplicates and respects the limit. */
	@Test
	public void testReplace() {
		PasswordHistory.replace(PasswordType.PIN,
				List.of("111111", "222222", "111111", "333333", "444444", "555555", "666666"));

		assertEquals(List.of("111111", "222222", "333333", "444444", "555555"),
				PasswordHistory.get(PasswordType.PIN));
	}

	/** A single value can be removed again, e.g. when the reader's list is edited. */
	@Test
	public void testRemove() {
		PasswordHistory.remember(PasswordType.PIN, "111111");
		PasswordHistory.remember(PasswordType.PIN, "222222");

		PasswordHistory.remove(PasswordType.PIN, "222222");

		assertEquals(List.of("111111"), PasswordHistory.get(PasswordType.PIN));
	}
}
