package de.persosim.simulator.adapter.socket.ui.parts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Shell;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import org.globaltester.clverify.preferences.PreferenceConstants;

/**
 * Tests the CL Verify configuration panel's "Check": the connection to CL Verify, the response server
 * socket (always) and the tracing socket (only while "Open tracing socket" is ticked). The three checks
 * are independent, so every combination of colours can occur.
 */
public class ConfigCLVerifyACompositeTest extends SwtTestSupport {

	private static final String LOCALHOST = "127.0.0.1";
	/** Longer than the message timeout, so an auto-hide would have happened by then. */
	private static final long BEYOND_TIMEOUT_MS = 6000;

	private Shell shell;
	private ConfigCLVerifyAComposite panel;
	private int commandPort;
	private int responsePort;

	@BeforeClass
	public static void installPreferences() {
		TestPreferences.install();
	}

	@Before
	public void setUp() throws IOException {
		commandPort = freePort();
		responsePort = freePort();
		TestPreferences.store(PreferenceConstants.CL_VERIFY_ADDRESS, LOCALHOST);
		TestPreferences.store(PreferenceConstants.CL_VERIFY_COMMAND_PORT, Integer.toString(commandPort));
		TestPreferences.store(PreferenceConstants.CL_VERIFY_RESPONSE_SERVER_PORT, Integer.toString(responsePort));
		shell = new Shell(display);
		shell.setLayout(new GridLayout(1, false));
		// doUpdateAlways = false: no writing back to the preferences (and no Activator) while testing.
		panel = new ConfigCLVerifyAComposite(shell, SWT.NONE, false);
		panel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		shell.setSize(900, 700);
		shell.open();
		pump();
		setTracingSocket(false);
	}

	@After
	public void tearDown() {
		if (shell != null && !shell.isDisposed()) {
			shell.dispose();
		}
		pump();
	}

	/** Without the tracing socket exactly two checks run: the connection and the response server. */
	@Test
	public void testWithoutTheTracingSocketOnlyTwoResults() {
		assertFalse("nothing is listening, so the technology is not ready", panel.checkTechnology(false));

		List<String> rows = messageRows(panel);
		assertEquals("expected connection + response server: " + rows, 2, rows.size());
		assertTrue("the connection has to be reported red: " + rows,
				rows.get(0).equals("RED Cannot connect to " + LOCALHOST + ":" + commandPort + "."));
		assertEquals("GREEN Response server socket " + responsePort + " can be opened.", rows.get(1));
	}

	/** With the tracing socket switched on its result is added as a third row. */
	@Test
	public void testWithTheTracingSocketThreeResults() {
		setTracingSocket(true);

		panel.checkTechnology(false);

		List<String> rows = messageRows(panel);
		assertEquals("expected a third row for the tracing socket: " + rows, 3, rows.size());
		assertTrue("the tracing row has to name its port: " + rows, rows.get(2).contains("Tracing socket "));
	}

	/** A reachable CL Verify with free ports passes: everything green, technology ready. */
	@Test
	public void testAReachableClVerifyPassesTheCheck() throws IOException {
		try (ServerSocket clVerify = new ServerSocket(commandPort)) {
			assertTrue(panel.checkTechnology(false));

			List<String> rows = messageRows(panel);
			assertEquals("GREEN Connection can be established.", rows.get(0));
			assertEquals("GREEN Response server socket " + responsePort + " can be opened.", rows.get(1));
		}
	}

	/** The checks are independent: a reachable CL Verify with an occupied response port fails. */
	@Test
	public void testAnOccupiedResponsePortFailsTheCheckOnItsOwn() throws IOException {
		try (ServerSocket clVerify = new ServerSocket(commandPort);
				ServerSocket blocker = new ServerSocket(responsePort)) {
			assertFalse(panel.checkTechnology(false));

			List<String> rows = messageRows(panel);
			assertEquals("GREEN Connection can be established.", rows.get(0));
			assertEquals("RED Response server socket " + responsePort + " cannot be opened.", rows.get(1));
		}
	}

	/** The wizard relies on failed results staying visible. They do not disappear after 5 s. */
	@Test
	public void testFailedResultsStayVisibleWhenAsked() {
		assertFalse(panel.checkTechnology(true));

		pump(BEYOND_TIMEOUT_MS);

		// Asserted by content, not by counting: which of the three checks fail depends on the machine (a
		// port may be taken), and the panel may show a field validation row as well.
		List<String> rows = messageRows(panel);
		assertTrue("the failed connection is no longer shown: " + rows,
				rows.stream().anyMatch(row -> row.startsWith("RED Cannot connect to")));
	}

	/** A passed check disappears again, even when the caller allowed failures to stay. */
	@Test
	public void testPassedResultsDisappearAgain() throws IOException {
		try (ServerSocket clVerify = new ServerSocket(commandPort)) {
			assertTrue(panel.checkTechnology(true));

			pump(BEYOND_TIMEOUT_MS);

			// Again by content: no status row of the three checks may be left.
			List<String> rows = messageRows(panel);
			assertTrue("a result of the checks is still shown: " + rows, rows.stream().noneMatch(
					row -> row.contains("Connection can") || row.contains("Response server socket")
							|| row.contains("Tracing socket")));
		}
	}

	/** Ticks or unticks "Open tracing socket", which decides whether that check runs at all. */
	private void setTracingSocket(boolean enabled) {
		Button checkbox = button(panel, "Open tracing socket");
		checkbox.setSelection(enabled);
		pump();
	}

	/** @return a port nobody listens on (taken and released again) */
	private static int freePort() throws IOException {
		try (ServerSocket socket = new ServerSocket(0)) {
			return socket.getLocalPort();
		}
	}
}
