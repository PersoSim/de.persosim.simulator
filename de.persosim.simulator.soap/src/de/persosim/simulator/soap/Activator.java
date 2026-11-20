package de.persosim.simulator.soap;

import org.globaltester.control.soap.SoapControlEndpointManager;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

import de.persosim.simulator.preferences.EclipsePreferenceAccessor;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;

public class Activator implements BundleActivator
{
	public static final int PERSOSIM_SOAP_PORT = 8890;

	public static BundleContext context;
	private static Activator plugin;

	private SoapControlEndpointManager endpointManager;

	@Override
	public void start(BundleContext context) throws Exception
	{
		// BasicLogger.log("START Activator Simulator SOAP", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
		PersoSimPreferenceManager.setPreferenceAccessorIfNotAvailable(new EclipsePreferenceAccessor());

		setContext(context);
		setPlugin(this);

		enablePersoSimRemoteControlService();

		// BasicLogger.log("END Activator Simulator SOAP", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
	}

	private void enablePersoSimRemoteControlService()
	{
		disablePersoSimRemoteControlService();
		org.globaltester.control.soap.Activator activatorSoap = org.globaltester.control.soap.Activator.getDefault();
		if (activatorSoap != null) {
			endpointManager = new SoapControlEndpointManager("persosim", false);
			activatorSoap.registerServices();

			boolean isNonInteractive = Boolean.parseBoolean(PersoSimPreferenceManager.getPreference("PREF_NON_INTERACTIVE"));
			if (!isNonInteractive) // Start only in default gui-based mode; not in controller
				endpointManager.start(PERSOSIM_SOAP_PORT);
		}
	}

	private void disablePersoSimRemoteControlService()
	{
		if (endpointManager != null && endpointManager.isRunning()) {
			endpointManager.stop();
			endpointManager = null;
		}
		org.globaltester.control.soap.Activator activatorSoap = org.globaltester.control.soap.Activator.getDefault();
		if (activatorSoap != null) {
			activatorSoap.unregisterServices();
		}
	}

	@Override
	public void stop(BundleContext context) throws Exception
	{
		disablePersoSimRemoteControlService();
		setContext(null);
	}

	private static void setContext(BundleContext bundleContext)
	{
		context = bundleContext;
	}

	private static void setPlugin(Activator activator)
	{
		plugin = activator;
	}

	public static BundleContext getContext()
	{
		return context;
	}

	public static Activator getDefault()
	{
		return plugin;
	}

}
