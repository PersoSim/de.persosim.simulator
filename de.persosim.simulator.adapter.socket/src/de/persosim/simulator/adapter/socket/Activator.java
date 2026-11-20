package de.persosim.simulator.adapter.socket;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;
import org.globaltester.simulator.Simulator;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import org.osgi.util.tracker.ServiceTracker;
import org.osgi.util.tracker.ServiceTrackerCustomizer;

import de.persosim.simulator.adapter.socket.protocol.GlobalTesterProtocol;
import de.persosim.simulator.log.ConsoleErrorLogger;
import de.persosim.simulator.log.StartupProblemCollector;
import de.persosim.simulator.log.LinkedListLogListener;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.preferences.EclipsePreferenceAccessor;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;

/**
 * This bundle activator tracks the {@link Simulator} service provided via OSGi
 * and manages the lifecycle of the socket.
 *
 * @author mboonk
 *
 */
public class Activator implements BundleActivator, SimulatorProvider
{
	private static BundleContext context;
	private static SocketAdapter gtSimulatorSocket;
	private static ServiceTracker<Simulator, Simulator> serviceTracker;
	private static final int GT_SIM_PORT = 9876;

	public static BundleContext getContext()
	{
		return context;
	}

	/*
	 * (non-Javadoc)
	 *
	 * @see org.osgi.framework.BundleActivator#start(org.osgi.framework.BundleContext)
	 */
	public void start(final BundleContext bundleContext) throws Exception
	{
		ConsoleErrorLogger.install(); // a failure of this bundle (an occupied port) has to reach the console
		StartupProblemCollector.install(); // ... and is reported with the other startup problems
		PersoSimPreferenceManager.setPreferenceAccessorIfNotAvailable(new EclipsePreferenceAccessor());
		LinkedListLogListener.installShared(); // cache for the log window, before anything is logged here
		de.persosim.simulator.Activator.getDefault(); // switch logging to logging tab in gui
		BasicLogger.log("START Activator Adapter Socket", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
		startSocket(bundleContext, this);
		BasicLogger.log("END Activator Adapter Socket", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
	}

	/** Opens the GlobalTester socket while a simulator service is available. */
	private static void startSocket(BundleContext bundleContext, Activator activator)
	{
		context = bundleContext;
		gtSimulatorSocket = new SocketAdapter(GT_SIM_PORT, new GlobalTesterProtocol(activator));
		serviceTracker = new ServiceTracker<>(bundleContext, Simulator.class.getName(), new ServiceTrackerCustomizer<Simulator, Simulator>() {

			@Override
			public Simulator addingService(ServiceReference<Simulator> reference)
			{
				gtSimulatorSocket.start();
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
				gtSimulatorSocket.stop();

			}
		});
		serviceTracker.open();
	}

	/*
	 * (non-Javadoc)
	 *
	 * @see org.osgi.framework.BundleActivator#stop(org.osgi.framework.BundleContext)
	 */
	public void stop(BundleContext bundleContext) throws Exception
	{
		stopSocket();
	}

	private static void stopSocket()
	{
		context = null;
		serviceTracker.close();
	}

	@Override
	public Simulator getSimulator()
	{
		return serviceTracker.getService();
	}
}
