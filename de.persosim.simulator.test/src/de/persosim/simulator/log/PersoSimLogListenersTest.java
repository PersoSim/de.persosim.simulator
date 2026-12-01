package de.persosim.simulator.log;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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

/** The log listeners of the PersoSim application are installed in the PersoSim product only. */
public class PersoSimLogListenersTest extends PersoSimTestCase {

	private static final String OTHER_PRODUCT = "other.product";
	private static final LogTag TAG = new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID);

	private String product;

	@Before
	public void setUp() {
		product = System.getProperty(PersoSimLogListeners.PRODUCT_PROPERTY);
		InMemoryPreferenceAccessor.install();
		PersoSimPreferenceManager.storePreference(PreferenceConstants.PREF_LOG_LEVELS, null, false);
		uninstallAll();
	}

	@After
	public void tearDown() {
		// BasicLogger is process-wide
		uninstallAll();
		if (product == null) {
			System.clearProperty(PersoSimLogListeners.PRODUCT_PROPERTY);
		} else {
			System.setProperty(PersoSimLogListeners.PRODUCT_PROPERTY, product);
		}
	}

	private static void uninstallAll() {
		ConsoleErrorLogger.uninstall();
		StartupProblemCollector.uninstall();
		LinkedListLogListener.uninstallShared();
	}

	@Test
	public void testIsPersoSimProduct() {
		System.setProperty(PersoSimLogListeners.PRODUCT_PROPERTY, PersoSimLogListeners.PERSOSIM_PRODUCT);
		assertTrue(PersoSimLogListeners.isPersoSimProduct());
		System.setProperty(PersoSimLogListeners.PRODUCT_PROPERTY, OTHER_PRODUCT);
		assertFalse(PersoSimLogListeners.isPersoSimProduct());
		System.clearProperty(PersoSimLogListeners.PRODUCT_PROPERTY);
		assertFalse(PersoSimLogListeners.isPersoSimProduct());
	}

	@Test
	public void testInstalledInPersoSimProduct() {
		System.setProperty(PersoSimLogListeners.PRODUCT_PROPERTY, PersoSimLogListeners.PERSOSIM_PRODUCT);
		PersoSimLogListeners.installStartupListeners();
		PersoSimLogListeners.installLogWindowCache();

		BasicLogger.log("Port 9876 is already in use", LogLevel.ERROR, TAG);

		assertEquals(1, StartupProblemCollector.current().size());
		assertEquals(1, LinkedListLogListener.getShared().getNumberOfCachedEntries());
	}

	@Test
	public void testNotInstalledInOtherProducts() {
		System.setProperty(PersoSimLogListeners.PRODUCT_PROPERTY, OTHER_PRODUCT);
		PersoSimLogListeners.installStartupListeners();
		PersoSimLogListeners.installLogWindowCache();

		BasicLogger.log("Port 9876 is already in use", LogLevel.ERROR, TAG);

		assertTrue(StartupProblemCollector.current().isEmpty());
		// getShared() installs the cache now, so it is empty if it was not installed before
		assertEquals(0, LinkedListLogListener.getShared().getNumberOfCachedEntries());
	}
}
