package de.persosim.simulator.checkers;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;

/**
 * The characters a document may carry: the datatypes of DIN 91379 in the restriction the XhD schema of BSI TR-03123
 * part 3 uses. Only two of them are referenced there: {@code datatypeARestricted} for the name data groups DG4,
 * DG5, DG13 and {@code datatypeBRestricted} for the remaining text ones DG6, DG7, DG9, DG17. These two are the sets
 * known here. {@link #A} is a subset of {@link #B}.
 * <p>
 * An entry is not necessarily a single character: the norm lists base characters together with their combining
 * marks (e.g. {@code A} + U+030B), so a value is matched entry by entry with a longest-match rule, not code point
 * by code point (see {@link #tokenise(String)}).
 * <p>
 * The sets are read once per constant from the resource next to this class, which contains the code points of every
 * entry and names the schema file it was generated from.
 */
public enum Din91379CharacterSet {

	/** Datatype A: the letters, digits and few punctuation characters a name may consist of. */
	A("din91379-a.txt", "A"),
	/** Datatype B: datatype A plus the remaining printable characters, for addresses and free text. */
	B("din91379-b.txt", "B");

	/** The resource holding the set: {@code <code points>\t<entry>} per line, {@code #} comments. */
	private final String resource;
	/** The datatype's name as the norm and the schema use it, for a message naming what was checked. */
	private final String datatypeName;

	/** The entries in the order of the resource, i.e. ascending by code points. Loaded lazily. */
	private List<String> entries;
	/** Length of the longest entry, i.e. how far ahead {@link #tokenise(String)} has to look. */
	private int maxEntryLength;

	Din91379CharacterSet(String resource, String datatypeName) {
		this.resource = resource;
		this.datatypeName = datatypeName;
	}

	/** @return the datatype's name in DIN 91379 / the XhD schema ({@code "A"} or {@code "B"}) */
	public String getDatatypeName() {
		return datatypeName;
	}

	/**
	 * @return every permitted entry, ascending by code points. An entry may consist of a base character
	 *         and combining marks
	 */
	public List<String> getEntries() {
		load();
		return entries;
	}

	/**
	 * @param entry a single character or a base character with its combining marks
	 * @return whether the entry is permitted by this datatype; {@code true} for every entry while the set is
	 *         {@link #isAvailable() unavailable}, since nothing can be objected to then
	 */
	public boolean contains(String entry) {
		load();
		return entries.isEmpty() || entries.contains(entry);
	}

	/**
	 * @return whether the set could be read. A missing resource is logged once and leaves the validation without
	 *         findings, so neither every character is flagged nor the caller fails
	 */
	public boolean isAvailable() {
		load();
		return !entries.isEmpty();
	}

	/**
	 * Splits a value into the permitted entries it consists of, preferring the longest match at each
	 * position, so a base character with combining marks is recognised as the one entry it is.
	 *
	 * @param value the value to split, {@code null} treated as empty
	 * @return the entries the value consists of, or {@code null} if it holds anything not permitted
	 */
	public List<String> tokenise(String value) {
		load();
		if (entries.isEmpty()) {
			return null; // the set is unavailable: what the value consists of cannot be told
		}
		List<String> tokens = new ArrayList<>();
		int position = 0;
		while (value != null && position < value.length()) {
			String match = longestEntryAt(value, position);
			if (match == null) {
				return null;
			}
			tokens.add(match);
			position += match.length();
		}
		return tokens;
	}

	/**
	 * Collects what this datatype does not permit. A position that matches no entry contributes the code
	 * point found there. The scan then continues behind it, so every offending place is reported and not
	 * only the first one.
	 *
	 * @param value the value to check, {@code null} treated as empty
	 * @return the not permitted characters in the order they appear, without repetition
	 */
	/**
	 * @param value the text
	 * @param from  where to look
	 * @return the position behind the combining marks that follow {@code from}, or {@code from} itself where
	 *         none does. A base character and its marks form one character, which is how DIN 91379 lists
	 *         them (K with combining macron, e with macron and vertical line, …) and how they have to be
	 *         judged and reported.
	 */
	private static int endOfCombiningMarks(String value, int from) {
		int position = from;
		while (position < value.length()) {
			int codePoint = value.codePointAt(position);
			int type = Character.getType(codePoint);
			if (type != Character.NON_SPACING_MARK && type != Character.COMBINING_SPACING_MARK
					&& type != Character.ENCLOSING_MARK) {
				return position;
			}
			position += Character.charCount(codePoint);
		}
		return position;
	}

