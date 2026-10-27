package de.persosim.simulator.adapter.socket.ui.parts;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.Collections;
import java.util.List;

import org.eclipse.jface.viewers.ArrayContentProvider;
import org.eclipse.jface.viewers.ComboViewer;
import org.eclipse.jface.viewers.ISelectionChangedListener;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.LabelProvider;
import org.eclipse.jface.viewers.SelectionChangedEvent;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.ModifyEvent;
import org.eclipse.swt.events.ModifyListener;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.driver.connector.ui.checkers.CheckableTechnology;
import de.persosim.driver.connector.ui.checkers.ConnectionChecks;
import de.persosim.driver.connector.ui.checkers.ValidatedConfiguration;
import de.persosim.driver.connector.ui.checkers.ValidatedInput;
import de.persosim.simulator.adapter.socket.ui.PreferenceConstants;
import de.persosim.simulator.adapter.socket.ui.vsmartcard.QrViewer;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.checkers.FieldCheckResult.State;
import de.persosim.simulator.checkers.PortChecker;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;

public class ConfigVSmartcardComposite extends Composite implements ValidatedConfiguration, CheckableTechnology {

	/** Notified with the verdict of every check that ran, see CheckableTechnology. */
	private java.util.function.Consumer<Boolean> checkResultListener;

	private Text port;
	/** Runs the pre-start check of the configured port. */
	private Button buttonCheck;
	/** Shows the result of that check: green when the port is available, red when it is taken. */
	private Label portStatus;
	/** Hides the result row. Kept to be able to cancel a pending timer with it. */
	private final Runnable hideStatus = () -> ValidatedInput.showMessage(portStatus, "", null);
	/** Validation of the port field. An invalid port is not stored in the preferences. */
	private ValidatedInput portValidation;
	/** Notified when the validity of the shown configuration may have changed. */
	private Runnable validationListener;
	private ComboViewer viewer;
	private QrViewer qrViewer;

	private String portTooltip = "Specify the TCP port on which the vSmartcard reader will listen for incoming connections.";
	private String interfaceTooltip = "Choose the network interface through which the vSmartcard reader communicates.";

	public ConfigVSmartcardComposite(Composite parent, int style) {
		super(parent, style);

		// Three columns: label, value and, in the port row, the "Check" button next to the field.
		setLayout(new GridLayout(3, false));
		createContents(this);
	}

	private void createContents(Composite container) {
		qrViewer = new QrViewer(container, SWT.NONE);
		GridData layoutDataQrViewer = new GridData(SWT.CENTER, SWT.CENTER, true, true);
		layoutDataQrViewer.minimumWidth = 200;
		layoutDataQrViewer.minimumHeight = 200;
		layoutDataQrViewer.horizontalSpan = 3;
		qrViewer.setLayoutData(layoutDataQrViewer);
		qrViewer.setToolTipText("Scan this QR code to configure the vSmartcard connection parameters.");

		Label portLabel = new Label(container, SWT.NONE);
		portLabel.setLayoutData(new GridData(SWT.BEGINNING, SWT.CENTER, false, false));
		portLabel.setText("Port:");
		portLabel.setToolTipText(portTooltip);

		port = new Text(container, SWT.BORDER);
		final String portFromPrefs = PersoSimPreferenceManager.getPreference(PreferenceConstants.VSMARTCARD_PORT,
				PreferenceConstants.VSMARTCARD_PORT_DEFAULT);
		BasicLogger.log("Port loaded from preferences: " + portFromPrefs, LogLevel.INFO,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.VSMARTCARD_TAG_ID));

		port.setText(portFromPrefs);
		// The row does not grab vertically. Otherwise it absorbs the panel's free height and the validation message
		// below the field ends up separated from it.
		port.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		port.setEnabled(true);
		port.setToolTipText(portTooltip);

		// vsmartcard listens on the configured port, so the only thing checkable in advance is whether that
		// port is available. The button sits in the port row, right of the field.
		buttonCheck = new Button(container, SWT.PUSH);
		buttonCheck.setText("Check");
		buttonCheck.setToolTipText("Check whether the vsmartcard reader can open the configured port.");
		buttonCheck.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
		buttonCheck.addListener(SWT.Selection, e -> checkPort());

		// One empty cell for the label column, so the message starts below the port field. Spacer and
		// message leave the layout together, otherwise the following cells would shift while hidden.
		// A misconfigured technology is an error, not a warning: the simulation cannot be started with it.
		portValidation = ValidatedInput.bind(port, new PortChecker(State.ERROR))
				.withMessageLabel(ValidatedInput.createMessageLabel(container, 1, 2));

		// Result of the check, in the value column below the port field.
		portStatus = ValidatedInput.createMessageLabel(container, 1, 2);

