package de.persosim.simulator.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.lang.ProcessBuilder.Redirect;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.eclipse.equinox.app.IApplication;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

/**
 * The controller on its own: the decisions it takes, and what each command line makes it do.
 * <p>
 * Two things make this testable without a running PersoSim. The operating-system commands are pure
 * functions of ({@code os}, process name), so every platform can be checked here, including the Windows
 * and macOS branches a release depends on but which cannot be run in this checkout. And everything the
 * controller does ends in the log ({@link LogCapture}), so driving
 * {@link PersoSimController#doWork(String[])} and reading the log gives the view the user has.
 * <p>
 * The commands that touch the operating system are driven against a path that cannot exist, so
 * {@code isProcessAvailable} answers "not running" and nothing is killed. The kill path is not
 * exercised: on Linux it is {@code killall -g}, which ends the whole process group of what it
 * finds, and started from this JVM that would be the JVM's own group.
 */
public class PersoSimControllerTest {

	/** A path that names no executable, so starting it fails and no process is found for it. */
	private static final String MISSING_EXECUTABLE = Path.of(System.getProperty("java.io.tmpdir"),
			"persosim-controller-test-does-not-exist").toAbsolutePath().toString();

	/** The port the SOAP service of a running PersoSim listens on. */
	private static final int SOAP_PORT = 8890;

	private LogCapture log;

	@Before
	public void captureTheLog() {
		log = LogCapture.install();
	}

	@After
	public void releaseTheLog() {
		log.uninstall();
	}

	// ---------------------------------------------------------------- the decisions

	/** Which executable the usage information names. On Windows the controller ships as a console build. */
	@Test
	public void testTheExecutableNameOfTheUsageInformation() {
		assertEquals("PersoSimControllerc.exe", PersoSimController.usageExecutable("windows 11"));
		assertEquals("PersoSimController", PersoSimController.usageExecutable("linux"));
		assertEquals("PersoSimController", PersoSimController.usageExecutable("mac os x"));
	}

	/** The process name is the last element of the path, whichever separator the path uses. */
	@Test
	public void testTheProcessNameIsTheLastPathElement() {
		assertEquals("PersoSim.exe", PersoSimController.processNameFromPath("C:\\PersoSimDir\\PersoSim.exe"));
		assertEquals("PersoSim", PersoSimController.processNameFromPath("/home/someuser/PersoSimDir/PersoSim"));
		assertEquals("PersoSim", PersoSimController.processNameFromPath("C:/PersoSimDir/PersoSim"));
		assertEquals("a name without a path is the name itself", "PersoSim",
				PersoSimController.processNameFromPath("PersoSim"));
		assertEquals("a path ending in a separator has no last element", "/home/someuser/dir/",
				PersoSimController.processNameFromPath("/home/someuser/dir/"));
	}

	/**
	 * How the controller asks the operating system whether PersoSim is running. The command is a list
	 * of arguments, not a line: {@code Runtime.exec(String)} would split it on blanks (the Windows filter
	 * survived that only because the quotes happened to land back where they were), and it is deprecated
	 * since JDK 18.
	 */
	@Test
	public void testTheCommandThatChecksWhetherTheProcessRuns() {
		assertEquals(List.of("tasklist", "/FI", "IMAGENAME eq PersoSim.exe", "/NH"),
				PersoSimController.checkCommand("windows 11", "PersoSim.exe"));
		assertEquals(List.of("pgrep", "-x", "-l", "PersoSim"),
				PersoSimController.checkCommand("linux", "PersoSim"));
		assertEquals(List.of("pgrep", "-x", "-l", "PersoSim"),
				PersoSimController.checkCommand("mac os x", "PersoSim"));
		assertEquals("an operating system the controller does not know has no command", Collections.emptyList(),
				PersoSimController.checkCommand("plan 9", "PersoSim"));
		assertEquals("the names are matched on 'win', 'mac', 'nix' and 'nux', so Solaris is not recognised", Collections.emptyList(),
				PersoSimController.checkCommand("sunos", "PersoSim"));
		assertEquals("the names are matched on 'win', 'mac', 'nix' and 'nux', so AIX is not recognised", Collections.emptyList(),
				PersoSimController.checkCommand("aix", "PersoSim"));
	}

