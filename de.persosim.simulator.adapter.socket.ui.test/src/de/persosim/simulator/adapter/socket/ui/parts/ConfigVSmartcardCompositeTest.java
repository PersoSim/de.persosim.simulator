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
import org.eclipse.swt.widgets.Text;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import de.persosim.simulator.adapter.socket.ui.PreferenceConstants;

/**
 * Tests the vsmartcard configuration panel: the "Check" button in the port row and what its check reports.
 * vsmartcard listens on that port, so its availability is the only hard precondition.
 */
public class ConfigVSmartcardCompositeTest extends SwtTestSupport {

	/** Longer than the message timeout, so an auto-hide would have happened by then. */
	private static final long BEYOND_TIMEOUT_MS = 6000;
	/** Pixels a widget's reported size may exceed what is painted (SWT counts the border trim). */
	private static final int TRIM_TOLERANCE = 8;

	private Shell shell;
	private ConfigVSmartcardComposite panel;
	private Text portField;
	private int freePort;

	@BeforeClass
	public static void installPreferences() {
		TestPreferences.install();
	}

	@Before
	public void setUp() throws IOException {
		try (ServerSocket probe = new ServerSocket(0)) {
			freePort = probe.getLocalPort();
		}
		TestPreferences.store(PreferenceConstants.VSMARTCARD_PORT, Integer.toString(freePort));
		shell = new Shell(display);
		shell.setLayout(new GridLayout(1, false));
		panel = new ConfigVSmartcardComposite(shell, SWT.NONE);
		panel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		shell.setSize(900, 600);
		shell.open();
		pump();
		portField = firstText(panel);
	}

	@After
	public void tearDown() {
		if (shell != null && !shell.isDisposed()) {
			shell.dispose();
		}
		pump();
	}

	/** The button belongs into the port row, right of the field (not into a row of its own). */
	@Test
	public void testTheCheckButtonSitsRightOfThePortField() {
		Button check = button(panel, "Check");

		assertTrue("the button is not in the port row: field y=" + portField.toDisplay(0, 0).y + ", button y="
				+ check.toDisplay(0, 0).y,
				Math.abs(check.toDisplay(0, 0).y - portField.toDisplay(0, 0).y) < check.getSize().y);
		// The field's size includes its border trim, so the button may start a few pixels "inside" it.
		assertTrue("the button is not right of the field: field ends at "
				+ (portField.toDisplay(0, 0).x + portField.getSize().x) + ", button starts at "
				+ check.toDisplay(0, 0).x,
				check.toDisplay(0, 0).x + TRIM_TOLERANCE >= portField.toDisplay(0, 0).x + portField.getSize().x);
	}

	/** A free port means the reader can be opened: green result, technology ready. */
	@Test
	public void testAFreePortPassesTheCheck() {
		assertTrue(panel.checkTechnology(false));

		assertEquals(List.of("GREEN Port " + freePort + " can be opened."), messageRows(panel));
	}

	/** An occupied port is the typical failure (a second PersoSim, leftover vpcd): red, not ready. */
	@Test
	public void testAnOccupiedPortFailsTheCheck() throws IOException {
		try (ServerSocket blocker = new ServerSocket(freePort)) {
			assertFalse(panel.checkTechnology(false));

			assertEquals(List.of("RED Port " + freePort + " cannot be opened."), messageRows(panel));
		}
	}

	/** The port is free again right after the check. It is only held briefly. */
	@Test
	public void testTheCheckReleasesThePortAgain() throws IOException {
		panel.checkTechnology(false);

		try (ServerSocket afterwards = new ServerSocket(freePort)) {
			assertTrue("the check kept the port", afterwards.isBound());
		}
	}

	/** A port outside the allowed range is answered without touching the network, and the value is quoted. */
	@Test
	public void testAnOutOfRangePortIsReportedWithItsValue() {
		portField.setText("99999");
		pump();

		assertFalse(panel.checkTechnology(false));
		// The field's own validation message is shown as well, so the check's row is one of several, and the
		// wording around the quoted value is not under test here.
		assertTrue("the rejected value has to be part of the message: " + messageRows(panel),
				anyRowContains("'99999' is not a valid port"));
	}

	/** The same for something that is no number at all, e.g. a typo. */
	@Test
	public void testANonNumericPortIsReportedWithItsValue() {
		portField.setText("abc");
		pump();

		assertFalse(panel.checkTechnology(false));
		assertTrue("the rejected value has to be part of the message: " + messageRows(panel),
				anyRowContains("'abc' is not a valid port"));
	}

	/** An empty field cannot be quoted, so it says what to do instead. */
	@Test
	public void testAnEmptyPortAsksForOne() {
		portField.setText("");
		pump();

		assertFalse(panel.checkTechnology(false));
		assertTrue("the message has to ask for a port: " + messageRows(panel),
				anyRowContains("Enter a port first"));
	}

	/**
	 * @param fragment the text to look for
	 * @return whether any shown result row contains it. The check's row is one of several (the field's own
	 *         validation message is shown too), and the surrounding wording is not under test
	 */
	private boolean anyRowContains(String fragment) {
		return messageRows(panel).stream().anyMatch(row -> row.contains(fragment));
	}

	/** The wizard relies on a failed result staying visible. It does not disappear after 5 s. */
	@Test
	public void testFailedResultsStayVisibleWhenAsked() throws IOException {
		try (ServerSocket blocker = new ServerSocket(freePort)) {
			assertFalse(panel.checkTechnology(true));

			pump(BEYOND_TIMEOUT_MS);

			assertEquals(List.of("RED Port " + freePort + " cannot be opened."), messageRows(panel));
		}
	}

	/** A passed check disappears again, even when the caller allowed failures to stay. */
	@Test
	public void testPassedResultsDisappearAgain() {
		assertTrue(panel.checkTechnology(true));

		pump(BEYOND_TIMEOUT_MS);

		assertTrue("the result should have been removed: " + messageRows(panel), messageRows(panel).isEmpty());
	}
}