		List<NetworkInterface> interfaces = Collections.emptyList();
		try {
			interfaces = Collections.list(NetworkInterface.getNetworkInterfaces());
			interfaces = interfaces.stream().filter(n -> {
				try {
					return !n.isLoopback() && n.isUp() && !n.getInterfaceAddresses().isEmpty();
				} catch (SocketException e) {
					BasicLogger.logException(getClass(), e);
					return false;
				}
			}).toList();
		} catch (SocketException e1) {
			BasicLogger.logException(getClass(), e1);
		}

		Label interfaceLabel = new Label(container, SWT.NONE);
		interfaceLabel.setLayoutData(new GridData(SWT.BEGINNING, SWT.CENTER, false, false));
		interfaceLabel.setText("Interface:");
		interfaceLabel.setToolTipText(interfaceTooltip);

		viewer = new ComboViewer(container, SWT.READ_ONLY);
		GridData viewerData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		viewerData.horizontalSpan = 2;
		viewer.getControl().setLayoutData(viewerData);
		viewer.getControl().setToolTipText(interfaceTooltip);
		viewer.setContentProvider(ArrayContentProvider.getInstance());
		viewer.setLabelProvider(new LabelProvider() {
			@Override
			public String getText(Object element) {
				return networkInterfaceToLabel(element, super.getText(element));
			}
		});

