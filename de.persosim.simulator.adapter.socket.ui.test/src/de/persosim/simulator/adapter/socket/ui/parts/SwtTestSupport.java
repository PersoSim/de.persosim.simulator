package de.persosim.simulator.adapter.socket.ui.parts;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWTError;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.junit.AfterClass;
import org.junit.Assume;
import org.junit.BeforeClass;

import de.persosim.driver.connector.ui.checkers.ValidatedInput;
import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Base for tests of the technology configuration panels: provides the display, skips the class when
 * none can be created (so a headless build stays green) and reads back what a panel shows.
 * <p>
 * One display per class, because creating one per test method makes GTK complain.
 */
public abstract class SwtTestSupport {

	/** The display shared by all tests of a class; {@code null} while none could be created. */
	protected static Display display;

	@BeforeClass
	public static void requireDisplay() {
		try {
			display = new Display();
		} catch (SWTError | UnsatisfiedLinkError e) {
			Assume.assumeNoException("SWT needs a display, skipping the UI tests", e);
		}
	}

	@AfterClass
	public static void disposeDisplay() {
		if (display != null && !display.isDisposed()) {
			display.dispose();
		}
		display = null;
	}

	protected SwtTestSupport() {
		// constructor to hide the implicit public one
	}

	/** Runs the pending events, so the widgets are laid out before anything is measured. */
	protected static void pump() {
		while (display.readAndDispatch()) {
			// let the widgets settle
		}
	}

	/**
	 * Runs the event loop for the given time, so timers can fire, e.g. the one that removes a check
	 * result again.
	 *
	 * @param millis how long to keep dispatching
	 */
	protected static void pump(long millis) {
		long end = System.currentTimeMillis() + millis;
		while (System.currentTimeMillis() < end) {
			if (!display.readAndDispatch()) {
				try {
					Thread.sleep(10);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					return;
				}
			}
		}
	}

	/**
	 * @param panel the panel to read
	 * @return the visible message rows of the panel as {@code "RED <text>"} / {@code "GREEN <text>"}, in
	 *         layout order: the check results as the user sees them
	 */
	protected static List<String> messageRows(Composite panel) {
		List<String> rows = new ArrayList<>();
		for (Label label : labels(panel)) {
			if (label.getText().isEmpty() || !(label.getLayoutData() instanceof GridData gd) || gd.exclude) {
				continue;
			}
			// The text of every state has the same colour (black in the light scheme), so the states are
			// distinguished by the symbol in front of it, as on screen.
			State state = ValidatedInput.stateOf(label);
			if (state == State.ERROR) {
				rows.add("RED " + label.getText());
			} else if (state == State.WARNING) {
				rows.add("YELLOW " + label.getText());
			} else if (state == State.OK) {
				rows.add("GREEN " + label.getText());
			}
		}
		return rows;
	}

	/**
	 * @param panel the panel to search
	 * @param text  the button's label
	 * @return the button with that label
	 */
	protected static Button button(Composite panel, String text) {
		for (Control control : controls(panel)) {
			if (control instanceof Button candidate && text.equals(candidate.getText())) {
				return candidate;
			}
		}
		throw new IllegalStateException("no button labelled '" + text + "'");
	}

	/**
	 * @param panel the panel to search
	 * @return its first text field, i.e. the panel's input field
	 */
	protected static Text firstText(Composite panel) {
		for (Control control : controls(panel)) {
			if (control instanceof Text text) {
				return text;
			}
		}
		throw new IllegalStateException("the panel has no text field");
	}

	/** @return every label below the given panel, in layout order */
	private static List<Label> labels(Composite panel) {
		List<Label> found = new ArrayList<>();
		for (Control control : controls(panel)) {
			if (control instanceof Label label) {
				found.add(label);
			}
		}
		return found;
	}

	/** @return every control below the given composite, depth first */
	protected static List<Control> controls(Composite root) {
		List<Control> all = new ArrayList<>();
		collect(root, all);
		return all;
	}

	private static void collect(Composite parent, List<Control> all) {
		for (Control child : parent.getChildren()) {
			all.add(child);
			if (child instanceof Composite composite) {
				collect(composite, all);
			}
		}
	}
}