	public List<String> getNotPermitted(String value) {
		load();
		if (entries.isEmpty()) {
			return new ArrayList<>(); // the set is unavailable: report nothing, not everything
		}
		Set<String> notPermitted = new LinkedHashSet<>();
		int position = 0;
		while (value != null && position < value.length()) {
			String match = longestEntryAt(value, position);
			int start = position;
			if (match != null) {
				position += match.length();
				if (endOfCombiningMarks(value, position) == position) {
					continue; // a permitted character, and nothing is added to it
				}
				// A permitted character carrying a combining mark is a character of its own, and it is not in the
				// set. Otherwise the longest match above would have taken the whole of it. The finding is that
				// character, not the bare mark: TR-03123 excludes 'e with macron and vertical line', and a mark
				// without its letter means nothing to a reader.
			} else {
				position += Character.charCount(value.codePointAt(position));
			}
			position = endOfCombiningMarks(value, position);
			notPermitted.add(value.substring(start, position));
		}
		return new ArrayList<>(notPermitted);
	}

	/** @return the longest permitted entry starting at {@code position}, or {@code null} if there is none */
	private String longestEntryAt(String value, int position) {
		int maxLength = Math.min(maxEntryLength, value.length() - position);
		for (int length = maxLength; length > 0; length--) {
			String candidate = value.substring(position, position + length);
			if (entries.contains(candidate)) {
				return candidate;
			}
		}
		return null;
	}

	/** Reads the resource on first use. A missing or unreadable set is a broken bundle, not a bad value. */
	private synchronized void load() {
		if (entries != null) {
			return;
		}
		List<String> read = new ArrayList<>();
		int longest = 1;
		try (InputStream in = Din91379CharacterSet.class.getResourceAsStream(resource)) {
			if (in == null) {
				throw new IOException(resource + " is missing next to " + Din91379CharacterSet.class.getName());
			}
			try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
				String line;
				while ((line = reader.readLine()) != null) {
					if (line.isBlank() || line.startsWith("#")) {
						continue;
					}
					// The code points are the authoritative column: they survive an editor trimming the
					// trailing blank of the space entry, the character column is there to be read by a human.
					String entry = fromCodePoints(line.substring(0, indexOfSeparator(line)));
					read.add(entry);
					longest = Math.max(longest, entry.length());
				}
			}
		} catch (IOException e) {
			// A missing or unreadable resource must not take the field validation (and with it the panel) down: the
			// set stays empty, which means "cannot judge", so there are no findings. The test asserting the sets'
			// sizes catches a broken bundle.
			BasicLogger.logException("cannot read the character set of DIN 91379 datatype " + datatypeName
					+ ", so characters are not validated", e, LogLevel.ERROR);
			read = new ArrayList<>();
		}
		maxEntryLength = longest;
		entries = Collections.unmodifiableList(read);
	}

	/** @return the index of the column separator, or the line's length if it has only one column */
	private static int indexOfSeparator(String line) {
		int separator = line.indexOf('\t');
		return separator < 0 ? line.length() : separator;
	}

	/**
	 * @param codePoints the first column of a line, e.g. {@code "U+0041 030B"}: hexadecimal code points
	 *                   separated by blanks, the first one with the {@code U+} prefix
	 * @return the entry those code points form
	 */
	private static String fromCodePoints(String codePoints) {
		StringBuilder entry = new StringBuilder();
		for (String codePoint : codePoints.trim().split(" +")) {
			entry.appendCodePoint(Integer.parseInt(codePoint.replace("U+", "").trim(), 16));
		}
		return entry.toString();
	}
}
