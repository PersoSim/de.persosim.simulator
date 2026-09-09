package de.persosim.simulator.controller;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Locale;

import javax.xml.ws.WebServiceException;

import org.eclipse.equinox.app.IApplication;
import org.eclipse.equinox.app.IApplicationContext;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.simulator.control.soap.service.PersoSimRemoteControl;
import de.persosim.simulator.control.soap.service.PersoSimRemoteControlResult;
import de.persosim.simulator.control.soap.service.PersoSimRemoteControlService;
import de.persosim.simulator.log.PersoSimLogTags;


public class PersoSimController implements IApplication
{
	private static final String SERVICE_NOT_RUNNING = "PersoSim Service is not running. No respone.";
	private String os;
	private String params; // full path including binary
	private String processName;

	public PersoSimController()
	{
		os = System.getProperty("os.name").toLowerCase(Locale.ENGLISH);
	}

	@Override
	public Object start(IApplicationContext context) throws Exception
	{
		BasicLogger.log("Start PersoSimController...", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		String[] args = (String[]) context.getArguments().get("application.args");
		if (args != null) {
			for (String arg : args) {
				BasicLogger.log("Argument: " + arg, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			}
			PersoSimController controller = new PersoSimController();
			controller.doWork(args);
		}

		return IApplication.EXIT_OK;
	}

	@Override
	public void stop()
	{
		BasicLogger.log("PersoSimController stopped.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
	}

	private void setParams(String params)
	{
		this.params = params;
		if (params != null)
			processName = processNameFromPath(params);
	}

	/**
	 * Starts the process if not already running.
	 */
	private void startProcess()
	{
		startProcess(false);
	}

	/**
	 * Starts the process if not already running.
	 */
	private boolean startProcess(boolean isRestart)
	{
		ProcessBuilder builder = new ProcessBuilder(params);
		try {
			builder.start();
		}
		catch (IOException e) {
			BasicLogger.log("Process could not be started: " + processName, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			BasicLogger.logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return false;
		}
		if (!isRestart)
			BasicLogger.log("Process started: " + processName, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		return true;
	}

	/**
	 * Stops the external process by killing it by name.
	 */
	private void stopProcess()
	{
		boolean killed = killByName(processName);
		if (killed)
			BasicLogger.log("Process stopped: " + processName, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
	}

	/**
	 * Restarts the process.
	 * If process not running, only starts it.
	 */
	private void restartProcess()
	{
		stopProcess();
		startProcess(true);
		BasicLogger.log("Process restarted: " + processName, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
	}

	/**
	 * Checks if the process is available.
	 *
	 * @return true if process is running, false otherwise
	 */
	private boolean isProcessAvailable()
	{
		try {
			String commandToCheck = checkCommand(os, processName);
			if (commandToCheck == null) {
				// Unknown OS, assume not running
				BasicLogger.log("Unknown operating system: '" + os + "'.", LogLevel.WARN, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				return false;
			}

			BasicLogger.log("OS-specific ('" + os + "') command to check: " + commandToCheck, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			Process checkProc = Runtime.getRuntime().exec(commandToCheck);

			try (BufferedReader reader = new BufferedReader(new InputStreamReader(checkProc.getInputStream()))) {
				String line;
				while ((line = reader.readLine()) != null) {
					if (namesProcess(line, processName)) {
						// At least one matching process found
						return true;
					}
				}
			}
		}
		catch (IOException e) {
			BasicLogger.log("Error while checking if process is available.", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			BasicLogger.logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return false;
		}

		return false;
	}

	/**
	 * The command that asks the operating system whether a process of that name is running. It is the
	 * decision alone, so it can be checked for every operating system and not only for the one the test
	 * happens to run on.
	 *
	 * @param os          the operating system, lower case, as {@code os.name} gives it
	 * @param processName the name of the executable, see {@link #processNameFromPath(String)}
	 * @return the command to run, or {@code null} for an operating system this controller does not know
	 */
	static String checkCommand(String os, String processName)
	{
		if (os.contains("win")) {
			// Windows: use tasklist and filter by image name
			return "tasklist /FI \"IMAGENAME eq " + processName + "\" /NH";
		}
		if (os.contains("mac") || os.contains("nix") || os.contains("nux")) {
			// Linux/macOS: use pgrep with -x for exact match and -l to list PID and process name
			return "pgrep -x -l " + processName;
		}
		return null;
	}

	/**
	 * The command that ends a running process by its name.
	 *
	 * @param os          the operating system, lower case, as {@code os.name} gives it
	 * @param processName the name of the executable
	 * @return the command to run, or {@code null} for an operating system this controller does not know
	 */
	static String killCommand(String os, String processName)
	{
		if (os.contains("win")) {
			return "taskkill /F /IM " + (processName.endsWith(".exe") ? processName : processName + ".exe");
		}
		if (os.contains("nix") || os.contains("nux")) {
			return "killall -g " + processName;
		}
		if (os.contains("mac")) {
			return "killall " + processName;
		}
		return null;
	}

	/**
	 * Whether a line of the check command's output is about the process being looked for. The output carries a
	 * header, blank lines and, on Windows, a line saying that nothing was found, so a line counts only if it names
	 * the process.
	 *
	 * @param line        one line of the command's output
	 * @param processName the name of the executable
	 * @return whether that line reports a running process of that name
	 */
	static boolean namesProcess(String line, String processName)
	{
		return !line.trim().isEmpty() && line.trim().contains(processName);
	}

	/**
	 * Extracts the executable name from the full path.
	 * E.g., "C:\PersoSimDir\PersoSim.exe" --> "PersoSim.exe"
	 */
	static String processNameFromPath(String path)
	{
		int lastUnixSep = path.lastIndexOf('/');
		int lastWinSep = path.lastIndexOf('\\');
		int lastIndex = Math.max(lastUnixSep, lastWinSep);

		if (lastIndex >= 0 && lastIndex < path.length() - 1) {
			return path.substring(lastIndex + 1);
		}
		return path;
	}

	/**
	 * @param os the operating system, lower case, as {@code os.name} gives it
	 * @return the name of this controller's executable, as the usage information spells it
	 */
	static String usageExecutable(String os)
	{
		return "PersoSimController" + (os.contains("win") ? "c.exe" : "");
	}

	/**
	 * Attempts to kill an externally running process by name, using OS-specific commands.
	 */
	private boolean killByName(String processName)
	{
		try {
			String commandToKill = killCommand(os, processName);
			if (commandToKill == null) {
				BasicLogger.log("Kill by name is not supported on this operating system.", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				return false;
			}

			// BasicLogger.log("OS-specific ('" + os + "') command to kill: " + commandToKill, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			Process killProc = Runtime.getRuntime().exec(commandToKill);

			int exitCode = killProc.waitFor();
			if (exitCode == 0) {
				// Logging in calling method
				return true;
			}
			else {
				BasicLogger.log("Error while killing process " + processName + ", exit code = " + exitCode, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				return false;
			}
		}
		catch (IOException e) {
			BasicLogger.log("Error while killing process " + processName, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			BasicLogger.logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return false;
		}
		catch (InterruptedException e) {
			BasicLogger.log("Interruption error while killing process " + processName, LogLevel.WARN, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			Thread.currentThread().interrupt();
			BasicLogger.logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return false;
		}
	}

	private PersoSimRemoteControlService getService()
	{
		PersoSimRemoteControlService service = null;
		try {
			service = new PersoSimRemoteControlService();
		}
		catch (WebServiceException e) {
			BasicLogger.logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}
		return service;
	}

	private void loadPerso(String fullPathToPersoFile)
	{
		BasicLogger.log("Try calling loadPerso from PersoSimRemoteControl...", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		PersoSimRemoteControlService service = getService();
		if (service == null) {
			String response = SERVICE_NOT_RUNNING;
			BasicLogger.log(response, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return;
		}
		PersoSimRemoteControl port = service.getPersoSimRemoteControlPort();
		PersoSimRemoteControlResult result = port.loadPerso(fullPathToPersoFile);
		logServiceResponse(result.getResultMessage());
	}

	private void sendApdu(String apduAsHexString)
	{
		BasicLogger.log("Try calling sendApdu from PersoSimRemoteControl...", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		PersoSimRemoteControlService service = getService();
		if (service == null) {
			String response = SERVICE_NOT_RUNNING;
			BasicLogger.log(response, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return;
		}
		PersoSimRemoteControl port = service.getPersoSimRemoteControlPort();
		PersoSimRemoteControlResult result = port.sendApdu(apduAsHexString);
		logServiceResponse(result.getResultMessage());
	}

	private void reset()
	{
		BasicLogger.log("Try calling reset from PersoSimRemoteControl...", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		PersoSimRemoteControlService service = getService();
		if (service == null) {
			String response = SERVICE_NOT_RUNNING;
			BasicLogger.log(response, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return;
		}
		PersoSimRemoteControl port = service.getPersoSimRemoteControlPort();
		PersoSimRemoteControlResult result = port.reset();
		logServiceResponse(result.getResultMessage());
	}

	private void logServiceResponse(String response)
	{
		BasicLogger.log("Response: '" + response + "'", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
	}

	private void usage()
	{
		String nameExePrefix = "PersoSimController";
		String nameExe = usageExecutable(os);
		// The Windows examples name the console build, which carries the same suffix as this controller.
		String nameExeSuffix = nameExe.substring(nameExePrefix.length());
		BasicLogger.log("Usage:", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		BasicLogger.log(nameExe + " <start|stop|restart> <fullPathToExecutable>", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\t--> Start, stop or restart PersoSim.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\tExample (Windows): " + nameExe + " start \"C:\\PersoSimDir\\PersoSim" + nameExeSuffix + "\"", LogLevel.INFO,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\tExample (Linux)  : " + nameExePrefix + " stop \"/home/someuser/PersoSimDir/PersoSim\"", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\tExample (MacOS)  : cd /home/someuser/PersoSimDir/PersoSim.app/Contents/Eclipse; ../MacOS/" + nameExePrefix + " restart ../MacOS/PersoSim", LogLevel.INFO,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		BasicLogger.log("or:", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log(nameExe + " loadperso <absolutePathToPersoFile>|<nameOfPredefinedStandardProfile>", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\t--> Load a personalization file into PersoSim.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\tExample (Absolute Path, Windows): " + nameExe + " loadperso \"C:\\\\PersoSimDir\\profiledir\\nPA_02_A-MUSTERMANN.perso\"", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\tExample (Standard Profile)      : " + nameExe + " loadperso nPA_03_J-MUSTERMANN.perso", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		BasicLogger.log("or:", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log(nameExe + " sendapdu <apduAsHexString>", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\t--> Send an APDU in HEX String format to PersoSim.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\tExample: " + nameExe + " sendapdu 0084000000", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		BasicLogger.log("or:", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log(nameExe + " reset", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\t--> Reset PersoSim analogous to a Smartcard Reset.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		BasicLogger.log("or:", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log(nameExe + " help", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\t--> Show this usage information.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
	}

	public void doWork(String[] args)
	{
		if (args == null || args.length == 0) {
			usage();
			return;
		}

		String action = args[0].toLowerCase(Locale.ENGLISH);
		String paramsFromArgs = null;
		if (args.length > 1)
			paramsFromArgs = args[1];
		setParams(paramsFromArgs);

		try {
			switch (action) {
				case "start":
					if (args.length != 2) {
						usage();
						return;
					}
					if (!isProcessAvailable()) {
						startProcess();
					}
					else {
						BasicLogger.log("Process already running.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
					}
					break;
				case "stop":
					if (args.length != 2) {
						usage();
						return;
					}
					if (isProcessAvailable()) {
						stopProcess();
					}
					else {
						BasicLogger.log("Process not running. Nothing to do.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
					}
					break;
				case "restart":
					if (args.length != 2) {
						usage();
						return;
					}
					if (isProcessAvailable()) {
						restartProcess();
					}
					else {
						BasicLogger.log("Process not running yet. Starting it.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
						startProcess();
					}
					break;
				case "loadperso":
					if (args.length != 2) {
						usage();
						return;
					}
					loadPerso(params);
					break;
				case "sendapdu":
					if (args.length != 2) {
						usage();
						return;
					}
					sendApdu(params);
					break;
				case "reset":
					if (args.length != 1) {
						usage();
						return;
					}
					reset();
					break;
				case "help":
					usage();
					break;
				default:
					BasicLogger.log("Invalid command: " + action, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
					usage();
			}
		}
		catch (Exception e) {
			BasicLogger.logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}
	}

	public static void main(String[] args)
	{
		BasicLogger.log("Start PersoSimController (main)...", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		PersoSimController controller = new PersoSimController();
		controller.doWork(args);
	}
}
