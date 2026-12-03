package de.persosim.simulator.log;

/**
 * Installs the log listeners of the PersoSim application, but only in the PersoSim product. In other products nobody
 * reads them, and they would switch off the console fallback of the BasicLogger.
 */
public final class PersoSimLogListeners {

	/** System property with the id of the running product. */
	public static final String PRODUCT_PROPERTY = "eclipse.product";

	/** Id of the PersoSim product. */
	public static final String PERSOSIM_PRODUCT = "de.persosim.rcp.product";

	private PersoSimLogListeners() {
		// static helpers only
	}

	/** @return whether the PersoSim product is running */
	public static boolean isPersoSimProduct() {
		return PERSOSIM_PRODUCT.equals(System.getProperty(PRODUCT_PROPERTY));
	}

	/** Installs the {@link ConsoleErrorLogger} and the {@link StartupProblemCollector}. */
	public static void installStartupListeners() {
		if (isPersoSimProduct()) {
			ConsoleErrorLogger.install();
			StartupProblemCollector.install();
		}
	}

	/** Installs the cache of the log window. Call it after the preference accessor is set. */
	public static void installLogWindowCache() {
		if (isPersoSimProduct()) {
			LinkedListLogListener.installShared();
		}
	}
}