	/**
	 * How it ends the process, and that Windows gets the {@code .exe} it needs.
	 * <p>
	 * Solaris and AIX get no command: Solaris' {@code killall(1M)} sends the signal to all
	 * processes (it is a shutdown tool), so a guessed command there could take the machine down. The
	 * product ships win32, linux and macosx only.
	 */
	@Test
	public void testTheCommandThatEndsTheProcess() {
		assertEquals(List.of("taskkill", "/F", "/IM", "PersoSim.exe"),
				PersoSimController.killCommand("windows 11", "PersoSim.exe"));
		assertEquals("a name without the suffix gets it, taskkill needs the image name",
				List.of("taskkill", "/F", "/IM", "PersoSim.exe"),
				PersoSimController.killCommand("windows 11", "PersoSim"));
		assertEquals("the group, because the launcher may run the JVM as a child process",
				List.of("killall", "-g", "PersoSim"), PersoSimController.killCommand("linux", "PersoSim"));
		assertEquals("macOS is the one that does not kill the whole process group",
				List.of("killall", "PersoSim"), PersoSimController.killCommand("mac os x", "PersoSim"));

		assertEquals("an operating system the controller does not know has no command", Collections.emptyList(),
				PersoSimController.killCommand("plan 9", "PersoSim"));
		assertEquals("Solaris gets none because its killall kills every process", Collections.emptyList(),
				PersoSimController.killCommand("sunos", "PersoSim"));
		assertEquals("AIX gets none", Collections.emptyList(),
				PersoSimController.killCommand("aix", "PersoSim"));
	}

	/**
	 * The started PersoSim keeps its own console: both output streams are inherited,
	 * not piped.
	 * <p>
	 * {@link ProcessBuilder}'s default is {@code PIPE}, and the controller exits right after starting
	 * the process, which closes the read end. The started PersoSim is then killed as soon as it writes
	 * more than the pipe buffer holds. With {@code INHERIT} it survives and every line reaches the
	 * inherited stream. A test cannot show that without a second JVM, so this test pins the setting.
	 */
	@Test
	public void testTheStartedProcessKeepsItsOwnConsole() {
		ProcessBuilder builder = PersoSimController.processBuilderFor(MISSING_EXECUTABLE);

		assertEquals("the started process must not write into a pipe nobody reads", Redirect.INHERIT,
				builder.redirectOutput());
		assertEquals("the same for its errors", Redirect.INHERIT, builder.redirectError());
		assertEquals("standard input is left alone because PersoSim reads none", Redirect.PIPE,
				builder.redirectInput());
		assertEquals("the executable to start is the one that was asked for", List.of(MISSING_EXECUTABLE),
				builder.command());
	}

	/**
	 * How long a stopped process is waited for before {@code restart} starts it again.
	 * <p>
	 * {@code stopProcess} returns when the signal was sent, not when the process is gone: PersoSim ends
	 * on {@code SIGTERM} and shuts down orderly, which takes a moment. Starting it again in that moment
	 * would leave the new instance without the interfaces whose ports the old one still holds (9876 and
	 * 8890), and only a line in its log would say so. The new JVM needs seconds to come up while the old
	 * one releases its ports in well under a second, so the race is rare, but it exists.
	 */
	@Test
	public void testHowLongAStoppedProcessIsWaitedFor() {
		assertTrue("a process that is still there is waited for",
				PersoSimController.keepWaitingForStop(true, 0));
		assertTrue("and until the time given has run out",
				PersoSimController.keepWaitingForStop(true, PersoSimController.STOP_TIMEOUT_MS - 1));

		assertFalse("a process that is gone is not waited for",
				PersoSimController.keepWaitingForStop(false, 0));
		assertFalse("nor is one that is gone after a while",
				PersoSimController.keepWaitingForStop(false, PersoSimController.STOP_TIMEOUT_MS - 1));
		assertFalse("the deadline ends the waiting whatever the process does",
				PersoSimController.keepWaitingForStop(true, PersoSimController.STOP_TIMEOUT_MS));
		assertFalse(PersoSimController.keepWaitingForStop(true, 10 * PersoSimController.STOP_TIMEOUT_MS));

		assertTrue("the process is looked at several times within the deadline",
				PersoSimController.STOP_POLL_MS * 5 <= PersoSimController.STOP_TIMEOUT_MS);
	}

