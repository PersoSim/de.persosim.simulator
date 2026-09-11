package de.persosim.simulator;

import java.security.CodeSource;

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
import de.persosim.simulator.log.LinkedListLogListener;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.log.StartupProblemCollector;
import de.persosim.simulator.preferences.EclipsePreferenceAccessor;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;

public class Activator implements BundleActivator
{
	private static BundleContext context;
	// Framework-managed singleton: OSGi instantiates the BundleActivator exactly once per bundle
	// lifecycle, and plugin is bounded by start()/stop() (Eclipse activator convention).
	@SuppressWarnings({"java:S6548", "all"})
	private static Activator plugin;

	private static PersoSim sim = null;
	private ServiceRegistration<Simulator> simRegistration = null;

	private ServiceRegistration<RemoteControlHandler> persoSimControlServiceRegistration = null;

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

		setContext(context);
		setPlugin(this);

		enablePersoSimRemoteControlService(context);

		logCodeLocation();

		BasicLogger.log("END Activator Simulator", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
	}

	/**
	 * Logs where the running PersoSim Jar/Executable lives. Diagnostics only: code source and location
	 * may be {@code null} depending on the class loader, and a missing path must never fail the bundle
	 * start, so this logs what is available and stays silent otherwise.
	 */
	private static void logCodeLocation()
	{
		CodeSource codeSource = Activator.class.getProtectionDomain().getCodeSource();
		if (codeSource == null || codeSource.getLocation() == null) {
			return;
		}
		BasicLogger.log("Path of running PersoSim Jar/Executable: " + codeSource.getLocation().getPath(),
				LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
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
		setContext(null);
		// Last: getDefault() must not hand out an activator whose context is already gone.
		setPlugin(null);
	}

	public static BundleContext getContext()
	{
		return context;
	}

	// The static state is written from the framework-driven instance methods start()/stop() - the usual
	// Eclipse activator singleton pattern. Funnelled through private static setters so the writes to the
	// statics are at least explicit and in one place.
	private static void setContext(BundleContext newContext)
	{
		context = newContext;
	}

	private static void setPlugin(Activator newPlugin)
	{
		plugin = newPlugin;
	}

	private static void setSim(PersoSim newSim)
	{
		sim = newSim;
	}

	/**
	 * This enables the {@link Simulator} for PersoSim.
	 *
	 * @throws IllegalStateException if a simulator is already running
	 */
	public void enableService()
	{
		if (isSimulatorRunning()) {
			// Also covers our own earlier registration: enableService() is not idempotent.
			throw new IllegalStateException("There is already a simulator running, please stop it before starting another one!");
		}
		setSim(new PersoSim());
		simRegistration = context.registerService(Simulator.class, sim, null);
	}

	/**
	 * This function checks if other simulators are already running
	 *
	 * @return true if other simulator are running.
	 */
	public boolean isSimulatorRunning()
	{
		try {
			return !context.getServiceReferences(Simulator.class, null).isEmpty();
		}
		catch (InvalidSyntaxException e) {
			// Cannot happen with a null filter. If it does, something is badly wrong. Do not silently report "not
			// running" (which would allow a second simulator).
			throw new IllegalStateException("Simulator service lookup failed", e);
		}
	}

	/**
	 * This disables the {@link Simulator} for PersoSim.
	 */
	public void disableService()
	{
		if (sim != null && sim.isRunning()) {
			sim.stopSimulator();
		}
		setSim(null);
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
		return () -> {
			Activator current = getDefault();
			if (current != null) {
				current.disableService();
			}
		};
	}
}