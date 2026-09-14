package de.persosim.simulator.checkers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import de.persosim.simulator.checkers.FieldCheckResult.State;
import de.persosim.simulator.test.PersoSimTestCase;

/**
 * Tests the character-set validation of the eID text fields: {@link Din91379CharacterSet} (the permitted characters
 * of DIN 91379 in the restriction of the XhD schema of BSI TR-03123 part 3) and the {@link Din91379Checker} built
 * on it, which warns about everything else.
 */
public class Din91379CheckerTest extends PersoSimTestCase {

	/** A character only datatype B permits: the name datatypes carry no digits. */
	private static final String DIGIT = "1";
	/** A character the norm does not contain at all, like those in {@code ProfileSP01}. */
	private static final String GREEK_OMEGA = "Ω";
	/** Part of DIN 91379 datatype C, but not of the datatypes the XhD schema admits. It is also invisible. */
	private static final String NO_BREAK_SPACE = "\u00A0";
	/** A base character with a combining mark, i.e. an entry of more than one code point. */
	private static final String A_WITH_DOUBLE_ACUTE = "A̋";
	/**
	 * One of the three characters the XhD schema of TR-03123 part 3 excludes from the datatypes A and B:
	 * a permitted base character (U+0113, which itself is in both sets) carrying U+030D. They are what
	 * {@code ProfileSP02} is made of.
	 */
	private static final String E_MACRON_WITH_VERTICAL_LINE = "\u0113\u030D";

	/** The sets as they are generated from the schema: A is contained in B, both complete. */
	@Test
	public void testTheCharacterSetsAreReadFromTheResources() {
		List<String> permittedA = Din91379CharacterSet.A.getEntries();
		List<String> permittedB = Din91379CharacterSet.B.getEntries();

		assertEquals("datatype A does not hold the expected number of entries", 664, permittedA.size());
		assertEquals("datatype B does not hold the expected number of entries", 724, permittedB.size());
		assertTrue("datatype A has to be contained in datatype B", permittedB.containsAll(permittedA));
		// The space is the first entry, read from its code points. The character column may lose it.
		assertEquals(" ", permittedA.get(0));
		assertTrue("the multi-code-point entries are missing", permittedA.contains(A_WITH_DOUBLE_ACUTE));
	}

	/** A value is split into entries with a longest match, so a combining mark stays with its base. */
	@Test
	public void testAValueIsTokenisedLongestMatchFirst() {
		assertEquals(List.of(A_WITH_DOUBLE_ACUTE, "B"), Din91379CharacterSet.A.tokenise(A_WITH_DOUBLE_ACUTE + "B"));
		assertEquals(List.of("A", "B"), Din91379CharacterSet.A.tokenise("AB"));
		assertEquals(List.of(), Din91379CharacterSet.A.tokenise(""));
		assertNull("a not permitted character has to end the tokenisation", Din91379CharacterSet.A.tokenise(GREEK_OMEGA));
	}

	/** A permitted value produces no finding at all, and neither does an empty field. */
	@Test
	public void testPermittedValuesPass() {
		Din91379Checker checker = new Din91379Checker(Din91379CharacterSet.B);

		assertEquals(State.OK, checker.check("MÜLLER-STRASSE 17").getState());
		assertEquals(State.OK, checker.check(A_WITH_DOUBLE_ACUTE).getState());
		assertEquals(State.OK, checker.check("").getState());
		assertEquals(State.OK, checker.check(null).getState());
	}

	/** A character outside the norm is a warning naming the datatype and the character with its code point. */
	@Test
	public void testANotPermittedCharacterIsAWarningNamingIt() {
		FieldCheckResult result = new Din91379Checker(Din91379CharacterSet.B).check("K" + GREEK_OMEGA + "LN");

		assertEquals(State.WARNING, result.getState());
		assertTrue("the datatype is not named: " + result.getReason(), result.getReason().contains("type B"));
		assertTrue("the character is not named: " + result.getReason(), result.getReason().contains(GREEK_OMEGA));
		assertTrue("the code point is not named: " + result.getReason(), result.getReason().contains("U+03A9"));
	}

