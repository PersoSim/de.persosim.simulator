package de.persosim.simulator.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Path;
import java.util.List;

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

	/** How the controller asks the operating system whether PersoSim is running. */
	@Test
	public void testTheCommandThatChecksWhetherTheProcessRuns() {
		assertEquals("tasklist /FI \"IMAGENAME eq PersoSim.exe\" /NH",
				PersoSimController.checkCommand("windows 11", "PersoSim.exe"));
		assertEquals("pgrep -x -l PersoSim", PersoSimController.checkCommand("linux", "PersoSim"));
		assertEquals("pgrep -x -l PersoSim", PersoSimController.checkCommand("mac os x", "PersoSim"));
		assertNull("an operating system the controller does not know has no command",
				PersoSimController.checkCommand("plan 9", "PersoSim"));
		assertNull("the names are matched on 'win', 'mac', 'nix' and 'nux', so Solaris is not recognised",
				PersoSimController.checkCommand("sunos", "PersoSim"));
		assertNull("nor is AIX", PersoSimController.checkCommand("aix", "PersoSim"));
	}

	/** How it ends the process, and that Windows gets the {@code .exe} it needs. */
	@Test
	public void testTheCommandThatEndsTheProcess() {
		assertEquals("taskkill /F /IM PersoSim.exe", PersoSimController.killCommand("windows 11", "PersoSim.exe"));
		assertEquals("a name without the suffix gets it, taskkill needs the image name",
				"taskkill /F /IM PersoSim.exe", PersoSimController.killCommand("windows 11", "PersoSim"));
		assertEquals("killall -g PersoSim", PersoSimController.killCommand("linux", "PersoSim"));
		assertEquals("macOS is the one that does not kill the whole process group", "killall PersoSim",
				PersoSimController.killCommand("mac os x", "PersoSim"));
		assertNull(PersoSimController.killCommand("plan 9", "PersoSim"));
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
		assertFalse(PersoSimController.namesProcess("4711 SomethingElse", "PersoSim"));
	}

	// ---------------------------------------------------------------- the command line

	/** Without arguments the controller explains itself and does nothing else. */
	@Test
	public void testWithoutArgumentsTheUsageIsShown() {
		new PersoSimController().doWork(new String[0]);
		assertTrue("no usage information was shown: " + log.all(), log.logged("Usage:"));

		log.clear();
		new PersoSimController().doWork(null);
		assertTrue("a null argument list must be answered like an empty one: " + log.all(), log.logged("Usage:"));
	}

	/** An unknown command is reported by name, and the usage information follows. */
	@Test
	public void testAnUnknownCommandIsReported() {
		new PersoSimController().doWork(new String[] { "frobnicate", "something" });
		assertTrue("the invalid command was not named: " + log.all(), log.logged("Invalid command: frobnicate"));
		assertTrue(log.logged("Usage:"));
	}

	/** {@code help} is the explicit command for showing the usage information. */
	@Test
	public void testHelpShowsTheUsage() {
		new PersoSimController().doWork(new String[] { "help" });
		assertTrue(log.logged("Usage:"));
		assertFalse("help is a known command", log.logged("Invalid command"));
	}

	/** The command is written as the user wrote it, but the action itself is not case-sensitive. */
	@Test
	public void testTheCommandIsRecognisedWhateverItsCase() {
		new PersoSimController().doWork(new String[] { "HELP" });
		assertTrue(log.logged("Usage:"));
		assertFalse("HELP is the same command as help: " + log.all(), log.logged("Invalid command"));
	}

	/**
	 * A wrong number of arguments shows the usage information and does nothing else: no process is
	 * started, no service is called.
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
			new PersoSimController().doWork(args);
			String what = args[0] + " with " + args.length + " argument(s)";
			assertTrue(what + " showed no usage information: " + log.all(), log.logged("Usage:"));
			assertFalse(what + " did something: " + log.all(), log.logged("Process started"));
			assertFalse(what + " did something: " + log.all(), log.logged("Process stopped"));
			assertFalse(what + " called the service: " + log.all(), log.logged("Try calling"));
		}
	}

	/** Stopping a process that is not running is not an error, because there is nothing to do. */
	@Test
	public void testStoppingAProcessThatIsNotRunning() {
		new PersoSimController().doWork(new String[] { "stop", MISSING_EXECUTABLE });
		assertTrue("the controller did not report that nothing runs: " + log.all(),
				log.logged("Process not running. Nothing to do."));
		assertFalse("nothing must be killed here: " + log.all(), log.logged("Process stopped"));
	}

	/** An executable that cannot be started is reported by name instead of throwing. */
	@Test
	public void testStartingAnExecutableThatDoesNotExist() {
		new PersoSimController().doWork(new String[] { "start", MISSING_EXECUTABLE });
		assertTrue("the failed start was not reported: " + log.all(),
				log.logged("Process could not be started: persosim-controller-test-does-not-exist"));
		assertFalse(log.logged("Process started:"));
	}

	/** Restarting something that is not running yet starts it, as the command promises. */
	@Test
	public void testRestartingWhenNothingRunsStartsIt() {
		new PersoSimController().doWork(new String[] { "restart", MISSING_EXECUTABLE });
		assertTrue("the controller did not say that it starts instead: " + log.all(),
				log.logged("Process not running yet. Starting it."));
		assertFalse("nothing may be killed when nothing runs: " + log.all(), log.logged("Process stopped"));
	}

	/**
	 * Without a running PersoSim the three remote commands report that and do not fail: the SOAP client
	 * cannot even be created, and that is all the controller can tell from here.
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
			new PersoSimController().doWork(args);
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
