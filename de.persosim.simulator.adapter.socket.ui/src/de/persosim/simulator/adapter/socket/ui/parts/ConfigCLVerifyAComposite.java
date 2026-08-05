package de.persosim.simulator.adapter.socket.ui.parts;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;

import org.eclipse.jface.preference.StringFieldEditor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.driver.connector.ui.checkers.ValidatedConfiguration;
import de.persosim.driver.connector.ui.checkers.ValidatedInput;
import de.persosim.simulator.checkers.FieldCheckResult.State;
import de.persosim.simulator.checkers.Ipv4Checker;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;

public class ConfigCLVerifyAComposite extends Composite implements ValidatedConfiguration {

	/** Timeout of the connection check, the same the connector uses for its availability probe. */
	private static final int CONNECT_TIMEOUT_MS = 2000;
	/** How long the result of a connection check stays visible. */
	private static final int STATUS_TIMEOUT_MS = 5000;
	/** How long the tracing socket port is held while checking that it is free. */
	private static final int PORT_HOLD_MS = 1000;

	private StringFieldEditor sfeAddress;
	private Text addressText;
	private Button buttonCheck;
	/** Shows the result of the connection check: red when it failed, green when it worked. */
	private Label connectionStatus;
	/** Shows the result of the response server socket check, below {@link #connectionStatus}. */
	private Label responseServerStatus;
	/** Shows the result of the tracing socket check, below {@link #responseServerStatus}. */
	private Label tracingStatus;
	/** Hides all result rows. Kept to be able to cancel a pending timer with it. */
	private final Runnable hideStatus = () -> {
		ValidatedInput.showMessage(connectionStatus, "", null);
		ValidatedInput.showMessage(responseServerStatus, "", null);
		ValidatedInput.showMessage(tracingStatus, "", null);
	};
	private Button checkboxTraceSocket;
	private Button radioModulationTypeA;
	private Button radioModulationTypeB;
	private Button radioSpeed0;
	private Button radioSpeed1;
	private Button radioSpeed2;
	private Button radioSpeed3;

	private String address;
	/** Validation of the address field. An invalid address is not stored in the preferences. */
	private ValidatedInput addressValidation;
	/** Notified when the validity of the shown configuration may have changed. */
	private Runnable validationListener;
	private boolean traceOpenSocket;
	private String selectedModulationType;
	private String selectedSpeed;

	private String sfeAddressTooltip = "Enter the IPv4 address of CL Verify.";

	private boolean doUpdateAlways = false;

	public ConfigCLVerifyAComposite(Composite parent, int style, boolean doUpdateAlways) {
		super(parent, style);
		setLayout(new GridLayout(1, false));
		createContents(this);
		this.doUpdateAlways = doUpdateAlways;
	}

