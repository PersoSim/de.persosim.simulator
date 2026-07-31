package de.persosim.simulator.adapter.socket.ui.parts;

import org.eclipse.jface.preference.StringFieldEditor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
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

	private StringFieldEditor sfeAddress;
	private Text addressText;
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

		sfeAddress = new StringFieldEditor(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_ADDRESS,
				"IPv4 address of CL Verify", connectionGroup);

		address = PersoSimPreferenceManager
				.getPreference(org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_ADDRESS);
		if (address == null) {
			address = org.globaltester.clverify.preferences.PreferenceConstants.CL_VERIFY_ADDRESS_DEFAULT;
		}
		sfeAddress.setStringValue(address);

		addressText = sfeAddress.getTextControl(connectionGroup);
		addressText.setToolTipText(sfeAddressTooltip);

		sfeAddress.getLabelControl(connectionGroup).setToolTipText(sfeAddressTooltip);

		// One empty cell for the label column, so the message starts below the address field. Spacer
		// and message leave the layout together, otherwise the following cells would shift while hidden.
		// A misconfigured technology is an error, not a warning: the simulation cannot be started with it.
		addressValidation = ValidatedInput.bind(addressText, new Ipv4Checker(State.ERROR))
				.withMessageLabel(ValidatedInput.createMessageLabel(connectionGroup, 1, 1));

		addressText.addModifyListener(e -> {
			address = addressText.getText();
			if (doUpdateAlways)
				savePreferences();
		});

		checkboxTraceSocket = new Button(connectionGroup, SWT.CHECK);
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
