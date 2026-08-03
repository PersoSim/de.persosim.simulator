package de.persosim.simulator.preferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

import de.persosim.simulator.checkers.PasswordChecker.PasswordType;

/**
 * The single place PIN, CAN and PUK values entered by the user are stored: the last {@value #MAX_ENTRIES} of each
 * type, most recent first and without duplicates. Everything that offers, pre-fills or automatically uses such a
 * password reads it from here, and everything that saves one writes it here. There is no second preference node for
 * them.
 * <p>
 * Values are held in the preferences (via {@link PersoSimPreferenceManager}) and therefore survive a restart.
 * Automatic mechanisms always take the first entry of the relevant type, i.e. the one entered last.
 */
public final class PasswordHistory {

	/** Number of passwords kept per type. */
	public static final int MAX_ENTRIES = 5;

	/** Preference key prefix, to which the password type's name is appended. */
	private static final String KEY_PREFIX = "PASSWORD_HISTORY_";
	/** Separator between the stored values. Passwords are digits only, so it cannot occur in them. */
	private static final String SEPARATOR = ";";

	/** The types actually stored, in the order used when all of them are asked for. */
	private static final PasswordType[] STORED_TYPES = { PasswordType.PIN, PasswordType.CAN, PasswordType.PUK };

	private PasswordHistory() {
		// static use only
	}

	/**
	 * @param type the password type asked for, or {@link PasswordType#UNKNOWN} for the entries of all
	 *             types
	 * @return the stored passwords, most recent first, or empty when there are none
	 */
	public static List<String> get(PasswordType type) {
		if (type == null || type == PasswordType.UNKNOWN) {
			return getAll();
		}
		return read(type);
	}

	/**
	 * @return the stored passwords of all types, most recent first within each type, PIN first and
	 *         without duplicates
	 */
	public static List<String> getAll() {
		List<String> all = new ArrayList<>();
		for (PasswordType type : STORED_TYPES) {
			all.addAll(read(type));
		}
		return new ArrayList<>(new LinkedHashSet<>(all));
	}

	/**
	 * @param type the password type
	 * @return the value an automatic mechanism uses for this type (the one entered last), or {@code null} if
	 *         nothing is stored
	 */
	public static String getMostRecent(PasswordType type) {
		List<String> entries = get(type);
		return entries.isEmpty() ? null : entries.get(0);
	}

	/**
	 * Stores a password as the most recent one of its type, dropping the oldest entry when the limit
	 * is reached. Blank values, non-digits and an unknown type are ignored.
	 *
	 * @param type     the password type the value was entered for
	 * @param password the entered value
	 */
	public static void remember(PasswordType type, String password) {
		if (type == null || type == PasswordType.UNKNOWN || !isStorable(password)) {
			return;
		}
		String value = password.trim();
		List<String> entries = new ArrayList<>(read(type));
		entries.remove(value); // re-entered: move it back to the top, do not store it twice
		entries.add(0, value);
		write(type, entries);
	}

	/**
	 * Replaces everything stored for a type, keeping the given order and at most {@value #MAX_ENTRIES} entries.
	 * Used where the whole list is edited at once.
	 *
	 * @param type   the password type
	 * @param values the values to keep, most recent first
	 */
	public static void replace(PasswordType type, List<String> values) {
		if (type == null || type == PasswordType.UNKNOWN) {
			return;
		}
		List<String> entries = new ArrayList<>();
		if (values != null) {
			for (String value : values) {
				if (isStorable(value) && !entries.contains(value.trim())) {
					entries.add(value.trim());
				}
			}
		}
		write(type, entries);
	}

	/**
	 * Removes a value from a type's entries.
	 *
	 * @param type  the password type
	 * @param value the value to remove
	 */
	public static void remove(PasswordType type, String value) {
		if (type == null || type == PasswordType.UNKNOWN || value == null) {
			return;
		}
		List<String> entries = new ArrayList<>(read(type));
		if (entries.remove(value.trim())) {
			write(type, entries);
		}
	}

	/** @return whether the value can be stored: not blank and digits only */
	private static boolean isStorable(String value) {
		if (value == null) {
			return false;
		}
		String candidate = value.trim();
		return !candidate.isEmpty() && candidate.chars().allMatch(Character::isDigit);
	}

	/** @return the stored entries of exactly this type, most recent first */
	private static List<String> read(PasswordType type) {
		String stored = PersoSimPreferenceManager.getPreference(keyFor(type));
		if (stored == null || stored.isBlank()) {
			return List.of();
		}
		List<String> entries = new ArrayList<>();
		for (String entry : Arrays.asList(stored.split(SEPARATOR))) {
			String value = entry.trim();
			if (!value.isEmpty() && !entries.contains(value)) {
				entries.add(value);
			}
		}
		return entries;
	}

	/** Writes the entries of a type, cut to {@value #MAX_ENTRIES}. */
	private static void write(PasswordType type, List<String> entries) {
		List<String> kept = entries.size() > MAX_ENTRIES ? entries.subList(0, MAX_ENTRIES) : entries;
		PersoSimPreferenceManager.storePreference(keyFor(type), String.join(SEPARATOR, kept));
	}

	private static String keyFor(PasswordType type) {
		return KEY_PREFIX + type.name();
	}
}
