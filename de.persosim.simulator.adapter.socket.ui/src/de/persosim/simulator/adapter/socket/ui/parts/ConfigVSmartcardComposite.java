package de.persosim.simulator.adapter.socket.ui.parts;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import org.eclipse.jface.viewers.ArrayContentProvider;
import org.eclipse.jface.viewers.ComboViewer;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.LabelProvider;
import org.eclipse.jface.viewers.SelectionChangedEvent;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;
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

public final class ConfigVSmartcardComposite extends Composite implements ValidatedConfiguration, CheckableTechnology {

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
	/** Below the interface list: a warning when no interface can be offered, shown for a few seconds. */
	private Label interfaceStatus;
	private final Runnable hideInterfaceStatus = () -> ValidatedInput.showMessage(interfaceStatus, "", null);
	private QrViewer qrViewer;

	/** Shown when no interface has an address the phone can reach. */
	static final String NO_REACHABLE_INTERFACE = "No network interface with an address the phone can reach "
			+ "(IPv4 or a global IPv6 address). Link-local IPv6 addresses are not offered.";

	private String portTooltip = "Specify the TCP port on which the vSmartcard reader will listen for incoming connections.";
	private String interfaceTooltip = "Choose the network interface through which the vSmartcard reader communicates.";

	/**
	 * An interface the list offers, together with the address the phone is told to connect to. The address is
	 * decided once, when the list is built, so label and QR code show the same address and it is never missing.
	 */
	private record OfferedInterface(NetworkInterface iface, InetAddress address) {
	}

	/** Where the interfaces come from: the machine's own, or a fixed list in a test. */
	@FunctionalInterface
	interface InterfaceSource {
		List<NetworkInterface> interfaces() throws SocketException;
	}

	/** Where the offered interfaces come from. */
	private final InterfaceSource interfaceSource;

	public ConfigVSmartcardComposite(Composite parent, int style) {
		this(parent, style, () -> Collections.list(NetworkInterface.getNetworkInterfaces()));
	}

	/**
	 * @param interfaceSource where the offered interfaces come from. A test hands in a list of its own, e.g.
	 *                        none at all, which this machine cannot be made to have
	 */
	ConfigVSmartcardComposite(Composite parent, int style, InterfaceSource interfaceSource) {
		super(parent, style);
		this.interfaceSource = interfaceSource;

		// Three columns: label, value and, in the port row, the "Check" button next to the field.
		setLayout(new GridLayout(3, false));
		createContents(this);
	}

	private void createContents(Composite container) {
		createQrViewer(container);
		createPortRow(container);
		createInterfaceRow(container);
		port.addModifyListener(e -> onPortModified());
	}

	private void createQrViewer(Composite container) {
		qrViewer = new QrViewer(container, SWT.NONE);
		GridData layoutDataQrViewer = new GridData(SWT.CENTER, SWT.CENTER, true, true);
		layoutDataQrViewer.minimumWidth = 200;
		layoutDataQrViewer.minimumHeight = 200;
		layoutDataQrViewer.horizontalSpan = 3;
		qrViewer.setLayoutData(layoutDataQrViewer);
		qrViewer.setToolTipText("Scan this QR code to configure the vSmartcard connection parameters.");
	}

	private void createPortRow(Composite container) {
		Label portLabel = new Label(container, SWT.NONE);
		portLabel.setLayoutData(new GridData(SWT.BEGINNING, SWT.CENTER, false, false));
		portLabel.setText("Port:");
		portLabel.setToolTipText(portTooltip);

		port = new Text(container, SWT.BORDER);
		final String portFromPrefs = PersoSimPreferenceManager.getPreference(PreferenceConstants.VSMARTCARD_PORT,
				PreferenceConstants.VSMARTCARD_PORT_DEFAULT);
		BasicLogger.log("Port loaded from preferences: " + portFromPrefs, LogLevel.INFO, logTag());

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
	}