		viewer.addSelectionChangedListener(new ISelectionChangedListener() {
			@Override
			public void selectionChanged(SelectionChangedEvent event) {
				IStructuredSelection selection = (IStructuredSelection) event.getSelection();
				if (selection.size() > 0) {
					Object firstElement = selection.getFirstElement();
					if (firstElement instanceof NetworkInterface i) {
						qrViewer.update(getQrContent(i, port.getText()));
						PersoSimPreferenceManager.storePreference(PreferenceConstants.VSMARTCARD_LAST_INTERFACE,
								i.getName());
						BasicLogger.log("Interface stored in preferences: '" + i + "'", LogLevel.INFO,
								new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.VSMARTCARD_TAG_ID));
					}
				}
			}
		});

		for (NetworkInterface current : interfaces) {
			BasicLogger.log("Available Interface: '" + current + "'", LogLevel.DEBUG,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.VSMARTCARD_TAG_ID));
		}
		viewer.setInput(interfaces);

		String lastSelectedInterfaceName = PersoSimPreferenceManager
				.getPreference(PreferenceConstants.VSMARTCARD_LAST_INTERFACE);
		BasicLogger.log("Last interface loaded from preferences: '" + lastSelectedInterfaceName + "'", LogLevel.INFO,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.VSMARTCARD_TAG_ID));

		NetworkInterface selected = interfaces.stream().filter(i -> i.getName().equals(lastSelectedInterfaceName))
				.findAny().orElse(null);
		if (selected == null && !interfaces.isEmpty()) {
			selected = interfaces.get(0);
		}

		if (selected != null) {
			viewer.setSelection(new StructuredSelection(selected));
		}

		port.addModifyListener(new ModifyListener() {
			@Override
			public void modifyText(ModifyEvent e) {
				if (portValidation.isValid()) {
					PersoSimPreferenceManager.storePreference(PreferenceConstants.VSMARTCARD_PORT, port.getText());
					BasicLogger.log("Port stored in preferences: '" + port.getText() + "'", LogLevel.INFO,
							new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.VSMARTCARD_TAG_ID));
					NetworkInterface iface = (NetworkInterface) viewer.getStructuredSelection().getFirstElement();
					if (iface != null) {
						qrViewer.update(getQrContent(iface, port.getText()));
					}
				} else {
					BasicLogger.log("Port not stored in preferences, invalid value: '" + port.getText() + "'",
							LogLevel.WARN, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.VSMARTCARD_TAG_ID));
				}
			}
		});
	}

	private static InetAddress getAddress(NetworkInterface iface) {
		List<InetAddress> inetAddresses = Collections.list(iface.getInetAddresses());

		inetAddresses.sort((a, b) -> a instanceof Inet4Address ? -1 : 1);

		return inetAddresses.get(0);
	}

	private static String getQrContent(NetworkInterface iface, String port) {
		List<InetAddress> inetAddresses = Collections.list(iface.getInetAddresses());

		inetAddresses.sort((a, b) -> a instanceof Inet4Address ? -1 : 1);

		return "vicc://" + getAddress(iface).getHostAddress() + ":" + port;
	}

	private static String networkInterfaceToLabel(Object element, String text) {
		if (element instanceof NetworkInterface i) {
			return i.getDisplayName() + " (" + getAddress(i).getHostAddress() + ")";
		}
		return text;
	}

	public String getPort() {
		return port.getText();
	}

	public void setPort(String port) {
		this.port.setText(port);
	}

	public NetworkInterface getSelectedInterface() {
		IStructuredSelection selection = viewer.getStructuredSelection();
		if (!selection.isEmpty()) {
			Object firstElement = selection.getFirstElement();
			if (firstElement instanceof NetworkInterface iface) {
				return iface;
			}
		}
		return null;
	}

	/**
	 * Checks whether the reader could open the configured port: it is bound, held briefly and released again
	 * ({@link ConnectionChecks#canBind(int, boolean, LogTag)} with {@code SO_REUSEADDR}, so a port whose last
	 * connection is still in {@code TIME_WAIT} is not reported as occupied). The result is shown below the button
	 * (green "Port &lt;port&gt; can be opened." or red "Port &lt;port&gt; cannot be opened.") and disappears after
	 * {@value ConnectionChecks#STATUS_TIMEOUT_MS} ms. Pressing again clears it and checks anew.
	 * <p>
	 * An occupied port is the only hard precondition that can be established in advance. Whether a vpcd/smartphone
	 * then connects is up to the counterpart.
	 */
	private void checkPort() {
		clearResult();
		Integer portToCheck = portToCheck();
		if (portToCheck == null) {
			showInvalidPort(port.getText(), false);
			return;
		}
		buttonCheck.setEnabled(false);
		ConnectionChecks.runInBackground("vsmartcard port check", () -> {
			boolean available = probe(portToCheck.intValue());
			getDisplay().asyncExec(() -> {
				buttonCheck.setEnabled(true);
				showResult(portToCheck.intValue(), available, false);
			});
		});
	}

	@Override
	public boolean checkTechnology(boolean keepMessagesOnFailure) {
		clearResult();
		Integer portToCheck = portToCheck();
		if (portToCheck == null) {
			showInvalidPort(port.getText(), keepMessagesOnFailure);
			reportCheckResult(false);
			return false;
		}
		// Synchronous, because the wizard needs the verdict before it starts anything.
		boolean available = probe(portToCheck.intValue());
		showResult(portToCheck.intValue(), available, keepMessagesOnFailure);
		reportCheckResult(available);
		return available;
	}

	/** Drops the previous result and the timer that would have removed it. */
	private void clearResult() {
		getDisplay().timerExec(-1, hideStatus);
		hideStatus.run();
	}

	/** @return the port to check, or {@code null} if the field does not hold a valid one */
	private Integer portToCheck() {
		if (portValidation != null && !portValidation.isValid()) {
			return null;
		}
		try {
			return Integer.valueOf(port.getText().trim());
		} catch (NumberFormatException e) {
			return null;
		}
	}

	/**
	 * Reports an unusable port field without touching the network. The message quotes the field's content (out of
	 * range or not a number at all), so the log entry names the rejected value.
	 *
	 * @param entered     the field's content
	 * @param keepMessage whether the message stays visible. Otherwise it disappears after a few seconds
	 */
	private void showInvalidPort(String entered, boolean keepMessage) {
		String trimmed = entered == null ? "" : entered.trim();
		String range = "(" + PortChecker.MIN_PORT + "-" + PortChecker.MAX_PORT + ")";
		String message = trimmed.isEmpty() ? "No port given. Enter a port first " + range + "."
				: "'" + trimmed + "' is not a valid port " + range + ".";
		ConnectionChecks.showResult(portStatus, message, false, logTag());
		if (!keepMessage) {
			getDisplay().timerExec(ConnectionChecks.STATUS_TIMEOUT_MS, hideStatus);
		}
	}

	/** The probe itself. It blocks, so it never runs on the UI thread from the button. */
	private static boolean probe(int portToCheck) {
		return ConnectionChecks.canBind(portToCheck, true, logTag());
	}

	/** @return the log tag of this technology, so a check result is filed under vsmartcard. */
	private static LogTag logTag() {
		return new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.VSMARTCARD_TAG_ID);
	}

	/** Shows the outcome and arms the timer that removes it again (unless a failure has to stay). */
	private void showResult(int checkedPort, boolean available, boolean keepMessageOnFailure) {
		if (isDisposed() || portStatus.isDisposed()) {
			return;
		}
		ConnectionChecks.showResult(portStatus,
				"Port " + checkedPort + (available ? " can be opened." : " cannot be opened."), available, logTag());
		if (!keepMessageOnFailure || available) {
			getDisplay().timerExec(ConnectionChecks.STATUS_TIMEOUT_MS, hideStatus);
		}
	}

	@Override
	public State getConfigurationState() {
		return portValidation == null ? State.OK : portValidation.getState();
	}

	@Override
	public void setValidationListener(Runnable listener) {
		this.validationListener = listener;
		if (portValidation != null) {
			portValidation.setValidationListener(this::notifyValidationListener);
		}
	}

	private void notifyValidationListener() {
		if (validationListener != null) {
			validationListener.run();
		}
	}

	@Override
	public void setCheckResultListener(java.util.function.Consumer<Boolean> listener) {
		this.checkResultListener = listener;
	}

	/** Hands the verdict of a check that just ran to whoever asked for it (the wizard's flow bar). */
	private void reportCheckResult(boolean ready) {
		if (checkResultListener != null) {
			checkResultListener.accept(ready);
		}
	}

}