	private void createContents(Composite container) {
		Group connectionGroup = new Group(container, SWT.NONE);
		connectionGroup.setText("Cl Verify connection");
		connectionGroup.setToolTipText("Configuration of the connection parameters for CL Verify service.");
		GridData gdConnectionGroup = new GridData(GridData.FILL, GridData.FILL, true, false);
		gdConnectionGroup.horizontalSpan = 2;
		connectionGroup.setLayoutData(gdConnectionGroup);
		connectionGroup.setLayout(new GridLayout(2, false));

		// Left column: all input fields and their message rows. The "Check" button then sits in the right
		// column, right-aligned and vertically centred over the whole block (a JFace field editor installs
		// the two-column GridLayout on its parent itself, which is why the fields get their own composite).
		Composite fieldsColumn = new Composite(connectionGroup, SWT.NONE);
		fieldsColumn.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

		sfeAddress = new StringFieldEditor(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_ADDRESS,
				"IPv4 address of CL Verify", fieldsColumn);

		address = PersoSimPreferenceManager
				.getPreference(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_ADDRESS);
		if (address == null) {
			address = org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_ADDRESS_DEFAULT;
		}
		sfeAddress.setStringValue(address);

		addressText = sfeAddress.getTextControl(fieldsColumn);
		addressText.setToolTipText(sfeAddressTooltip);

		sfeAddress.getLabelControl(fieldsColumn).setToolTipText(sfeAddressTooltip);

		// One empty cell for the label column, so the message starts below the address field. Spacer
		// and message leave the layout together, otherwise the following cells would shift while hidden.
		// A misconfigured technology is an error, not a warning: the simulation cannot be started with it.
		addressValidation = ValidatedInput.bind(addressText, new Ipv4Checker(State.ERROR))
				.withMessageLabel(ValidatedInput.createMessageLabel(fieldsColumn, 1, 1));

		// The check results, in the value column below the address field, each in its own row, in the order they
		// are checked: the connection, the response server socket and (only when switched on) the tracing socket.
		connectionStatus = ValidatedInput.createMessageLabel(fieldsColumn, 1, 1);
		responseServerStatus = ValidatedInput.createMessageLabel(fieldsColumn, 1, 1);
		tracingStatus = ValidatedInput.createMessageLabel(fieldsColumn, 1, 1);

		addressText.addModifyListener(e -> {
			address = addressText.getText();
			if (doUpdateAlways)
				savePreferences();
		});

		checkboxTraceSocket = new Button(fieldsColumn, SWT.CHECK);
		checkboxTraceSocket.setText("Open tracing socket");
		checkboxTraceSocket.setToolTipText("Enables a socket for real-time trace output from CL Verify.");

		String traceOpenSocketAsString = PersoSimPreferenceManager
				.getPreference(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_TRACE_OPEN_SOCKET);
		if (traceOpenSocketAsString == null) {
			traceOpenSocket = org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_TRACE_OPEN_SOCKET_DEFAULT;
		} else {
			traceOpenSocket = Boolean.parseBoolean(traceOpenSocketAsString);
		}
		checkboxTraceSocket.setSelection(traceOpenSocket);
		checkboxTraceSocket.addListener(SWT.Selection, e -> {
			traceOpenSocket = checkboxTraceSocket.getSelection();
			if (doUpdateAlways)
				savePreferences();
		});

		buttonCheck = new Button(connectionGroup, SWT.PUSH);
		buttonCheck.setText("Check");
		buttonCheck.setToolTipText("Check the connection to CL Verify and, with \"Open tracing socket\" checked, "
				+ "the tracing socket as well.");
		buttonCheck.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
		buttonCheck.addListener(SWT.Selection, e -> performChecks());

		Group radioGroupModulationType = new Group(container, SWT.NONE);
		radioGroupModulationType.setText("Modulation type");
		radioGroupModulationType.setToolTipText("Select the NFC modulation type used for communication.");
		radioGroupModulationType.setLayout(new GridLayout(1, false));
		radioGroupModulationType.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		radioModulationTypeA = new Button(radioGroupModulationType, SWT.RADIO);
		radioModulationTypeA.setText("Type A");
		radioModulationTypeA.setToolTipText("NFC Type A modulation (ISO 14443A).");
		radioModulationTypeA.setData("key", "a");

		radioModulationTypeB = new Button(radioGroupModulationType, SWT.RADIO);
		radioModulationTypeB.setText("Type B");
		radioModulationTypeB.setToolTipText("NFC Type B modulation (ISO 14443A).");
		radioModulationTypeB.setData("key", "b");

		String modulationType = PersoSimPreferenceManager
				.getPreference(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_PICC_TYPE);
		if (modulationType != null && radioModulationTypeB.getData("key").equals(modulationType)) {
			radioModulationTypeB.setSelection(true);
			selectedModulationType = (String) radioModulationTypeB.getData("key");
		} else {
			radioModulationTypeA.setSelection(true);
			selectedModulationType = (String) radioModulationTypeA.getData("key");
		}

		SelectionAdapter listenerModulationType = new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				Button src = (Button) e.getSource();
				if (src.getSelection()) {
					selectedModulationType = (String) src.getData("key");
					if (doUpdateAlways)
						savePreferences();
				}
			}
		};

		radioModulationTypeA.addSelectionListener(listenerModulationType);
		radioModulationTypeB.addSelectionListener(listenerModulationType);

		Group radioGroupSpeed = new Group(container, SWT.NONE);
		radioGroupSpeed.setText("Maximum bit rate PICC -> PCD");
		radioGroupSpeed.setToolTipText("Defines the data transfer rate from card (PICC) to reader (PCD).");
		radioGroupSpeed.setLayout(new GridLayout(1, false));
		radioGroupSpeed.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		radioSpeed0 = new Button(radioGroupSpeed, SWT.RADIO);
		radioSpeed0.setText("106 kbps");
		radioSpeed0.setToolTipText("Transmission speed 106 kbps from PICC to PCD.");
		radioSpeed0.setData("key", "0");

		radioSpeed1 = new Button(radioGroupSpeed, SWT.RADIO);
		radioSpeed1.setText("212 kbps");
		radioSpeed1.setToolTipText("Transmission speed 212 kbps from PICC to PCD.");
		radioSpeed1.setData("key", "1");

		radioSpeed2 = new Button(radioGroupSpeed, SWT.RADIO);
		radioSpeed2.setText("424 kbps");
		radioSpeed2.setToolTipText("Transmission speed 424 kbps from PICC to PCD.");
		radioSpeed2.setData("key", "2");

		radioSpeed3 = new Button(radioGroupSpeed, SWT.RADIO);
		radioSpeed3.setText("848 kbps");
		radioSpeed3.setToolTipText("Transmission speed 848 kbps from PICC to PCD.");
		radioSpeed3.setData("key", "3");

		String speed = PersoSimPreferenceManager
				.getPreference(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_SPEED);
		if (speed != null && radioSpeed1.getData("key").equals(speed)) {
			radioSpeed1.setSelection(true);
			selectedSpeed = (String) radioSpeed1.getData("key");
		} else if (speed != null && radioSpeed2.getData("key").equals(speed)) {
			radioSpeed2.setSelection(true);
			selectedSpeed = (String) radioSpeed2.getData("key");
		} else if (speed != null && radioSpeed3.getData("key").equals(speed)) {
			radioSpeed3.setSelection(true);
			selectedSpeed = (String) radioSpeed3.getData("key");
		} else {
			radioSpeed0.setSelection(true);
			selectedSpeed = (String) radioSpeed0.getData("key");
		}

		SelectionAdapter listenerSpeed = new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				Button src = (Button) e.getSource();
				if (src.getSelection()) {
					selectedSpeed = (String) src.getData("key");
					if (doUpdateAlways)
						savePreferences();
				}
			}
		};

		radioSpeed0.addSelectionListener(listenerSpeed);
		radioSpeed1.addSelectionListener(listenerSpeed);
		radioSpeed2.addSelectionListener(listenerSpeed);
		radioSpeed3.addSelectionListener(listenerSpeed);
	}

	/**
	 * Runs the checks of the "Check" button and reports their outcome below the address field: the connection to CL
	 * Verify (address + command port), then the response server socket, and, only while "Open tracing socket" is
	 * checked, the tracing socket as well (the socket messages name their port). Each result gets its own row in
	 * its own colour, so the messages appear one below the other in the order they were checked. All rows disappear
	 * together after {@value #STATUS_TIMEOUT_MS} ms, and pressing the button again removes them before the next
	 * run. The checks run off the UI thread, so a dead address does not freeze the window.
	 */
	private void performChecks() {
		// A new run first clears the previous results (and their pending timer).
		getDisplay().timerExec(-1, hideStatus);
		hideStatus.run();

		String host = addressText.getText().trim();
		int commandPort = getCommandPort();
		int responsePort = getResponseServerPort();
		int tracingPort = org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_TRACE_SERVER_PORT;
		boolean withTracingSocket = checkboxTraceSocket.getSelection();
		buttonCheck.setEnabled(false);
		Thread probe = new Thread(() -> {
			boolean reachable = isReachable(host, commandPort);
			// The response server is always needed, so its port is always checked, with the reuse-address flag
			// ResponseServer sets. Otherwise a port still in TIME_WAIT would look occupied.
			boolean responseAvailable = isPortFree(responsePort, true);
			// Only checked when the tracing socket is switched on, and null means "not checked".
			Boolean tracingAvailable = withTracingSocket ? Boolean.valueOf(isPortFree(tracingPort, false)) : null;
			getDisplay().asyncExec(() -> reportResults(host, commandPort, reachable, responsePort, responseAvailable,
					tracingPort, tracingAvailable));
		}, "CL Verify check");
		probe.setDaemon(true);
		probe.start();
	}

	/**
	 * Shows the results of a check run and arms the timer that removes them again.
	 *
	 * @param host              the checked address
	 * @param commandPort       the checked command port
	 * @param reachable         whether the connection could be opened
	 * @param responsePort      the response server socket port
	 * @param responseAvailable whether the response server socket could be opened
	 * @param tracingPort       the tracing socket port
	 * @param tracingAvailable  whether the tracing socket could be opened, or {@code null} if it was not
	 *                          checked because "Open tracing socket" is off
	 */
	private void reportResults(String host, int commandPort, boolean reachable, int responsePort,
			boolean responseAvailable, int tracingPort, Boolean tracingAvailable) {
		if (isDisposed() || connectionStatus.isDisposed()) {
			return;
		}
		buttonCheck.setEnabled(true);
		showStatus(connectionStatus,
				reachable ? "Connection can be established." : "Cannot connect to " + host + ":" + commandPort + ".",
				reachable);
		showStatus(responseServerStatus, "Response server socket " + responsePort
				+ (responseAvailable ? " can be opened." : " cannot be opened."), responseAvailable);
		if (tracingAvailable != null) {
			showStatus(tracingStatus, "Tracing socket " + tracingPort
					+ (tracingAvailable.booleanValue() ? " can be opened." : " cannot be opened."),
					tracingAvailable.booleanValue());
		}
		getDisplay().timerExec(STATUS_TIMEOUT_MS, hideStatus);
	}

	/** Shows one check result in the given row: green when it worked, red otherwise. */
	private void showStatus(Label row, String message, boolean success) {
		ValidatedInput.showMessage(row, message,
				getDisplay().getSystemColor(success ? SWT.COLOR_DARK_GREEN : SWT.COLOR_RED));
	}

	/**
	 * @return {@code true} if a socket to the given endpoint could be opened. It is closed again
	 *         immediately, so nothing stays connected after the check
	 */
	private static boolean isReachable(String host, int port) {
		try (Socket socket = new Socket()) {
			socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
			return true;
		} catch (IOException | RuntimeException e) {
			// ConnectException, unknown host, timeout: all of them mean "no connection".
			BasicLogger.logException("CL Verify A - cannot connect to " + host + ":" + port, e, LogLevel.INFO,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.CLVERIFYA_TAG_ID));
			return false;
		}
	}

	/**
	 * Checks a port PersoSim opens itself (the response server socket, the tracing socket), the same way
	 * the corresponding server does.
	 *
	 * @param port          the port to bind
	 * @param reuseAddress  whether {@code SO_REUSEADDR} is set, as {@code ResponseServer} does (the
	 *                      tracing socket's {@code TraceServer} binds without it)
	 * @return {@code true} if the port could be bound and held for {@value #PORT_HOLD_MS} ms. The server
	 *         socket is closed afterwards, so the port is free again after the check
	 */
	private static boolean isPortFree(int port, boolean reuseAddress) {
		try (ServerSocket serverSocket = new ServerSocket()) {
			serverSocket.setReuseAddress(reuseAddress);
			serverSocket.bind(new InetSocketAddress(port));
			// Keep the port reserved briefly, so the check also covers a competitor grabbing it right away.
			Thread.sleep(PORT_HOLD_MS);
			return true;
		} catch (IOException | RuntimeException e) {
			// Port already in use (BindException) or not permitted: the socket cannot be opened.
			BasicLogger.logException("CL Verify A - cannot open a server socket on port " + port, e, LogLevel.INFO,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.CLVERIFYA_TAG_ID));
			return false;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return false;
		}
	}

	/** @return the configured CL Verify command port, or its default when none/an invalid one is stored. */
	private static int getCommandPort() {
		return getPort(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_COMMAND_PORT,
				org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_COMMAND_PORT_DEFAULT);
	}

	/** @return the configured response server port ({@code ResponseServer}), or its default. */
	private static int getResponseServerPort() {
		return getPort(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_RESPONSE_SERVER_PORT,
				org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_RESPONSE_SERVER_PORT_DEFAULT);
	}

	/**
	 * @param key      the preference holding the port
	 * @param fallback the port to use when nothing or no number is stored
	 * @return the configured port
	 */
	private static int getPort(String key, int fallback) {
		String stored = PersoSimPreferenceManager.getPreference(key);
		if (stored != null) {
			try {
				return Integer.parseInt(stored.trim());
			} catch (NumberFormatException e) {
				// fall through to the default
			}
		}
		return fallback;
	}

	public void savePreferences() {
		if (addressValidation == null || addressValidation.isValid()) {
			PersoSimPreferenceManager.storePreference(
					org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_ADDRESS, address);
			BasicLogger.log("CL Verify A - address stored in preferences: '" + address + "'", LogLevel.DEBUG,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.CLVERIFYA_TAG_ID));
		} else {
			BasicLogger.log("CL Verify A - address not stored in preferences, invalid value: '" + address + "'",
					LogLevel.WARN, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.CLVERIFYA_TAG_ID));
		}

		PersoSimPreferenceManager.storePreference(
				org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_TRACE_OPEN_SOCKET,
				Boolean.toString(traceOpenSocket));
		BasicLogger.log("CL Verify A - trace socket stored in preferences: " + Boolean.toString(traceOpenSocket),
				LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.CLVERIFYA_TAG_ID));

		PersoSimPreferenceManager.storePreference(
				org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_PICC_TYPE, selectedModulationType);
		BasicLogger.log("CL Verify A - modulation type stored in preferences: " + selectedModulationType,
				LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.CLVERIFYA_TAG_ID));

		PersoSimPreferenceManager.storePreference(
				org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_SPEED, selectedSpeed);
		BasicLogger.log("CL Verify A - maximum bit rate stored in preferences: " + selectedSpeed, LogLevel.DEBUG,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.CLVERIFYA_TAG_ID));

		de.persosim.simulator.adapter.socket.ui.Activator.getDefault().mapConfiguration();
	}

	public String getAddress() {
		return address;
	}

	public boolean isTraceOpenSocket() {
		return traceOpenSocket;
	}

	public String getSelectedModulationType() {
		return selectedModulationType;
	}

	public String getSelectedSpeed() {
		return selectedSpeed;
	}

	@Override
	public State getConfigurationState() {
		return addressValidation == null ? State.OK : addressValidation.getState();
	}

	@Override
	public void setValidationListener(Runnable listener) {
		this.validationListener = listener;
		if (addressValidation != null) {
			addressValidation.setValidationListener(this::notifyValidationListener);
		}
	}

	private void notifyValidationListener() {
		if (validationListener != null) {
			validationListener.run();
		}
	}
}
