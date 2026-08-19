package de.persosim.simulator.log;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.preferences.PersoSimPreferenceManager;
import de.persosim.simulator.preferences.PreferenceConstants;
import de.persosim.simulator.test.InMemoryPreferenceAccessor;
import de.persosim.simulator.test.PersoSimTestCase;

/**
 * Checks that the two listeners do not get in each other's way: the log window keeps receiving
 * everything its configured log levels allow ({@link LinkedListLogListener}, levels from the
 * preferences that the "Configure visible Log Levels" dialog writes), while the console only gets the
 * problems ({@link ConsoleErrorLogger}). One {@code BasicLogger.log} call feeds both.
 */
public class LogRoutingTest extends PersoSimTestCase {

	private static final LogTag TAG = new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID);
	/** All levels, in the order of {@link LogLevel}: FATAL, ERROR, WARN, INFO, DEBUG, TRACE. */
	private static final LogLevel[] ALL_LEVELS = LogLevel.values();

	private LinkedListLogListener logWindow;
	private ByteArrayOutputStream console;
	private PrintStream originalErr;

	@Before
	public void setUp() {
		InMemoryPreferenceAccessor.install();
		// No level restriction to begin with, as the application starts.
		setVisibleLevels((LogLevel[]) null);
		logWindow = new LinkedListLogListener(100);
		BasicLogger.addLogListener(logWindow);
		ConsoleErrorLogger.install();
		console = new ByteArrayOutputStream();
		originalErr = System.err;
		System.setErr(new PrintStream(console, true, StandardCharsets.UTF_8));
	}

	@After
	public void tearDown() {
		System.setErr(originalErr);
		ConsoleErrorLogger.uninstall();
		BasicLogger.removeLogListener(logWindow);
		setVisibleLevels((LogLevel[]) null);
	}

	/** Without a level restriction the window gets every message and the console only the problems. */
	@Test
	public void testTheWindowGetsEverythingAndTheConsoleOnlyTheProblems() {
		logOnePerLevel();

		assertEquals("the log window lost messages", ALL_LEVELS.length, logWindow.getNumberOfCachedEntries());
		assertEquals("the console shows the wrong number of problems", 3, consoleLines().size());
		assertTrue(consoleLines().toString(), consoleLines().get(0).contains("[FATAL]"));
	}

	/** With levels configured the window follows them, while the console keeps reporting the problems. */
	@Test
	public void testTheWindowFollowsTheConfiguredLevels() {
		setVisibleLevels(LogLevel.INFO, LogLevel.DEBUG);

		logOnePerLevel();

		assertEquals("the window does not follow the configured levels", 2, logWindow.getNumberOfCachedEntries());
		assertEquals("the first kept entry is not the INFO one", LogLevel.INFO, logWindow.getEntry(0).getLogLevel());
		assertEquals("the console must not be restricted by the window's levels", 3, consoleLines().size());
	}

	/** A level the window hides is still reported on the console. This is the purpose of the console output. */
	@Test
	public void testAProblemReachesTheConsoleEvenWhenTheWindowHidesIt() {
		setVisibleLevels(LogLevel.TRACE);

		BasicLogger.log("port is occupied", LogLevel.ERROR, TAG);

		assertEquals("the window shows a level it was not configured for", 0,
				logWindow.getNumberOfCachedEntries());
		assertEquals(1, consoleLines().size());
		assertTrue(consoleLines().get(0), consoleLines().get(0).contains("[ERROR] port is occupied"));
	}

	private void logOnePerLevel() {
		for (LogLevel level : ALL_LEVELS) {
			BasicLogger.log("message at " + level.name(), level, TAG);
		}
	}

	/**
	 * Writes the log levels the window shows, as the "Configure visible Log Levels" dialog does.
	 *
	 * @param levels the visible levels, or {@code null} for "no restriction"
	 */
	private void setVisibleLevels(LogLevel... levels) {
		StringBuilder value = new StringBuilder();
		if (levels != null) {
			for (LogLevel level : levels) {
				if (value.length() > 0) {
					value.append(PreferenceConstants.PREF_DELIMITER);
				}
				value.append(level.name());
			}
		}
		PersoSimPreferenceManager.storePreference(PreferenceConstants.PREF_LOG_LEVELS,
				levels == null ? null : value.toString(), false);
		if (logWindow != null) {
			// The filter is built once and cached. This is what the application does after the dialog.
			logWindow.setRefreshState(true);
			logWindow.updateConfig();
		}
	}

	private List<String> consoleLines() {
		List<String> lines = new ArrayList<>();
		for (String line : console.toString(StandardCharsets.UTF_8).split("\\R")) {
			if (!line.isBlank()) {
				lines.add(line);
			}
		}
		return lines;
	}
}