	private void createInterfaceRow(Composite container) {
		Label interfaceLabel = new Label(container, SWT.NONE);
		interfaceLabel.setLayoutData(new GridData(SWT.BEGINNING, SWT.CENTER, false, false));
		interfaceLabel.setText("Interface:");
		interfaceLabel.setToolTipText(interfaceTooltip);

		viewer = new ComboViewer(container, SWT.READ_ONLY);
		GridData viewerData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		viewerData.horizontalSpan = 2;
		viewer.getControl().setLayoutData(viewerData);
		viewer.getControl().setToolTipText(interfaceTooltip);
		// One empty cell for the label column, so the warning starts below the interface list.
		interfaceStatus = ValidatedInput.createMessageLabel(container, 1, 2);
		viewer.setContentProvider(ArrayContentProvider.getInstance());
		viewer.setLabelProvider(new LabelProvider() {
			@Override
			public String getText(Object element) {
				return networkInterfaceToLabel(element, super.getText(element));
			}
		});
		viewer.addSelectionChangedListener(this::onInterfaceSelected);

		List<OfferedInterface> interfaces = offeredInterfaces();
		for (OfferedInterface current : interfaces) {
			BasicLogger.log("Available Interface: '" + current.iface() + "'", LogLevel.DEBUG, logTag());
		}
		viewer.setInput(interfaces);

		OfferedInterface selected = rememberedOrFirst(interfaces);
		if (selected != null) {
			viewer.setSelection(new StructuredSelection(selected));
		} else {
			warnWhenFirstShown();
		}
	}

	/** @return the interfaces that are up, are no loopback and have an address the phone can reach */
	private List<OfferedInterface> offeredInterfaces() {
		List<OfferedInterface> offered = new ArrayList<>();
		try {
			for (NetworkInterface iface : interfaceSource.interfaces()) {
				InetAddress address = isCandidate(iface) ? reachableAddress(iface) : null;
				if (address != null) {
					offered.add(new OfferedInterface(iface, address));
				}
			}
		} catch (SocketException e) {
			BasicLogger.logException(getClass(), e);
		}
		return offered;
	}

	private boolean isCandidate(NetworkInterface iface) {
		try {
			return !iface.isLoopback() && iface.isUp();
		} catch (SocketException e) {
			BasicLogger.logException(getClass(), e);
			return false;
		}
	}

	/** @return the interface chosen last time if it is still offered, else the first one, else {@code null} */
	private static OfferedInterface rememberedOrFirst(List<OfferedInterface> interfaces) {
		String lastSelectedInterfaceName = PersoSimPreferenceManager
				.getPreference(PreferenceConstants.VSMARTCARD_LAST_INTERFACE);
		BasicLogger.log("Last interface loaded from preferences: '" + lastSelectedInterfaceName + "'",
				LogLevel.INFO, logTag());
		return interfaces.stream().filter(i -> i.iface().getName().equals(lastSelectedInterfaceName)).findAny()
				.orElse(interfaces.isEmpty() ? null : interfaces.get(0));
	}

	private void onInterfaceSelected(SelectionChangedEvent event) {
		IStructuredSelection selection = (IStructuredSelection) event.getSelection();
		if (selection.getFirstElement() instanceof OfferedInterface selected) {
			qrViewer.update(qrContent(selected.address().getHostAddress(), port.getText()));
			PersoSimPreferenceManager.storePreference(PreferenceConstants.VSMARTCARD_LAST_INTERFACE,
					selected.iface().getName());
			BasicLogger.log("Interface stored in preferences: '" + selected.iface() + "'", LogLevel.INFO, logTag());
		}
	}

	private void onPortModified() {
		if (!portValidation.isValid()) {
			BasicLogger.log("Port not stored in preferences, invalid value: '" + port.getText() + "'",
					LogLevel.WARN, logTag());
			return;
		}
		PersoSimPreferenceManager.storePreference(PreferenceConstants.VSMARTCARD_PORT, port.getText());
		BasicLogger.log("Port stored in preferences: '" + port.getText() + "'", LogLevel.INFO, logTag());
		if (viewer.getStructuredSelection().getFirstElement() instanceof OfferedInterface selected) {
			qrViewer.update(qrContent(selected.address().getHostAddress(), port.getText()));
		}
	}

	/**
	 * The address the phone is told to connect to, or {@code null} if the interface has none it could reach.
	 *
	 * @see #preferredAddress(List)
	 */
	private static InetAddress reachableAddress(NetworkInterface iface) {
		return preferredAddress(Collections.list(iface.getInetAddresses()));
	}

