package de.persosim.simulator.log;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.LogListener;
import org.globaltester.logging.Message;
import org.globaltester.logging.filter.LogFilter;
import org.globaltester.logging.filter.TagFilter;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

/**
 * Collects the problems of the startup phase, so the application can report them once when its window is up.
 * <p>
 * Everything logged at {@link LogLevel#WARN} or worse is kept, in logging order, until {@link #uninstall()}. A single
 * message could otherwise go unnoticed: before the window opens there is only the console ({@link ConsoleErrorLogger}),
 * and after it opens the message sits in the log window, which nobody has looked at yet. The application therefore asks
 * this collector at the end of its startup and shows one dialog with everything that went wrong, at the worst level
 * that occurred.
 * <p>
 * Installed by the same bundles that install {@link ConsoleErrorLogger}, i.e. as early as any of our code runs.
 */
public class StartupProblemCollector implements LogListener {

	/** Levels that count as a problem; {@link LogLevel} is ordered by verbosity, these are the worst three. */
	private static final LogFilter FILTER = new TagFilter(BasicLogger.LOG_LEVEL_TAG_ID, LogLevel.FATAL.name(),
			LogLevel.ERROR.name(), LogLevel.WARN.name());

	/** How many problems a report names before it only counts the rest. */
	public static final int MAX_REPORTED = 12;

	/**
	 * Prefix of every report entry. A bullet, so several messages are easy to distinguish, since a message may be a
	 * sentence with its own full stops.
	 */
	public static final String BULLET = "\u2022 ";

	/** Separator between two entries: a blank line, so the entries are easy to distinguish. */
	private static final String ENTRY_SEPARATOR = "\n\n";

	/** The instance registered by {@link #install()}; {@code null} while none is. */
	private static StartupProblemCollector installed;

	/**
	 * The problems, keyed by their text so a message logged again does not fill the report (one occupied port is
	 * reported once per remote-control handler). Insertion-ordered, so the report follows the order of events.
	 */
	private final Map<String, Problem> problems = new LinkedHashMap<>();

	/** When the last problem arrived, so the report can wait until the startup has gone quiet. */
	private volatile long lastProblemAt;

	/**
	 * One problem of the startup phase.
	 *
	 * @param level      the level it was logged at
	 * @param message    its text
	 * @param occurrences how often exactly this text was logged
	 */
	public record Problem(LogLevel level, String message, int occurrences) {

		/**
		 * @return the text as a report shows it: one continuous paragraph. A message may be logged
		 *         over several lines, and keeping those breaks made the dialog wrap each of them separately,
		 *         which read like a ragged column. The dialog breaks the paragraph by its width instead. The
		 *         count is appended where the message occurred more than once.
		 */
		public String describe() {
			String paragraph = message.replaceAll("\\s+", " ").trim();
			return occurrences > 1 ? paragraph + " (" + occurrences + "x)" : paragraph;
		}
	}

	/**
	 * Registers the collector with the {@link BasicLogger} unless that has already been done. The first call wins, so
	 * every bundle that starts early can call this.
	 */
	public static synchronized void install() {
		if (installed == null) {
			installed = new StartupProblemCollector();
			BasicLogger.addLogListener(installed);
		}
	}

	/**
	 * Removes the collector again and hands over what it collected. Called when the startup is over. From
	 * then on the log window holds everything.
	 *
	 * @return the problems of the startup phase, in the order they were logged
	 */
	public static synchronized List<Problem> uninstall() {
		if (installed == null) {
			return List.of();
		}
		BasicLogger.removeLogListener(installed);
		List<Problem> collected = installed.collected();
		installed = null;
		return collected;
	}

	/** @return what has been collected so far, without removing the collector */
	public static synchronized List<Problem> current() {
		return installed == null ? List.of() : installed.collected();
	}

	/**
	 * How long the startup has been quiet. The report waits for this because not all problems arrive before the window
	 * is up: a bundle that starts late (the socket adapter with its occupied port) logs its failure while the window is
	 * already being shown, and a report taken at that moment would be empty.
	 *
	 * @return the milliseconds since the last problem, or {@link Long#MAX_VALUE} if there was none (or no collector is
	 *         installed)
	 */
	public static synchronized long millisSinceLastProblem() {
		if (installed == null || installed.lastProblemAt == 0) {
			return Long.MAX_VALUE;
		}
		return System.currentTimeMillis() - installed.lastProblemAt;
	}

