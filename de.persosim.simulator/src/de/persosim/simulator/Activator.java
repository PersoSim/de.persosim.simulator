package de.persosim.simulator;

import static org.globaltester.logging.BasicLogger.log;

import org.globaltester.control.RemoteControlHandler;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;
import org.globaltester.simulator.Simulator;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceRegistration;

import de.persosim.simulator.control.soap.service.PersoSimRemoteControlImpl;
import de.persosim.simulator.log.ConsoleErrorLogger;
import de.persosim.simulator.log.StartupProblemCollector;
import de.persosim.simulator.log.LinkedListLogListener;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.preferences.EclipsePreferenceAccessor;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;

public class Activator implements BundleActivator
{
	public static BundleContext context;
	private static Activator plugin;
	private static PersoSim sim = null;
	private ServiceRegistration<Simulator> simRegistration;

	private ServiceRegistration<RemoteControlHandler> persoSimControlServiceRegistration;

	@Override
	public void start(BundleContext context) throws Exception
	{
		ConsoleErrorLogger.install(); // problems while starting up have to reach the console, not only the log window
		StartupProblemCollector.install(); // ... and are reported together once the window is up
		// The two log sinks before the first message: first the preference accessor, so the log window's level/tag
		// filter is the configured one right away, then its cache, which keeps everything logged from here on for
		// the log window. The RCP's activator runs much later, so these messages would otherwise be lost.
		PersoSimPreferenceManager.setPreferenceAccessorIfNotAvailable(new EclipsePreferenceAccessor());
		LinkedListLogListener.installShared();

		BasicLogger.log("START Activator Simulator", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));

		Activator.context = context;
		plugin = this;

		enablePersoSimRemoteControlService(context);

		BasicLogger.log("Path of running PersoSim Jar/Executable: " + Activator.class.getProtectionDomain().getCodeSource().getLocation().getPath(), LogLevel.TRACE,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));

		BasicLogger.log("END Activator Simulator", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
	}

	private void enablePersoSimRemoteControlService(BundleContext context)
	{
		persoSimControlServiceRegistration = context.registerService(RemoteControlHandler.class, new PersoSimRemoteControlImpl(), null);
	}

	private void disablePersoSimRemoteControlService()
	{
		if (persoSimControlServiceRegistration != null) {
			persoSimControlServiceRegistration.unregister();
			persoSimControlServiceRegistration = null;
		}
	}

	@Override
	public void stop(BundleContext context) throws Exception
	{
		disableService();
		disablePersoSimRemoteControlService();
		Activator.context = null;
	}

	public static BundleContext getContext()
	{
		return context;
	}

	/**
	 * This enables the {@link Simulator} for PersoSim.
	 *
	 * @throws InvalidSyntaxException
	 */
	public void enableService()
	{
		if (isSimulatorRunning()) {
			log("There is already a simulator running, please stop it before starting another one!", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
			throw new RuntimeException("There is already a simulator running, please stop it before starting another one!");
		}
		if (sim == null) {
			sim = new PersoSim();
			simRegistration = context.registerService(Simulator.class, sim, null);
		}
	}

	/**
	 * This function checks if other simulators are already running
	 *
	 * @return true if other simulator are running.
	 */
	public boolean isSimulatorRunning()
	{
		int simulatorCnt = 0;
		try {
			simulatorCnt = context.getServiceReferences(Simulator.class, null).size();
		}
		catch (InvalidSyntaxException e) {
			e.printStackTrace();
		}
		return simulatorCnt > 0;
	}

	/**
	 * This disables the {@link Simulator} for PersoSim.
	 */
	public void disableService()
	{
		if (sim != null && sim.isRunning()) {
			sim.stopSimulator();
		}
		sim = null;
		if (simRegistration != null) {
			simRegistration.unregister();
			simRegistration = null;
		}
	}

	public static Activator getDefault()
	{
		return plugin;
	}

	/**
	 * This function returns the current simulator
	 *
	 * @return Simulator
	 */
	public PersoSim getSim()
	{
		return sim;
	}

	public Runnable getCleanupHook()
	{
		return new Runnable() {

			@Override
			public void run()
			{
				if (plugin != null) {
					plugin.disableService();
				}
			}
		};
	}
}
