package de.persosim.simulator.controller;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.ProcessBuilder.Redirect;
import java.util.List;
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
	private static final String SERVICE_NOT_RUNNING = "PersoSim Service is not running. No response.";
	/**
	 * The result code with which the remote control's {@code loadPerso} says that what was named is no profile
	 * file (it does not exist, is a directory or no valid path) - {@code PersoSimRemoteControlImpl
	 * .RESULT_NO_SUCH_FILE}, repeated here because the controller only knows the generated client.
	 */
	static final int RESULT_NO_SUCH_FILE = 2;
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
		}

		// A caller without arguments is answered like one with an empty command line, with the usage information,
		// so the call is not silently ignored.
		return exitCode(new PersoSimController().doWork(args));
	}

	/**
	 * What this application hands back to whoever started it, so a script can tell a failed command from a
	 * successful one.
	 * <p>
	 * The outcome of a remote call comes from the result code the remote control returns for every call
	 * ({@code PersoSimRemoteControlResult.getResultCode()}). Equinox turns a returned {@link Integer} into the
	 * process' exit code.
	 * <p>
	 * What is not a failure: any misuse of the command line (no arguments at all, a known
	 * command with the wrong number of arguments, an unknown command), just like {@code help}. Each of them shows
	 * the usage information and attempts nothing, so nothing failed, and the Eclipse launcher, which reports every
	 * non-zero exit code (in a message box where it has no console), stays quiet for every mistyped call.
	 * <p>
	 * {@code 1} is reserved for the case the caller's error report is meant for, where the controller tried and got
	 * nowhere: a failed start, an unsuccessful service call, an exception. A PersoSim that is not running is not
	 * one of them either. The log says so.
	 *
	 * <p>
	 * A failure keeps its exit code, but the launcher reports nothing about it: for every exit
	 * code but 0 the Eclipse launcher prints a block of its own ("PersoSimController: JVM terminated. Exit code=1"
	 * resp. "Java was started but returned exit code=1" plus the whole command line of the JVM) on the console, or
	 * in a message box where there is none. What went wrong is already in the controller's own log lines above it.
	 * The launcher prints that block only where the application handed it no "exit data". An empty exit
	 * data makes it print nothing at all ({@code eclipse.c} shows the message only
	 * {@code if (_tcslen(errorMsg) > 0)}). Equinox's launcher {@code Main.setExitData} hands over the system
	 * property {@value #PROP_EXITDATA} whenever it is set, so this sets it empty. With the shipped builds on Linux
	 * (the launcher runs the JVM as a child) and Windows (JVM in-process), both end with exit code 1 and the
	 * controller's error lines, without the launcher's block. macOS uses the same launcher code but was not tested.
	 *
	 * @param success whether the command did what it was asked to do
	 * @return {@code 0} on success, {@code 1} otherwise
	 */
	static Object exitCode(boolean success)
	{
		if (success) {
			return IApplication.EXIT_OK;
		}
		System.setProperty(PROP_EXITDATA, "");
		return Integer.valueOf(1);
	}

	/** The system property whose value the Equinox launcher hands to the native launcher as its exit message. */
	static final String PROP_EXITDATA = "eclipse.exitdata";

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
	private boolean startProcess()
	{
		return startProcess(false);
	}

	/**
	 * Starts the process if not already running.
	 */
	private boolean startProcess(boolean isRestart)
	{
		ProcessBuilder builder = processBuilderFor(params);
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
	private boolean stopProcess()
	{
		boolean killed = killByName(processName);
		if (killed)
			BasicLogger.log("Process stopped: " + processName, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		return killed;
	}

	/**
	 * Restarts the process.
	 * If process not running, only starts it.
	 */
	private boolean restartProcess()
	{
		stopProcess();
		awaitStopped();
		if (!startProcess(true)) {
			// startProcess has already logged why it could not start. Announcing a restart on top of that would
			// contradict it in the next line.
			return false;
		}
		BasicLogger.log("Process restarted: " + processName, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		return true;
	}

	/**
	 * Waits for the stopped process to disappear before the caller starts it again, at most
	 * {@link #STOP_TIMEOUT_MS} ms. See {@link #keepWaitingForStop(boolean, long)} for why.
	 * <p>
	 * In the normal case this costs one check and no waiting at all. The checks are quiet, so the log does not fill
	 * up with the same command line. The wait is logged once.
	 */
	private void awaitStopped()
	{
		if (!isProcessAvailable(false)) {
			return;
		}
		BasicLogger.log("Waiting for " + processName + " to end before starting it again.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		long start = System.currentTimeMillis();
		boolean stillRunning = true;
		while (keepWaitingForStop(stillRunning, System.currentTimeMillis() - start)) {
			try {
				Thread.sleep(STOP_POLL_MS);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				break;
			}
			stillRunning = isProcessAvailable(false);
		}

		if (stillRunning) {
			BasicLogger.log("Process " + processName + " has not ended within " + STOP_TIMEOUT_MS
					+ " ms. Starting it again anyway, but the new instance may find its ports taken.",
					LogLevel.WARN, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}
		else {
			BasicLogger.log("Process ended after " + (System.currentTimeMillis() - start) + " ms.",
					LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}
	}

	/**
	 * Checks if the process is available.
	 *
	 * @return true if process is running, false otherwise
	 */
	private boolean isProcessAvailable()
	{
		return isProcessAvailable(true);
	}

	/**
	 * @param logCommand whether the command being run is written to the log. It is, everywhere except
	 *                   in the wait of {@link #awaitStopped()}, which would otherwise repeat the same
	 *                   line for every check
	 */
	private boolean isProcessAvailable(boolean logCommand)
	{
		try {
			List<String> commandToCheck = checkCommand(os, processName);
			if (commandToCheck.isEmpty()) {
				BasicLogger.log("Unknown operating system: '" + os + "'. Whether " + processName
						+ " is running cannot be told here, so it counts as not running.", LogLevel.WARN, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				return false;
			}

			if (logCommand) {
				BasicLogger.log("OS-specific ('" + os + "') command to check: " + String.join(" ", commandToCheck),
						LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			}
			// The command's arguments are handed over as they are. Runtime.exec(String) would split them on blanks
			// (and is deprecated since JDK 18). Its errors are discarded so they do not fill a pipe nobody reads,
			// and they must not be scanned for the process name either.
			Process checkProc = new ProcessBuilder(commandToCheck).redirectError(Redirect.DISCARD).start();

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
	 * How PersoSim is started: with both of its output streams inherited.
	 * <p>
	 * {@link ProcessBuilder}'s default is {@link Redirect#PIPE}, and this controller exits right after starting the
	 * process, which closes the read end of that pipe: the started PersoSim is killed as soon as it writes more
	 * than the pipe buffer holds. PersoSim normally writes far less than the buffer, so this shows up only where
	 * console output is wanted ({@code -Dde.persosim.consoleErrors=true}, a launch with {@code -consoleLog}, a long
	 * session logging to stdout), and then PersoSim dies silently some time after being started.
	 * <p>
	 * {@code INHERIT} and not {@link Redirect#DISCARD}, because it removes the pipe and still keeps the output
	 * those options exist for. The input stream is left alone: PersoSim reads no standard input, and a pipe nobody
	 * writes to simply reports end of file.
	 *
	 * @param params the full path of the executable to start
	 * @return the process to start
	 */
	static ProcessBuilder processBuilderFor(String params)
	{
		ProcessBuilder builder = new ProcessBuilder(params);
		builder.redirectOutput(Redirect.INHERIT);
		builder.redirectError(Redirect.INHERIT);
		return builder;
	}


	/** How long a stopped process is given to disappear before it is started again. */
	static final long STOP_TIMEOUT_MS = 5000;

	/** How often that is looked at while waiting. */
	static final long STOP_POLL_MS = 200;

	/**
	 * Whether the wait for a stopped process to disappear may go on: as long as it is still there and the time
	 * given has not run out.
	 * <p>
	 * {@code stopProcess} returns as soon as the signal was sent, not when the process is gone: it ends by
	 * {@code SIGTERM} resp. {@code taskkill}, and PersoSim shuts down orderly, which takes a moment. Starting it
	 * again in that moment would leave the new instance without the interfaces whose ports the old one still holds
	 * (9876 for GlobalTester, 8890 for the remote control), and only a line in its log would say so. The new JVM
	 * usually needs seconds to come up while the old one releases its ports in well under a second, so the race is
	 * rare, but it occurs when the old instance is slow to shut down.
	 *
	 * @param stillRunning whether the process is still there
	 * @param waitedMillis how long has been waited so far
	 * @return whether to look again
	 */
	static boolean keepWaitingForStop(boolean stillRunning, long waitedMillis)
	{
		return stillRunning && waitedMillis < STOP_TIMEOUT_MS;
	}

	/**
	 * The command that asks the operating system whether a process of that name is running. It is the
	 * decision alone, so it can be checked for every operating system and not only for the one the test
	 * happens to run on.
	 *
	 * @param os          the operating system, lower case, as {@code os.name} gives it
	 * @param processName the name of the executable, see {@link #processNameFromPath(String)}
	 * @return the command to run, or an empty list for an operating system this controller does not know
	 */
	static List<String> checkCommand(String os, String processName)
	{
		if (os.contains("win")) {
			// Windows: use tasklist and filter by image name
			return List.of("tasklist", "/FI", "IMAGENAME eq " + processName, "/NH");
		}
		if (os.contains("mac") || os.contains("nix") || os.contains("nux")) {
			// Linux/macOS: use pgrep with -x for exact match and -l to list PID and process name
			return List.of("pgrep", "-x", "-l", processName);
		}
		return List.of();
	}

	/**
	 * The command that ends a running process by its name.
	 *
	 * @param os          the operating system, lower case, as {@code os.name} gives it
	 * @param processName the name of the executable
	 * @return the command to run, or an empty list for an operating system this controller does not know
	 */
	static List<String> killCommand(String os, String processName)
	{
		if (os.contains("win")) {
			return List.of("taskkill", "/F", "/IM",
					processName.endsWith(".exe") ? processName : processName + ".exe");
		}
		if (os.contains("nix") || os.contains("nux")) {
			// The group, because the Eclipse launcher may run the JVM as a child process: that child is the
			// application (it holds the ports), and it is not called PersoSim. Killing the launcher alone left the
			// child running and unreachable by name (pgrep found nothing while the ports stayed taken). Whether the
			// JVM is a child depends on the installation: with a bundled JRE the launcher loads libjvm and there is
			// one process, without one it execs java and there are two. The group covers both, and any depth.
			// The price, accepted: the group may hold something else that was meant to survive, in practice only
			// when PersoSim was started in the foreground of a script, since a shell job and a process started by
			// this controller have a group of their own. The alternative (resolve the pid, kill its children, then
			// it) touches only the two processes but needs a strict order, a loop over several instances and a
			// per-platform mechanism: three new ways to fail for a rare risk. Do not replace it without checking
			// the process tree of the installation in question.
			return List.of("killall", "-g", processName);
		}
		if (os.contains("mac")) {
			// BSD's -g takes a process-group id, not a name, and the launcher runs the JVM in its own process there
			// (the reason for -XstartOnFirstThread in the product's vmArgsMac).
			return List.of("killall", processName);
		}
		// The remaining platforms, Solaris and AIX included, get no command: on Solaris killall(1M) sends the
		// signal to *all* processes (it is a shutdown tool), so guessing a command there could take the machine
		// down. The product ships win32, linux and macosx only.
		return List.of();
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
			List<String> commandToKill = killCommand(os, processName);
			if (commandToKill.isEmpty()) {
				BasicLogger.log("Kill by name is not supported on this operating system ('" + os + "').",
						LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				return false;
			}

			// Its output is not used, so both of its streams are discarded. Otherwise they could fill a pipe while
			// waitFor() waits for the process to end.
			Process killProc = new ProcessBuilder(commandToKill).redirectOutput(Redirect.DISCARD)
					.redirectError(Redirect.DISCARD).start();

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

	@SuppressWarnings("java:S1166") // an unreachable remote control is reported with its message only
	private PersoSimRemoteControlService getService()
	{
		PersoSimRemoteControlService service = null;
		try {
			service = new PersoSimRemoteControlService();
		}
		catch (WebServiceException e) {
			// An unreachable remote control is not an error here. It means PersoSim is not running (see
			// reportServiceNotRunning). One line with the reason and no stack: "connection refused" says it all,
			// and the stack would only be noise in front of the plain sentence that follows. A listener-less
			// BasicLogger prints every level, so a second entry at DEBUG would repeat the same text.
			BasicLogger.log(e.getMessage(), LogLevel.WARN, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}
		return service;
	}

	private boolean loadPerso(String fullPathToPersoFile)
	{
		BasicLogger.log("Try calling loadPerso from PersoSimRemoteControl...", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		PersoSimRemoteControlService service = getService();
		if (service == null) {
			return reportServiceNotRunning();
		}
		PersoSimRemoteControl port = service.getPersoSimRemoteControlPort();
		PersoSimRemoteControlResult result = port.loadPerso(fullPathToPersoFile);
		if (result.getResultCode() == RESULT_NO_SUCH_FILE) {
			return reportNoSuchFile(result.getResultMessage());
		}
		logServiceResponse(result.getResultMessage());
		return result.getResultCode() == 0;
	}

	private boolean sendApdu(String apduAsHexString)
	{
		BasicLogger.log("Try calling sendApdu from PersoSimRemoteControl...", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		PersoSimRemoteControlService service = getService();
		if (service == null) {
			return reportServiceNotRunning();
		}
		PersoSimRemoteControl port = service.getPersoSimRemoteControlPort();
		PersoSimRemoteControlResult result = port.sendApdu(apduAsHexString);
		logServiceResponse(result.getResultMessage());
		return result.getResultCode() == 0;
	}

	private boolean reset()
	{
		BasicLogger.log("Try calling reset from PersoSimRemoteControl...", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		PersoSimRemoteControlService service = getService();
		if (service == null) {
			return reportServiceNotRunning();
		}
		PersoSimRemoteControl port = service.getPersoSimRemoteControlPort();
		PersoSimRemoteControlResult result = port.reset();
		logServiceResponse(result.getResultMessage());
		return result.getResultCode() == 0;
	}

	/**
	 * Reports that there is no PersoSim to talk to, and returns that this is no failure of the
	 * command.
	 * <p>
	 * The command attempted nothing: the remote control could not even be reached, which is the same kind of answer
	 * as "there is nothing to stop". Reporting it as a failure would give the command a non-zero exit code, and the
	 * Eclipse launcher repeats every non-zero exit code, as a block of text with the whole argument list or as a
	 * message box where it has no console. The message below is enough for a reader, and it is a {@code WARN} so it
	 * stands out without that block.
	 * <p>
	 * The price: a script cannot tell "the command reached PersoSim" from "PersoSim was not running" by the exit
	 * code. It has to read this line. A command that did reach the remote control and came back with a
	 * failure still returns {@code 1}.
	 *
	 * @return always {@code true}
	 */
	private boolean reportServiceNotRunning()
	{
		BasicLogger.log(SERVICE_NOT_RUNNING, LogLevel.WARN, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		return true;
	}

	/**
	 * Reports a profile file that does not exist, and returns that this is no failure of the
	 * command, so a missing file produces no exit code message from the launcher. Nothing was tried, and PersoSim
	 * and its card are unchanged: it is a wrong argument, which every other wrong call of this controller also
	 * answers with exit code 0. The answer is logged as a {@code WARN}, so it stands out. A profile that exists and
	 * cannot be loaded is still a failure.
	 *
	 * @param response what the remote control answered
	 * @return always {@code true}
	 */
	private boolean reportNoSuchFile(String response)
	{
		BasicLogger.log("Response: '" + response + "'", LogLevel.WARN, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		return true;
	}

	/**
	 * Logs what the remote control answered. Whether it worked is decided by the caller from
	 * {@code PersoSimRemoteControlResult.getResultCode()} - the message alone would have to be read to
	 * be understood.
	 */
	private void logServiceResponse(String response)
	{
		BasicLogger.log("Response: '" + response + "'", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
	}

	private void usage()
	{
		String nameExePrefix = "PersoSimController";
		String nameExe = usageExecutable(os);
		BasicLogger.log("Usage:", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		BasicLogger.log(nameExe + " <start|stop|restart> <fullPathToExecutable>", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\t--> Start, stop or restart PersoSim.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\tExample (Windows): " + nameExe + " start \"C:\\PersoSimDir\\PersoSim.exe\"", LogLevel.INFO,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\tExample (Linux)  : " + nameExePrefix + " stop \"/home/someuser/PersoSimDir/PersoSim\"", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\tExample (MacOS)  : cd /home/someuser/PersoSimDir/PersoSim.app/Contents/Eclipse; ../MacOS/" + nameExePrefix + " restart ../MacOS/PersoSim", LogLevel.INFO,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		BasicLogger.log("or:", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log(nameExe + " loadperso <absolutePathToPersoFile>|<nameOfPredefinedStandardProfile>", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\t--> Load a personalization file into PersoSim.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\t    A standard profile is named by its id, its file name (with or without '.perso'),", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\t    its personalization class or its profile number.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\tExample (Absolute Path, Windows): " + nameExe + " loadperso \"C:\\PersoSimDir\\profiledir\\nPA_02_A-MUSTERMANN.perso\"", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\tExample (Standard Profile)      : " + nameExe + " loadperso nPA_03_J-MUSTERMANN.perso", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("\tExample (by its id)             : " + nameExe + " loadperso nPA_03", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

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

	/**
	 * Executes one command line.
	 *
	 * @param args the command and its argument, may be {@code null} or empty
	 * @return whether the command did what it was asked to do. A failed start, an unsuccessful call of
	 *         the remote control and an exception count as "no", which is the case the caller's error
	 *         report is meant for. Every misuse of the command line counts as "yes": no
	 *         arguments, an unknown command and a wrong argument count all show the usage information
	 *         and attempt nothing, exactly like {@code help}.
	 */
	public boolean doWork(String[] args) {
		if (args == null || args.length == 0) {
			// The usage was requested here, so showing it is no failure, the same as "help". It also keeps the
			// Eclipse launcher quiet: it reports every non-zero exit code, and where it has no console it does so
			// in a message box ("Java was started but returned exit code=1"). The controller has no user interface,
			// and a call that only prints its usage must not open one.
			usage();
			return true;
		}
		String action = args[0].toLowerCase(Locale.ENGLISH);
		setParams(args.length > 1 ? args[1] : null);

		try {
			if (!hasExpectedArgCount(action, args.length)) {
				// A known command with the wrong number of arguments: the usage says what it needs, and nothing was
				// attempted, so this is not reported as a failure either (see above).
				usage();
				return true;
			}
			return execute(action);
		} catch (Exception e) {
			BasicLogger.logException(e.getMessage(), e, LogLevel.ERROR,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return false;
		}
	}

	/** Every command's expected argument count; "help" and unknown commands are not argument-checked. */
	private static boolean hasExpectedArgCount(String action, int argCount) {
		return switch (action) {
			case "start", "stop", "restart", "loadperso", "sendapdu" -> argCount == 2;
			case "reset" -> argCount == 1;
			default -> true;
		};
	}

	private boolean execute(String action) {
		return switch (action) {
			case "start" -> handleStart();
			case "stop" -> handleStop();
			case "restart" -> handleRestart();
			case "loadperso" -> loadPerso(params);
			case "sendapdu" -> sendApdu(params);
			case "reset" -> reset();
			case "help" -> {
				usage();
				yield true;
			}
			default -> {
				// Misuse of the command line, like an empty one or a wrong argument count: the command is named and
				// the usage says what the controller understands. Nothing was attempted, so this is no failure
				// either: the Eclipse launcher reports a non-zero exit code, and that report is meant for the case
				// where nothing works at all, not for a mistyped command.
				BasicLogger.log("Invalid command: " + action, LogLevel.ERROR,
						new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				usage();
				yield true;
			}
		};
	}

	private boolean handleStart() {
		if (isProcessAvailable()) {
			BasicLogger.log("Process already running.", LogLevel.INFO,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return true;
		}
		return startProcess();
	}

	private boolean handleStop() {
		if (!isProcessAvailable()) {
			BasicLogger.log("Process not running. Nothing to do.", LogLevel.INFO,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return true;
		}
		return stopProcess();
	}

	private boolean handleRestart() {
		if (isProcessAvailable()) {
			return restartProcess();
		}
		BasicLogger.log("Process not running yet. Starting it.", LogLevel.INFO,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		return startProcess();
	}

	public static void main(String[] args)
	{
		BasicLogger.log("Start PersoSimController (main)...", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		PersoSimController controller = new PersoSimController();
		// The same outcome the OSGi application hands back, so both entry points can be used in a script.
		System.exit(controller.doWork(args) ? 0 : 1);
	}
}