	/**
	 * @param problems the problems of the startup phase
	 * @return the worst level among them, or {@code null} if there are none
	 */
	public static LogLevel worstLevel(List<Problem> problems) {
		LogLevel worst = null;
		for (Problem problem : problems) {
			if (worst == null || isWorse(problem.level(), worst)) {
				worst = problem.level();
			}
		}
		return worst;
	}

	/**
	 * The problems as list entries: one paragraph per problem, in the order they happened, at most
	 * {@link #MAX_REPORTED} of them plus one counting the rest. The dialog renders one bullet per entry and wraps each
	 * entry in its own column, so line breaking stays with the widget that knows its width.
	 *
	 * @param problems the problems of the startup phase
	 * @return one entry per problem, ready to be shown
	 */
	public static List<String> entries(List<Problem> problems) {
		List<String> entries = new ArrayList<>();
		for (Problem problem : problems.subList(0, Math.min(MAX_REPORTED, problems.size()))) {
			entries.add(problem.describe());
		}
		if (problems.size() > MAX_REPORTED) {
			entries.add("and " + (problems.size() - MAX_REPORTED) + " more, see the PersoSim log.");
		}
		return entries;
	}

	/**
	 * Renders the problems as one text, for places that show text and not widgets (a log line, a test). A bulleted
	 * list, one entry per problem, in the order they happened (not worst-first, because the order explains a startup),
	 * with the entries separated by a blank line.
	 *
	 * @param problems the problems of the startup phase
	 * @return the text, or an empty string if there are no problems
	 */
	public static String describe(List<Problem> problems) {
		if (problems.isEmpty()) {
			return "";
		}
		StringBuilder text = new StringBuilder();
		for (Problem problem : problems.subList(0, Math.min(MAX_REPORTED, problems.size()))) {
			append(text, problem.describe());
		}
		if (problems.size() > MAX_REPORTED) {
			append(text, "and " + (problems.size() - MAX_REPORTED) + " more, see the PersoSim log.");
		}
		return text.toString();
	}

	/**
	 * Adds one entry of the list: a bullet and the message behind it, as one line. Where it is too long, the
	 * dialog breaks it by its width and indents what follows under the text of the bullet (see
	 * {@code ThemedMessageDialog.wrap}). Entries are separated by a blank line.
	 *
	 * @param text    the report being built
	 * @param message the message of this entry, already one paragraph
	 */
	private static void append(StringBuilder text, String message) {
		text.append(text.isEmpty() ? "" : ENTRY_SEPARATOR).append(BULLET).append(message);
	}

	@Override
	public void log(Message message) {
		if (message == null || !FILTER.matches(message)) {
			return;
		}
		LogLevel level = levelOf(message);
		String content = message.getMessageContent();
		if (level == null || content == null || content.isBlank()) {
			return;
		}
		synchronized (StartupProblemCollector.class) {
			lastProblemAt = System.currentTimeMillis();
			Problem known = problems.get(content);
			problems.put(content, known == null ? new Problem(level, content, 1)
					: new Problem(worse(known.level(), level), content, known.occurrences() + 1));
		}
	}

	/** @return the collected problems, in the order they were logged */
	private List<Problem> collected() {
		return new ArrayList<>(problems.values());
	}

	/** @return whichever of the two levels is the worse one */
	private static LogLevel worse(LogLevel left, LogLevel right) {
		return isWorse(left, right) ? left : right;
	}

	/**
	 * @param level     a level
	 * @param than      the level to compare it with
	 * @return whether {@code level} is worse. {@link LogLevel} is declared worst-first (FATAL, ERROR, WARN, INFO,
	 *         DEBUG, TRACE), so the smaller ordinal is the worse one, contrary to what the enum name suggests.
	 */
	private static boolean isWorse(LogLevel level, LogLevel than) {
		return level.ordinal() < than.ordinal();
	}

	/**
	 * @param message the message
	 * @return the level it carries, or {@code null} if it carries none
	 */
	private static LogLevel levelOf(Message message) {
		for (LogTag tag : message.getLogTags()) {
			if (BasicLogger.LOG_LEVEL_TAG_ID.equals(tag.getId()) && tag.getAdditionalData().length > 0) {
				try {
					return LogLevel.valueOf(tag.getAdditionalData()[0]);
				} catch (IllegalArgumentException e) {
					return null;
				}
			}
		}
		return null;
	}
}
