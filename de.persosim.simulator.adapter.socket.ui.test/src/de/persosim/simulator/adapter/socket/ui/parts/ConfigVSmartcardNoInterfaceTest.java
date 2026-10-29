package de.persosim.simulator.adapter.socket.ui.parts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.SocketException;
import java.util.Collections;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import de.persosim.simulator.adapter.socket.ui.PreferenceConstants;

/**
 * The vsmartcard panel when no interface can be offered: when the yellow warning below the interface list appears
 * and for how long. The panel is handed an empty interface list, because this machine has a reachable one.
 */
public class ConfigVSmartcardNoInterfaceTest extends SwtTestSupport {

	private static final String WARNING = "YELLOW " + ConfigVSmartcardComposite.NO_REACHABLE_INTERFACE;
	/** Longer than the message timeout, so the warning would have been removed by then. */
	private static final long BEYOND_TIMEOUT_MS = 6000;
	/** How long the panel is given to show a warning it must not show yet. */
	private static final long SETTLE_MS = 500;
	/**
	 * How long a shown warning may take to appear. It comes with the panel's first paint, and how soon a freshly
	 * opened shell is painted depends on the window system and the load of the machine. A fixed wait of
	 * {@value #SETTLE_MS} ms is not always enough.
	 */
	private static final long APPEAR_MS = 5000;
	/** Pixels a widget's reported position may differ from what is painted (SWT counts the border trim). */
	private static final int TRIM_TOLERANCE = 8;

	private Shell shell;

	@BeforeClass
	public static void installPreferences() {
		TestPreferences.install();
	}

	@Before
	public void setUp() throws IOException {
		try (ServerSocket probe = new ServerSocket(0)) {
			TestPreferences.store(PreferenceConstants.VSMARTCARD_PORT, Integer.toString(probe.getLocalPort()));
		}
		shell = new Shell(display);
		shell.setLayout(new GridLayout(1, false));
		shell.setSize(900, 600);
	}

	@After
	public void tearDown() {
		if (shell != null && !shell.isDisposed()) {
			shell.dispose();
		}
		pump();
	}

	/** Runs the event loop until the warning is shown, for at most {@value #APPEAR_MS} ms. Returns the rows then. */
	private static List<String> awaitWarning(ConfigVSmartcardComposite panel) {
		long end = System.currentTimeMillis() + APPEAR_MS;
		while (!messageRows(panel).contains(WARNING) && System.currentTimeMillis() < end) {
			pump(50);
		}
		return messageRows(panel);
	}

	private ConfigVSmartcardComposite panel(ConfigVSmartcardComposite.InterfaceSource source) {
		ConfigVSmartcardComposite panel = new ConfigVSmartcardComposite(shell, SWT.NONE, source);
		panel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		return panel;
	}

	private static Combo interfaceList(ConfigVSmartcardComposite panel) {
		for (Control control : controls(panel)) {
			if (control instanceof Combo combo) {
				return combo;
			}
		}
		throw new IllegalStateException("the panel has no interface list");
	}

	private static Label warningLabel(ConfigVSmartcardComposite panel) {
		for (Control control : controls(panel)) {
			if (control instanceof Label label
					&& ConfigVSmartcardComposite.NO_REACHABLE_INTERFACE.equals(label.getText())) {
				return label;
			}
		}
		throw new IllegalStateException("the warning is not shown");
	}

	/**
	 * The panel is built at application startup, while another page is shown. The warning must wait until the panel
	 * is on screen. Shown right away it would be gone before anybody sees it.
	 */
	@Test
	public void testTheWarningWaitsUntilThePanelIsShown() {
		ConfigVSmartcardComposite panel = panel(Collections::emptyList);
		shell.layout(true, true);
		pump(SETTLE_MS);
		assertEquals("the warning appeared while the panel was not shown", List.of(), messageRows(panel));

		shell.open();
		assertEquals(List.of(WARNING), awaitWarning(panel));
	}

	/** Like the port messages: in the value column, in its own row right below the interface list. */
	@Test
	public void testTheWarningSitsBelowTheInterfaceList() {
		ConfigVSmartcardComposite panel = panel(Collections::emptyList);
		shell.open();
		assertEquals(List.of(WARNING), awaitWarning(panel));

		Combo list = interfaceList(panel);
		Control row = warningLabel(panel).getParent();
		Point listAt = list.toDisplay(0, 0);
		Point rowAt = row.toDisplay(0, 0);
		assertTrue("the warning is not below the interface list: list ends at y=" + (listAt.y + list.getSize().y)
				+ ", warning starts at y=" + rowAt.y, rowAt.y >= listAt.y + list.getSize().y - TRIM_TOLERANCE);
		assertTrue("the warning does not start in the value column: list x=" + listAt.x + ", warning x="
				+ rowAt.x, Math.abs(rowAt.x - listAt.x) <= TRIM_TOLERANCE);
	}

	/** Shown for the same time as every other check result, then the row leaves the layout again. */
	@Test
	public void testTheWarningDisappearsAfterFiveSeconds() {
		ConfigVSmartcardComposite panel = panel(Collections::emptyList);
		shell.open();
		assertEquals(List.of(WARNING), awaitWarning(panel));

		pump(BEYOND_TIMEOUT_MS);
		assertEquals("the warning is still shown", List.of(), messageRows(panel));
	}

	/** Every check says it again - "Check" and the check at "Start Simulation" - as the port check does. */
	@Test
	public void testEveryCheckShowsTheWarningAgain() {
		ConfigVSmartcardComposite panel = panel(Collections::emptyList);
		shell.open();
		assertEquals(List.of(WARNING), awaitWarning(panel));
		pump(BEYOND_TIMEOUT_MS);
		assertFalse(messageRows(panel).contains(WARNING));

		button(panel, "Check").notifyListeners(SWT.Selection, new Event());
		assertTrue("the Check button did not repeat the warning: " + messageRows(panel),
				awaitWarning(panel).contains(WARNING));

		pump(BEYOND_TIMEOUT_MS);
		assertTrue("the check at Start Simulation failed on a free port", panel.checkTechnology(false));
		assertTrue("the check at Start Simulation did not repeat the warning: " + messageRows(panel),
				messageRows(panel).contains(WARNING));
	}

	/** An interface list that cannot be read leaves nothing to offer either, and is reported the same way. */
	@Test
	public void testAnUnreadableInterfaceListWarnsAsWell() {
		ConfigVSmartcardComposite panel = panel(() -> {
			throw new SocketException("no interfaces for this test");
		});
		shell.open();
		assertEquals(List.of(WARNING), awaitWarning(panel));
	}
}
