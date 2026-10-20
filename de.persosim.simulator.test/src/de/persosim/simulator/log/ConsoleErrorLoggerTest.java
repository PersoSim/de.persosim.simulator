package de.persosim.simulator.log;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.Message;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests the console output of problems. {@link BasicLogger} writes to the console only while no listener is
 * registered at all, and the application registers the one feeding the log window right at startup, so without this
 * listener a failure during startup would not appear on the console. The listener reports it there, filtered by
 * level.
 */
public class ConsoleErrorLoggerTest {

	private ConsoleErrorLogger logger;
	private ByteArrayOutputStream console;
	private PrintStream originalErr;

	@Before
	public void setUp() {
		logger = new ConsoleErrorLogger();
		console = new ByteArrayOutputStream();
		originalErr = System.err;
		System.setErr(new PrintStream(console, true, StandardCharsets.UTF_8));
	}

	@After
	public void tearDown() {
		System.setErr(originalErr);
	}

	/** A problem is printed, with its level in front of it. */
	@Test
	public void testProblemsArePrinted() {
		logger.log(message("port is occupied", LogLevel.ERROR));
		logger.log(message("no accessor available", LogLevel.WARN));
		logger.log(message("everything is lost", LogLevel.FATAL));

		String printed = printed();
		assertTrue(printed, printed.contains("[ERROR] port is occupied"));
		assertTrue(printed, printed.contains("[WARN] no accessor available"));
		assertTrue(printed, printed.contains("[FATAL] everything is lost"));
	}

	/** Everything below stays out: the simulator logs an enormous amount at DEBUG and TRACE. */
	@Test
	public void testTheChattyLevelsAreLeftOut() {
		logger.log(message("processing APDU", LogLevel.TRACE));
		logger.log(message("selected file", LogLevel.DEBUG));
		logger.log(message("profile loaded", LogLevel.INFO));

		assertTrue("nothing should have been printed: " + printed(), printed().isEmpty());
	}

	/** A message without a level (or none at all) is not printed and must not fail. */
	@Test
	public void testAMessageWithoutALevelIsIgnored() {
		logger.log(new Message("no level at all"));
		logger.log(null);

		assertTrue(printed(), printed().isEmpty());
	}

	/** Registering is idempotent, so every early bundle may call it, and uninstall leaves nothing behind. */
	@Test
	public void testInstallIsIdempotent() {
		try {
			ConsoleErrorLogger.install();
			ConsoleErrorLogger.install();

			BasicLogger.log("occupied", LogLevel.ERROR);

			String printed = printed();
			assertTrue(printed, printed.contains("occupied"));
			assertEquals("printed twice: " + printed, printed.lastIndexOf("occupied"), printed.indexOf("occupied"));
		} finally {
			ConsoleErrorLogger.uninstall();
		}
	}

	/** @return a message as {@link BasicLogger} builds it, with the level as a tag */
	private static Message message(String content, LogLevel level) {
		Message message = new Message(content);
		message.addLogTag(new LogTag(BasicLogger.LOG_LEVEL_TAG_ID, level.name()));
		return message;
	}

	private String printed() {
		return console.toString(StandardCharsets.UTF_8).trim();
	}
}
