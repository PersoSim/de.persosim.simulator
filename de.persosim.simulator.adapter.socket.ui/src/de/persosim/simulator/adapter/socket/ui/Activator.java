package de.persosim.simulator.adapter.socket.ui;

import org.globaltester.clverify.SimulatorClVerifyConnector;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;
import org.globaltester.simulator.Simulator;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import org.osgi.util.tracker.ServiceTracker;
import org.osgi.util.tracker.ServiceTrackerCustomizer;

import de.persosim.driver.connector.CommManager;
import de.persosim.driver.connector.CommProvider;
import de.persosim.driver.connector.IfdComm;
import de.persosim.simulator.adapter.socket.SimulatorProvider;
import de.persosim.simulator.adapter.socket.SocketAdapter;
import de.persosim.simulator.adapter.socket.protocol.VSmartCardProtocol;
import de.persosim.simulator.adapter.socket.ui.clverifya.CLVerifyAComm;
import de.persosim.simulator.adapter.socket.ui.handlers.CLVerifyAHandler;
import de.persosim.simulator.adapter.socket.ui.handlers.VSmartcardHandler;
import de.persosim.simulator.adapter.socket.ui.vsmartcard.VSmartcardComm;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.preferences.EclipsePreferenceAccessor;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;

public class Activator implements BundleActivator, SimulatorProvider, CommProvider
{
	public static final String PLUGIN_ID = "de.persosim.adapter.socket.ui";

	private static BundleContext context;
	private static Activator plugin;

	private IfdComm commVSmartcard = new VSmartcardComm();
	private IfdComm commCLVerifyA = new CLVerifyAComm();

	static BundleContext getContext()
	{
		return context;
	}

	private static SocketAdapter vSmartCardSimulatorSocket;

	private ServiceTracker<Simulator, Simulator> serviceTracker;

	private static SimulatorClVerifyConnector simulatorClVerifyConnector;

	@Override
	public void start(BundleContext bundleContext) throws Exception
	{
		BasicLogger.log("START Activator Adapter Socket UI", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
		setContext(bundleContext);
		setPlugin(this);
		PersoSimPreferenceManager.setPreferenceAccessorIfNotAvailable(new EclipsePreferenceAccessor());
		serviceTracker = new ServiceTracker<>(bundleContext, Simulator.class.getName(), new ServiceTrackerCustomizer<Simulator, Simulator>() {

			@Override
			public Simulator addingService(ServiceReference<Simulator> reference)
			{
				return bundleContext.getService(reference);
			}

			@Override
			public void modifiedService(ServiceReference<Simulator> reference, Simulator service)
			{
				// nothing to do
			}

			@Override
			public void removedService(ServiceReference<Simulator> reference, Simulator service)
			{
				releaseVsmartcardSocket();
				stopCLVerifyA();
			}
		});
		serviceTracker.open();

		CommManager.addCommProvider(this);

		mapConfiguration();
		setClVerifyConnector(SimulatorClVerifyConnector.getInstance());

		BasicLogger.log("END Activator Adapter Socket UI", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
	}

	@Override
	public void stop(BundleContext bundleContext) throws Exception
	{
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

	private static void setClVerifyConnector(SimulatorClVerifyConnector connector)
	{
		simulatorClVerifyConnector = connector;
	}

	/** Stops the vsmartcard socket if there is one, running or not. */
	private static void releaseVsmartcardSocket()
	{
		if (vSmartCardSimulatorSocket != null) {
			vSmartCardSimulatorSocket.stop();
			vSmartCardSimulatorSocket = null;
		}
	}

	@Override
	public Simulator getSimulator()
	{
		return serviceTracker.getService();
	}

	public static Activator getDefault()
	{
		return plugin;
	}

	public static void startVsmartcard()
	{
		if (vSmartCardSimulatorSocket == null || !vSmartCardSimulatorSocket.isRunning()) {
			vSmartCardSimulatorSocket = new SocketAdapter(
					Integer.parseInt(PersoSimPreferenceManager.getPreference(de.persosim.simulator.adapter.socket.ui.PreferenceConstants.VSMARTCARD_PORT, VSmartCardProtocol.DEFAULT_PORT + "")),
					new VSmartCardProtocol(Activator.plugin));
			vSmartCardSimulatorSocket.start();
		}
	}

	public static void stopVsmartcard()
	{
		if (vSmartCardSimulatorSocket != null && vSmartCardSimulatorSocket.isRunning()) {
			vSmartCardSimulatorSocket.stop();
			vSmartCardSimulatorSocket = null;
		}
	}

	public static boolean isVSmartcardRunning()
	{
		return (vSmartCardSimulatorSocket != null && vSmartCardSimulatorSocket.isRunning());
	}

	public void mapConfiguration()
	{
		String address = PersoSimPreferenceManager.getPreference(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_ADDRESS);
		if (address != null)
			org.globaltester.clverify.Activator.getDefault().getPreferenceStore().setDefault(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_ADDRESS, address);

		String haveToOpenTraceSocket = PersoSimPreferenceManager.getPreference(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_TRACE_OPEN_SOCKET);
		if (haveToOpenTraceSocket != null)
			org.globaltester.clverify.Activator.getDefault().getPreferenceStore().setDefault(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_TRACE_OPEN_SOCKET,
					haveToOpenTraceSocket);

		String modulationType = PersoSimPreferenceManager.getPreference(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_PICC_TYPE);
		if (modulationType != null)
			org.globaltester.clverify.Activator.getDefault().getPreferenceStore().setDefault(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_PICC_TYPE, modulationType);

		String speed = PersoSimPreferenceManager.getPreference(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_SPEED);
		if (speed != null)
			org.globaltester.clverify.Activator.getDefault().getPreferenceStore().setDefault(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_SPEED, speed);

		String commandPort = PersoSimPreferenceManager.getPreference(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_COMMAND_PORT);
		if (commandPort != null)
			org.globaltester.clverify.Activator.getDefault().getPreferenceStore().setDefault(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_COMMAND_PORT, commandPort);

		String responseServerPort = PersoSimPreferenceManager.getPreference(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_RESPONSE_SERVER_PORT);
		if (responseServerPort != null)
			org.globaltester.clverify.Activator.getDefault().getPreferenceStore().setDefault(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_RESPONSE_SERVER_PORT,
					responseServerPort);

		String haveToTraceLog = PersoSimPreferenceManager.getPreference(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_TRACE_LOG);
		if (haveToTraceLog != null)
			org.globaltester.clverify.Activator.getDefault().getPreferenceStore().setDefault(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_TRACE_LOG, haveToTraceLog);
	}

	public static void startCLVerifyA()
	{
		simulatorClVerifyConnector.run();
	}

	public static void stopCLVerifyA()
	{
		simulatorClVerifyConnector.stop();
	}

	public static boolean isCLVerifyARunning()
	{
		return simulatorClVerifyConnector.isAvailable();
	}

	@Override
	public IfdComm get(String type)
	{
		if (type.equals(VSmartcardHandler.NAME)) {
			return commVSmartcard;
		}
		else if (type.equals(CLVerifyAHandler.NAME)) {
			return commCLVerifyA;
		}
		return null;
	}
}