	/**
	 * Picks the address for the QR code: an IPv4 address first, then a global (or unique local) IPv6 address, each
	 * in the order the interface lists them.
	 * <p>
	 * A link-local IPv6 address ({@code fe80::/10}) is never taken, and an interface that has nothing else is not
	 * offered at all. Such an address is unique only together with a zone naming the interface, and that zone
	 * belongs to the machine: {@code %5} or {@code %eth0} here would have to be the phone's own interface there,
	 * which is unknown here. Without a zone the phone cannot connect at all: the app (ACardEmulator,
	 * {@code VICCEmulator}) opens {@code new Socket(InetAddress.getByName(host), port)}, Android hands the missing
	 * zone on as scope id 0, and Linux's {@code tcp_v6_connect} refuses a link-local destination without an
	 * interface ({@code EINVAL}). Offering it would only produce a QR code that cannot work.
	 *
	 * @param addresses the addresses of an interface
	 * @return the address to use, or {@code null} if none of them can be reached from the phone
	 */
	static InetAddress preferredAddress(List<InetAddress> addresses) {
		return addresses.stream()
				.filter(a -> a instanceof Inet4Address || (a instanceof Inet6Address && !a.isLinkLocalAddress()))
				.sorted(Comparator.comparingInt(a -> a instanceof Inet4Address ? 0 : 1))
				.findFirst().orElse(null);
	}

	/**
	 * The URI the QR code carries, {@code vicc://<host>:<port>}. The host is the address without its zone
	 * (everything from {@code %} on, as in {@code fe80::1%5}, {@code %eth0} or {@code %en0}): the zone names an
	 * interface of this machine and means nothing on the phone, and the app the URI is meant for
	 * (ACardEmulator) reads it with {@code android.net.Uri}, which percent-decodes the host and turns {@code %}
	 * plus a non-hex character into U+FFFD. The interface list still shows the full address.
	 *
	 * @param hostAddress the address as {@link InetAddress#getHostAddress()} gives it
	 * @param port        the port as entered
	 * @return the content of the QR code
	 */
	static String qrContent(String hostAddress, String port) {
		int zone = hostAddress.indexOf('%');
		String host = zone < 0 ? hostAddress : hostAddress.substring(0, zone);
		return "vicc://" + host + ":" + port;
	}

	private static String networkInterfaceToLabel(Object element, String text) {
		if (element instanceof OfferedInterface i) {
			return i.iface().getDisplayName() + " (" + i.address().getHostAddress() + ")";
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
			if (firstElement instanceof OfferedInterface offered) {
				return offered.iface();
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
		if (noInterfaceOffered()) {
			showNoReachableInterface();
		}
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
		if (noInterfaceOffered()) {
			showNoReachableInterface();
		}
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

	/**
	 * Shows the warning once the panel is on screen. The panel is built with the Technology Selection page at
	 * application startup while another page is shown, so a warning shown right away would be gone before anybody
	 * opens the page. The first paint is that moment. The warning itself follows with {@code asyncExec}, because
	 * showing it changes the layout, which must not happen while painting.
	 */
	private void warnWhenFirstShown() {
		Listener onFirstPaint = new Listener() {
			@Override
			public void handleEvent(Event event) {
				removeListener(SWT.Paint, this);
				getDisplay().asyncExec(() -> {
					if (!isDisposed()) {
						showNoReachableInterface();
					}
				});
			}
		};
		addListener(SWT.Paint, onFirstPaint);
	}

	/** @return whether the interface list offers nothing, so the QR code cannot be shown */
	private boolean noInterfaceOffered() {
		return viewer.getCombo().getItemCount() == 0;
	}

	/**
	 * Warns, in yellow and for {@value ConnectionChecks#STATUS_TIMEOUT_MS} ms like the other check results, that no
	 * interface could be offered: none is up, or none has an address the phone can reach. Shown when the panel
	 * first appears and again with every check, as the port check shows its result.
	 */
	private void showNoReachableInterface() {
		BasicLogger.log(NO_REACHABLE_INTERFACE, LogLevel.WARN, logTag());
		ValidatedInput.showMessage(interfaceStatus, NO_REACHABLE_INTERFACE, null, State.WARNING);
		getDisplay().timerExec(-1, hideInterfaceStatus);
		getDisplay().timerExec(ConnectionChecks.STATUS_TIMEOUT_MS, hideInterfaceStatus);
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
