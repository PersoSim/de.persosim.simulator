package de.persosim.simulator.log;

import java.util.LinkedList;

import org.globaltester.logging.AbstractLogListener;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.LogListenerConfig;
import org.globaltester.logging.Message;
import org.globaltester.logging.filter.AndFilter;
import org.globaltester.logging.filter.LogFilter;
import org.globaltester.logging.filter.NullFilter;
import org.globaltester.logging.filter.TagFilter;
import org.globaltester.logging.format.LogFormatService;
import org.osgi.service.log.LogListener;

import de.persosim.simulator.preferences.PersoSimPreferenceManager;
import de.persosim.simulator.preferences.PreferenceConstants;

/**
 * This {@link LogListener} implementation is used to write log entries
 * into a given {@link LinkedList} using a maximum number of entries.
 */
public class LinkedListLogListener extends AbstractLogListener
{
	/** Number of entries the shared instance caches, i.e. the capacity of the log window. */
	public static final int MAX_CACHED_ENTRIES = 100000;

	/** The instance the log window shows, registered by {@link #installShared()}. */
	private static LinkedListLogListener shared;

	private LinkedList<PersoSimLogEntry> list = new LinkedList<>();
	private int maxLines;
	private boolean haveToRefresh;

	public LinkedListLogListener(int maxLines)
	{
		this.maxLines = maxLines;
		setRefreshState(true);
		updateConfig();
	}

	/**
	 * Creates the instance the log window shows and registers it with the {@link BasicLogger}, unless that has
	 * already happened. Every bundle that starts before the UI calls this, so a message logged during startup is
	 * cached when the window is opened later. Otherwise everything logged before the RCP's activator ran (the
	 * simulator and socket-adapter activators, an occupied port, …) would be lost for the window. Call it
	 * after the preference accessor is set, so the level/tag filter is the configured one right away.
	 *
	 * @return the shared listener, never {@code null}
	 */
	public static synchronized LinkedListLogListener installShared()
	{
		if (shared == null) {
			shared = new LinkedListLogListener(MAX_CACHED_ENTRIES);
			BasicLogger.addLogListener(shared);
		}
		return shared;
	}

	/** @return the shared listener, installing it if that has not happened yet */
	public static synchronized LinkedListLogListener getShared()
	{
		return installShared();
	}

	/** Removes the shared listener again (for tests, while the application keeps it for its whole lifetime). */
	public static synchronized void uninstallShared()
	{
		if (shared != null) {
			BasicLogger.removeLogListener(shared);
			shared = null;
		}
	}

	public void updateConfig()
	{
		LogListenerConfig lrc = new LogListenerConfig() {

			private LogFormatService formatter = new PersoSimLogFormatter();
			private LogFilter filter = null;

			@Override
			public LogFilter getFilter()
			{
				if (filter == null && haveToRefresh) {
					String preferenceLogLevels = PersoSimPreferenceManager.getPreference(PreferenceConstants.PREF_LOG_LEVELS, false);
					String preferenceLogTags = PersoSimPreferenceManager.getPreference(PreferenceConstants.PREF_LOG_TAGS, false);
					LogFilter filterLogLevels = null;
					if (preferenceLogLevels != null) {
						String[] levels = preferenceLogLevels.split(PreferenceConstants.PREF_DELIMITER);
						filterLogLevels = new TagFilter(BasicLogger.LOG_LEVEL_TAG_ID, levels);
					}
					LogFilter filterLogTags = null;
					if (preferenceLogTags != null) {
						String[] tags = preferenceLogTags.split(PreferenceConstants.PREF_DELIMITER);
						filterLogTags = new PersoSimTagFilter(BasicLogger.LOG_TAG_TAG_ID, tags);
					}
					if (preferenceLogLevels != null && preferenceLogTags == null)
						filter = filterLogLevels;
					else if (preferenceLogLevels == null && preferenceLogTags != null)
						filter = filterLogTags;
					else if (preferenceLogLevels != null)
						filter = new AndFilter(filterLogLevels, filterLogTags);
					else
						filter = new NullFilter();
					haveToRefresh = false;
				}

				return filter;
			}

			@Override
			public LogFormatService getFormat()
			{
				return formatter;
			}
		};
		setConfig(lrc);
	}

	/**
	 * @return the number of entries currently in the cache
	 */
	public int getNumberOfCachedEntries()
	{
		synchronized (this) {
			return list.size();
		}
	}

	/**
	 * @param index
	 *            of the entry to return
	 * @return the content of the cached entry at the given index
	 * @throws IndexOutOfBoundsException
	 *             if index is invalid
	 */
	public PersoSimLogEntry getEntry(int index)
	{
		synchronized (this) {
			return list.get(index);
		}
	}

	public void setRefreshState(boolean haveToRefresh)
	{
		this.haveToRefresh = haveToRefresh;
	}

	public boolean isRefreshNeeded()
	{
		return haveToRefresh;
	}

	@Override
	public void displayLogMessage(String msg)
	{
		// do nothing
	}

	@Override
	public void log(Message msg)
	{
		if (config.getFilter() != null && config.getFilter().matches(msg)) {
			PersoSimLogEntry entry = ((PersoSimLogFormatter) config.getFormat()).getLogEntry(msg);
			synchronized (this) {
				if (list.size() >= maxLines) {
					list.removeFirst();
				}
				list.add(entry);
			}
		}
	}

}
