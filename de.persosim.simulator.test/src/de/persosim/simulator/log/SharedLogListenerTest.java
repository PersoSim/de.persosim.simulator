package de.persosim.simulator.log;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;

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
 * Tests the cache the log window shows. It is installed by whichever PersoSim bundle starts first, so a message logged
 * during startup (the activators, an occupied port) is already in it when the window is opened later.
 */
public class SharedLogListenerTest extends PersoSimTestCase {

	private static final LogTag TAG = new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID);

	@Before
	public void setUp() {
		InMemoryPreferenceAccessor.install();
		PersoSimPreferenceManager.storePreference(PreferenceConstants.PREF_LOG_LEVELS, null, false);
		LinkedListLogListener.uninstallShared();
	}

	@After
	public void tearDown() {
		LinkedListLogListener.uninstallShared();
	}

	/** Everything logged after the first bundle installed the cache is in it, in the order it was logged. */
	@Test
	public void testMessagesAreCachedFromTheInstallationOnwards() {
		LinkedListLogListener listener = LinkedListLogListener.installShared();

		BasicLogger.log("START Activator Simulator", LogLevel.TRACE, TAG);
		BasicLogger.log("Port 9876 is already in use", LogLevel.ERROR, TAG);
		BasicLogger.log("START Activator RCP", LogLevel.TRACE, TAG);

		assertEquals("messages were lost", 3, listener.getNumberOfCachedEntries());
		assertEquals("START Activator Simulator", listener.getEntry(0).getLogContent());
		assertEquals("Port 9876 is already in use", listener.getEntry(1).getLogContent());
		assertEquals("START Activator RCP", listener.getEntry(2).getLogContent());
	}

	/** Every bundle may install it. The later calls hand out the same instance and register nothing twice. */
	@Test
	public void testInstallIsIdempotent() {
		LinkedListLogListener first = LinkedListLogListener.installShared();
		LinkedListLogListener second = LinkedListLogListener.installShared();

		assertSame("a second instance was created", first, second);
		assertSame(first, LinkedListLogListener.getShared());

		BasicLogger.log("only once", LogLevel.ERROR, TAG);

		assertEquals("the message was cached twice", 1, first.getNumberOfCachedEntries());
	}

	/** {@code getShared()} also installs, so a caller cannot end up with an unregistered listener. */
	@Test
	public void testGetSharedInstalls() {
		LinkedListLogListener listener = LinkedListLogListener.getShared();
		assertNotNull(listener);

		BasicLogger.log("cached", LogLevel.WARN, TAG);

		assertEquals(1, listener.getNumberOfCachedEntries());
	}
}
