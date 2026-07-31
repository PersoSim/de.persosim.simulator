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
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.driver.connector.ui.checkers.ValidatedConfiguration;
import de.persosim.driver.connector.ui.checkers.ValidatedInput;
import de.persosim.simulator.adapter.socket.ui.PreferenceConstants;
import de.persosim.simulator.adapter.socket.ui.vsmartcard.QrViewer;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.checkers.FieldCheckResult.State;
import de.persosim.simulator.checkers.PortChecker;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;

public class ConfigVSmartcardComposite extends Composite implements ValidatedConfiguration {

	private Text port;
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

		setLayout(new GridLayout(2, false));
		createContents(this);
	}

	private void createContents(Composite container) {
		qrViewer = new QrViewer(container, SWT.NONE);
		GridData layoutDataQrViewer = new GridData(SWT.CENTER, SWT.CENTER, true, true);
		layoutDataQrViewer.minimumWidth = 200;
		layoutDataQrViewer.minimumHeight = 200;
		layoutDataQrViewer.horizontalSpan = 2;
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

		// One empty cell for the label column, so the message starts below the port field. Spacer and
		// message leave the layout together, otherwise the following cells would shift while hidden.
		// A misconfigured technology is an error, not a warning: the simulation cannot be started with it.
		portValidation = ValidatedInput.bind(port, new PortChecker(State.ERROR))
				.withMessageLabel(ValidatedInput.createMessageLabel(container, 1, 1));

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
}