	/** Which line of the check command's output counts as "the process is running". */
	@Test
	public void testWhichOutputLineNamesTheProcess() {
		assertTrue(PersoSimController.namesProcess("4711 PersoSim", "PersoSim"));
		assertTrue("tasklist pads its columns", PersoSimController.namesProcess(
				"PersoSim.exe                  4711 Console                    1     52.000 K", "PersoSim.exe"));
		assertFalse("a blank line names nothing", PersoSimController.namesProcess("   ", "PersoSim"));
		assertFalse("an empty line names nothing", PersoSimController.namesProcess("", "PersoSim"));
		assertFalse("tasklist says so in words when it found nothing",
				PersoSimController.namesProcess("INFO: No tasks are running which match the specified criteria.",
						"PersoSim.exe"));
		assertFalse("the message is in the language of the system, so the rule looks for the"
				+ " process name, not for a wording",
				PersoSimController.namesProcess(
						"INFORMATION: Es werden keine Aufgaben mit den angegebenen Kriterien ausgeführt.",
						"PersoSim.exe"));
		assertFalse(PersoSimController.namesProcess("4711 SomethingElse", "PersoSim"));
	}

	/**
	 * What the outcome becomes for whoever started the controller. If it were always
	 * {@link IApplication#EXIT_OK}, a script could not tell a failed {@code loadperso} from a successful
	 * one: the outcome would only be in the log, and the result code the remote control returns for
	 * every call would go unused.
	 */
	@Test
	public void testTheOutcomeBecomesTheExitCode() {
		String before = System.getProperty(PersoSimController.PROP_EXITDATA);
		try {
			System.clearProperty(PersoSimController.PROP_EXITDATA);
			assertEquals(IApplication.EXIT_OK, PersoSimController.exitCode(true));
			assertEquals("a success hands the launcher nothing", null,
					System.getProperty(PersoSimController.PROP_EXITDATA));

			assertEquals(Integer.valueOf(1), PersoSimController.exitCode(false));
			// Empty exit data: the launcher passes the exit code on and prints nothing of its own.
			assertEquals("a failure must silence the launcher's report", "",
					System.getProperty(PersoSimController.PROP_EXITDATA));
		} finally {
			if (before == null) {
				System.clearProperty(PersoSimController.PROP_EXITDATA);
			} else {
				System.setProperty(PersoSimController.PROP_EXITDATA, before);
			}
		}
	}

	/**
	 * Which command lines end in a non-zero exit code. The caller reports that code back, as a window
	 * where the launcher has no console. Only a command that tried and failed gets one. Every misuse of
	 * the command line shows the usage and counts as a success.
	 */
	@Test
	public void testWhichCommandLinesCountAsAFailure() {
		assertTrue("no arguments", new PersoSimController().doWork(new String[0]));
		assertTrue("a null argument list", new PersoSimController().doWork(null));
		assertTrue("help", new PersoSimController().doWork(new String[] { "help" }));
		assertTrue("a known command with too few arguments",
				new PersoSimController().doWork(new String[] { "start" }));
		assertTrue("nothing to stop", new PersoSimController().doWork(new String[] { "stop", MISSING_EXECUTABLE }));
		assertTrue("an unknown command is misuse, not a failure",
				new PersoSimController().doWork(new String[] { "frobnicate", "x" }));

		assertFalse("an executable that cannot be started",
				new PersoSimController().doWork(new String[] { "start", MISSING_EXECUTABLE }));

		// A remote command without a PersoSim to talk to is no failure either. See
		// testWithoutARunningServiceTheRemoteCommandsReportIt, which needs the port to be free.
		if (!somethingListensOnSoapPort()) {
			assertTrue("reset without a running PersoSim", new PersoSimController().doWork(new String[] { "reset" }));
		}
	}

