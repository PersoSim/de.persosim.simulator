package de.persosim.simulator.log;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.junit.After;
import org.junit.Test;

import de.persosim.simulator.log.StartupProblemCollector.Problem;

/**
 * Tests what the application reports at the end of its startup: every WARN/ERROR/FATAL of that phase, in one dialog, at
 * the worst level that occurred. Runs without a display: the collecting and the wording are tested here, the dialog
 * only shows them.
 */
public class StartupProblemCollectorTest {

	@After
	public void tearDown() {
		// Never leave a listener behind: BasicLogger is process-wide.
		StartupProblemCollector.uninstall();
	}

	/** Problems are kept, in the order they were logged. The chatty levels are not. */
	@Test
	public void testOnlyProblemsAreCollectedAndInOrder() {
		StartupProblemCollector.install();

		BasicLogger.log("port 9876 is occupied", LogLevel.ERROR);
		BasicLogger.log("processing APDU", LogLevel.TRACE);
		BasicLogger.log("no preference accessor", LogLevel.WARN);
		BasicLogger.log("profile loaded", LogLevel.INFO);

		List<Problem> problems = StartupProblemCollector.uninstall();
		assertEquals(2, problems.size());
		assertEquals("port 9876 is occupied", problems.get(0).message());
		assertEquals(LogLevel.ERROR, problems.get(0).level());
		assertEquals("no preference accessor", problems.get(1).message());
		assertEquals(LogLevel.WARN, problems.get(1).level());
	}

	/**
	 * The same message logged again is counted, not repeated: one occupied SOAP port is reported once per
	 * remote-control handler.
	 */
	@Test
	public void testARepeatedMessageIsCountedOnce() {
		StartupProblemCollector.install();

		for (int i = 0; i < 5; i++) {
			BasicLogger.log("socket for SOAP is in use", LogLevel.ERROR);
		}

		List<Problem> problems = StartupProblemCollector.uninstall();
		assertEquals(1, problems.size());
		assertEquals(5, problems.get(0).occurrences());
		assertEquals("socket for SOAP is in use (5x)", problems.get(0).describe());
	}

	/**
	 * The level of the report is the worst that occurred - {@link LogLevel} is declared worst-first, so this
	 * is the one comparison that is easy to get backwards.
	 */
	@Test
	public void testTheWorstLevelWins() {
		assertEquals(LogLevel.ERROR, StartupProblemCollector.worstLevel(
				List.of(new Problem(LogLevel.WARN, "a", 1), new Problem(LogLevel.ERROR, "b", 1))));
		assertEquals(LogLevel.FATAL, StartupProblemCollector.worstLevel(
				List.of(new Problem(LogLevel.ERROR, "a", 1), new Problem(LogLevel.FATAL, "b", 1))));
		assertEquals("only warnings stay a warning", LogLevel.WARN,
				StartupProblemCollector.worstLevel(List.of(new Problem(LogLevel.WARN, "a", 1))));
		assertNull("nothing to report has no level", StartupProblemCollector.worstLevel(List.of()));
	}

	/** A clean startup reports nothing at all. */
	@Test
	public void testACleanStartupHasNothingToReport() {
		StartupProblemCollector.install();

		BasicLogger.log("everything fine", LogLevel.INFO);

		List<Problem> problems = StartupProblemCollector.uninstall();
		assertTrue(problems.isEmpty());
		assertEquals("", StartupProblemCollector.describe(problems));
	}

	/**
	 * One bulleted entry per problem (the messages are full sentences and would otherwise run together), and beyond the
	 * cap one entry counting the rest, so the dialog stays short.
	 */
	@Test
	public void testTheReportIsABulletedListAndCountsTheRest() {
		StartupProblemCollector.install();
		int surplus = 3;
		for (int i = 0; i < StartupProblemCollector.MAX_REPORTED + surplus; i++) {
			BasicLogger.log("problem " + i, LogLevel.WARN);
		}

		String report = StartupProblemCollector.describe(StartupProblemCollector.uninstall());
		// A blank line separates the entries, so there are two line breaks per entry.
		String[] entries = report.split("\n\n");
		assertEquals(StartupProblemCollector.MAX_REPORTED + 1, entries.length);
		for (String entry : entries) {
			assertTrue("every entry starts with a bullet: " + entry,
					entry.startsWith(StartupProblemCollector.BULLET));
		}
		assertEquals(StartupProblemCollector.BULLET + "problem 0", entries[0]);
		assertTrue(entries[entries.length - 1], entries[entries.length - 1].contains(surplus + " more"));
	}

	/**
	 * A message logged over several lines becomes one continuous paragraph: its own breaks made the
	 * dialog wrap every one of them separately, which read like a ragged column. Breaking the text belongs to
	 * the dialog, which knows how wide it is.
	 */
	@Test
	public void testAMultiLineMessageBecomesOneParagraph() {
		StartupProblemCollector.install();

		BasicLogger.log("port 8890 is in use\nanother instance is running\n  close it first", LogLevel.ERROR);
		BasicLogger.log("no trust anchor", LogLevel.WARN);

		String report = StartupProblemCollector.describe(StartupProblemCollector.uninstall());
		String[] entries = report.split("\n\n");
		assertEquals("the multi-line message is one entry, not two", 2, entries.length);
		assertEquals(StartupProblemCollector.BULLET
				+ "port 8890 is in use another instance is running close it first", entries[0]);
		assertEquals("no line break is left inside an entry", -1, entries[0].indexOf('\n'));
		assertEquals(StartupProblemCollector.BULLET + "no trust anchor", entries[1]);
	}

	/** Collecting twice installs one collector, and uninstalling twice is harmless. */
	@Test
	public void testInstallingAndUninstallingIsIdempotent() {
		StartupProblemCollector.install();
		StartupProblemCollector.install();

		BasicLogger.log("once is enough", LogLevel.WARN);

		assertEquals(1, StartupProblemCollector.uninstall().size());
		assertEquals(List.of(), StartupProblemCollector.uninstall());
		assertEquals("nothing is collected without a collector", List.of(),
				StartupProblemCollector.current());
	}
}