	/** Each datatype judges by its own set: the name data groups do not permit what an address does. */
	@Test
	public void testTheDatatypeDecides() {
		assertEquals("a digit is not permitted in a name", State.WARNING,
				new Din91379Checker(Din91379CharacterSet.A).check("HAUS " + DIGIT).getState());
		assertEquals("a digit is permitted in an address", State.OK,
				new Din91379Checker(Din91379CharacterSet.B).check("HAUS " + DIGIT).getState());
	}

	/** Several findings are listed, the rest is counted, so the message below the field stays readable. */
	@Test
	public void testSeveralFindingsAreListedAndCounted() {
		String value = "ΩЙאกあ";

		String reason = new Din91379Checker(Din91379CharacterSet.B).check(value).getReason();

		assertTrue("not the first findings: " + reason, reason.contains("U+03A9") && reason.contains("U+0419"));
		assertTrue("the remaining findings are not counted: " + reason, reason.contains("and 2 more"));
		assertFalse("a finding beyond the listed ones is named: " + reason, reason.contains("U+3042"));
	}

	/** An invisible character is reported by its code point only, so the message cannot be garbled. */
	@Test
	public void testAnInvisibleCharacterIsReportedByItsCodePoint() {
		FieldCheckResult result = new Din91379Checker(Din91379CharacterSet.B).check("KÖLN" + NO_BREAK_SPACE);

		assertEquals(State.WARNING, result.getState());
		assertTrue("the code point is not named: " + result.getReason(), result.getReason().contains("U+00A0"));
		assertFalse("the invisible character was put into the message: " + result.getReason(),
				result.getReason().contains("' '"));
	}

	/**
	 * A character made of a permitted base and a combining mark is judged and reported as one
	 * character. The base alone is permitted (U+0113 is in both sets), so a longest match over the permitted
	 * entries consumes it and leaves the bare mark behind. Reporting that mark would show a combining mark without
	 * its letter, and two such characters sharing the same mark would collapse into a single entry. The three
	 * excluded characters of TR-03123 have this form.
	 */
	@Test
	public void testABaseWithACombiningMarkIsOneCharacter() {
		String threeExcluded = E_MACRON_WITH_VERTICAL_LINE + "\u014D\u030D\u1E17";

		List<String> notPermitted = Din91379CharacterSet.A.getNotPermitted(threeExcluded);

		assertEquals("the three excluded characters are not reported as three: " + notPermitted,
				List.of(E_MACRON_WITH_VERTICAL_LINE, "\u014D\u030D", "\u1E17"), notPermitted);
		assertTrue("the base alone must be permitted",
				Din91379CharacterSet.A.getNotPermitted("\u0113\u014D").isEmpty());

		String reason = new Din91379Checker(Din91379CharacterSet.A).check(threeExcluded).getReason();
		assertTrue("the character is not shown with its letter: " + reason,
				reason.contains("'" + E_MACRON_WITH_VERTICAL_LINE + "'"));
		assertTrue("both code points of the character are not named: " + reason,
				reason.contains("U+0113 U+030D"));
	}

	/** The same holds where the base itself is not permitted: the mark stays with it. */
	@Test
	public void testANotPermittedBaseKeepsItsCombiningMark() {
		List<String> notPermitted = Din91379CharacterSet.A.getNotPermitted(GREEK_OMEGA + "\u030D");

		assertEquals("the mark was separated from its base: " + notPermitted,
				List.of(GREEK_OMEGA + "\u030D"), notPermitted);
	}

	/** The state is configurable, in case a field must not carry such a value at all. */
	@Test
	public void testTheStateCanBeRaisedToAnError() {
		assertEquals(State.ERROR,
				new Din91379Checker(Din91379CharacterSet.B, State.ERROR).check(GREEK_OMEGA).getState());
	}

	/** The character set is the last check of a chain, so a more concrete finding is reported first. */
	@Test
	public void testTheCharacterSetIsCheckedLast() {
		ValueChecker chain = new AndChecker(new UpperCaseChecker(), new Din91379Checker(Din91379CharacterSet.B));

		FieldCheckResult result = chain.check("k" + GREEK_OMEGA + "ln");

		assertEquals("Only uppercase letters are allowed", result.getReason());
	}
}