	// ---------------------------------------------------------------- the command line

	/**
	 * Without arguments the controller explains itself and does nothing else. This is no failure: nothing
	 * was attempted, and a non-zero exit code would make the Eclipse launcher report it, in a message box
	 * wherever it has no console to write to.
	 */
	@Test
	public void testWithoutArgumentsTheUsageIsShown() {
		assertTrue("showing the usage is not a failure", new PersoSimController().doWork(new String[0]));
		assertTrue("no usage information was shown: " + log.all(), log.logged("Usage:"));

		log.clear();
		assertTrue("a null argument list is answered the same way", new PersoSimController().doWork(null));
		assertTrue("a null argument list must be answered like an empty one: " + log.all(), log.logged("Usage:"));
	}

	/**
	 * An unknown command is reported by name, and the usage information follows. It is misuse of the
	 * command line, not a failure: nothing was attempted, so the caller gets a zero exit code and the
	 * Eclipse launcher has nothing to report. A mistyped command must end in the usage, not in an error
	 * window.
	 */
	@Test
	public void testAnUnknownCommandIsReported() {
		assertTrue("an unknown command is misuse and shows the usage, it is not a failure",
				new PersoSimController().doWork(new String[] { "frobnicate", "something" }));
		assertTrue("the invalid command was not named: " + log.all(), log.logged("Invalid command: frobnicate"));
		assertTrue(log.logged("Usage:"));
	}

	/**
	 * The rule for every wrong call, whatever its shape: the usage information is shown and the call is no
	 * failure. A user who does not know the command line gets the command line, never an error report. That
	 * report is reserved for the case where the controller tried something and failed.
	 */
	@Test
	public void testEveryMisuseOfTheCommandLineShowsTheUsage() {
		List<String[]> misuse = new ArrayList<>(List.of( //
				new String[0], //
				new String[] { "frobnicate" }, //
				new String[] { "frobnicate", "with an argument" }, //
				new String[] { "start" }, //
				new String[] { "stop" }, //
				new String[] { "restart" }, //
				new String[] { "loadperso" }, //
				new String[] { "sendapdu" }, //
				new String[] { "reset", "one argument too many" }));
		misuse.add(null);

		for (String[] args : misuse) {
			log.clear();
			String what = args == null ? "a null argument list" : args.length + " argument(s): " + String.join(" ", args);
			assertTrue(what + " was reported as a failure although nothing was attempted",
					new PersoSimController().doWork(args));
			assertTrue(what + " showed no usage information: " + log.all(), log.logged("Usage:"));
		}
	}

	/** {@code help} is the explicit command for showing the usage information. */
	@Test
	public void testHelpShowsTheUsage() {
		assertTrue("showing the usage information on request is what was asked for",
				new PersoSimController().doWork(new String[] { "help" }));
		assertTrue(log.logged("Usage:"));
		assertFalse("help is a known command", log.logged("Invalid command"));
	}

	/** The command is written as the user wrote it, but the action itself is not case-sensitive. */
	@Test
	public void testTheCommandIsRecognisedWhateverItsCase() {
		assertTrue(new PersoSimController().doWork(new String[] { "HELP" }));
		assertTrue(log.logged("Usage:"));
		assertFalse("HELP is the same command as help: " + log.all(), log.logged("Invalid command"));
	}

