package de.persosim.simulator.ui.wizard;

import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

public class Activator implements BundleActivator {

	private static BundleContext context;

	static BundleContext getContext() {
		return context;
	}

	public void start(BundleContext bundleContext) throws Exception {
		setContext(bundleContext);
	}

	public void stop(BundleContext bundleContext) throws Exception {
		setContext(null);
	}

	private static void setContext(BundleContext bundleContext) {
		context = bundleContext;
	}

}
