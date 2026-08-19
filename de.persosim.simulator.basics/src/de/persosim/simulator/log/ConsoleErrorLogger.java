package de.persosim.simulator.log;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.LogListener;
import org.globaltester.logging.Message;
import org.globaltester.logging.filter.LogFilter;
import org.globaltester.logging.filter.TagFilter;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

/**
 * Writes problems to the console: everything logged at {@link LogLevel#WARN} or worse goes to {@link System#err},
 * everything else is left to the other listeners.
 * <p>
 * {@link BasicLogger} falls back to the console only while no listener is registered. Once the application
 * registers the listener that feeds the log window, a failure during startup (an occupied port, for instance) would
 * be visible only inside that window, which is not open yet at that point. So the bundles that can fail early
 * install this listener. It filters by level, so the console does not fill up with the (very chatty) TRACE and
 * DEBUG messages.
 */
public class ConsoleErrorLogger implements LogListener {

	/** Levels the console shows; {@link LogLevel} is ordered by verbosity, these are the worst three. */
	private static final LogFilter FILTER = new TagFilter(BasicLogger.LOG_LEVEL_TAG_ID, LogLevel.FATAL.name(),
			LogLevel.ERROR.name(), LogLevel.WARN.name());

	/** The instance registered by {@link #install()}; {@code null} while none is. */
	private static ConsoleErrorLogger installed;

	/**
	 * Registers the listener with the {@link BasicLogger} unless that has already been done. Every bundle that may
	 * fail before the application's own listeners exist can call this. The first call wins.
	 */
	public static synchronized void install() {
		if (installed == null) {
			installed = new ConsoleErrorLogger();
			BasicLogger.addLogListener(installed);
		}
	}

	/** Removes the listener again (used by tests, while the application keeps it for its whole lifetime). */
	public static synchronized void uninstall() {
		if (installed != null) {
			BasicLogger.removeLogListener(installed);
			installed = null;
		}
	}

	@Override
	public void log(Message message) {
		if (message == null || !FILTER.matches(message)) {
			return;
		}
		System.err.println(level(message) + message.getMessageContent()); // NOSONAR: the console is the target here
	}

	/**
	 * @param message the message to describe
	 * @return the level in brackets, e.g. {@code "[ERROR] "}, or an empty prefix if the message carries none
	 */
	private static String level(Message message) {
		for (LogTag tag : message.getLogTags()) {
			if (BasicLogger.LOG_LEVEL_TAG_ID.equals(tag.getId()) && tag.getAdditionalData().length > 0) {
				return "[" + tag.getAdditionalData()[0] + "] ";
			}
		}
		return "";
	}
}