	/**
	 * A wrong number of arguments shows the usage information and does nothing else: no process is
	 * started, no service is called. Like an empty command line it is not reported as a failure, because
	 * nothing was attempted.
	 */
	@Test
	public void testAWrongNumberOfArgumentsDoesNothingElse() {
		for (String[] args : List.of( //
				new String[] { "start" }, //
				new String[] { "stop" }, //
				new String[] { "restart" }, //
				new String[] { "loadperso" }, //
				new String[] { "sendapdu" }, //
				new String[] { "reset", "one argument too many" })) {
			log.clear();
			boolean success = new PersoSimController().doWork(args);
			String what = args[0] + " with " + args.length + " argument(s)";
			assertTrue(what + " was reported as a failure although nothing was attempted", success);
			assertTrue(what + " showed no usage information: " + log.all(), log.logged("Usage:"));
			assertFalse(what + " did something: " + log.all(), log.logged("Process started"));
			assertFalse(what + " did something: " + log.all(), log.logged("Process stopped"));
			assertFalse(what + " called the service: " + log.all(), log.logged("Try calling"));
		}
	}

	/** Stopping a process that is not running is not an error, because there is nothing to do. */
	@Test
	public void testStoppingAProcessThatIsNotRunning() {
		assertTrue("nothing to stop is not a failure",
				new PersoSimController().doWork(new String[] { "stop", MISSING_EXECUTABLE }));
		assertTrue("the controller did not report that nothing runs: " + log.all(),
				log.logged("Process not running. Nothing to do."));
		assertFalse("nothing must be killed here: " + log.all(), log.logged("Process stopped"));
	}

	/** An executable that cannot be started is reported by name instead of throwing. */
	@Test
	public void testStartingAnExecutableThatDoesNotExist() {
		assertFalse("a start that failed must not be reported as a success",
				new PersoSimController().doWork(new String[] { "start", MISSING_EXECUTABLE }));
		assertTrue("the failed start was not reported: " + log.all(),
				log.logged("Process could not be started: persosim-controller-test-does-not-exist"));
		assertFalse(log.logged("Process started:"));
	}

	/** Restarting something that is not running yet starts it, as the command promises. */
	@Test
	public void testRestartingWhenNothingRunsStartsIt() {
		assertFalse("the start it falls back to fails here, so the command failed",
				new PersoSimController().doWork(new String[] { "restart", MISSING_EXECUTABLE }));
		assertTrue("the controller did not say that it starts instead: " + log.all(),
				log.logged("Process not running yet. Starting it."));
		assertFalse("nothing may be killed when nothing runs: " + log.all(), log.logged("Process stopped"));
	}

	/**
	 * Without a running PersoSim the three remote commands log that there is no service and do
	 * not report a failure, so no exit code makes the Eclipse launcher repeat it. The SOAP
	 * client cannot even be created, and that is all the controller can tell from here.
	 */
	@Test
	public void testWithoutARunningServiceTheRemoteCommandsReportIt() {
		Assume.assumeFalse("something is listening on port " + SOAP_PORT + ", so PersoSim may be running",
				somethingListensOnSoapPort());

		for (String[] args : List.of( //
				new String[] { "reset" }, //
				new String[] { "loadperso", "/tmp/whatever.perso" }, //
				new String[] { "sendapdu", "00A4020C023F00" })) {
			log.clear();
			assertTrue(args[0] + " must not be reported as a failure: nothing was attempted because PersoSim is "
					+ "not running, and the Eclipse launcher repeats a non-zero exit code",
					new PersoSimController().doWork(args));
			assertTrue(args[0] + " did not report the missing service: " + log.all(),
					log.logged("PersoSim Service is not running."));
			assertFalse(args[0] + " reported a response although there is no service: " + log.all(),
					log.logged("Response: "));
		}
	}

	/** @return whether a server is listening on the SOAP port, i.e. whether a PersoSim may be running */
	static boolean somethingListensOnSoapPort() {
		try (Socket socket = new Socket()) {
			socket.connect(new InetSocketAddress("localhost", SOAP_PORT), 500);
			return true;
		}
		catch (IOException e) {
			return false;
		}
	}
}
