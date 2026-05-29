package de.persosim.simulator.adapter.socket.ui.parts;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.simulator.log.PersoSimLogTags;

public class ConfigCLVerifyADialog extends Dialog {
	private static final String DIALOG_NAME = "PersoSim - Configure CL Verify A";

	private ConfigCLVerifyAComposite content;

	public ConfigCLVerifyADialog(Shell parentShell) {
		super(parentShell);
		BasicLogger.log(DIALOG_NAME + " dialog opened", LogLevel.INFO,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.CLVERIFYA_TAG_ID));
	}

	@Override
	protected Control createDialogArea(Composite parent) {
		Composite container = (Composite) super.createDialogArea(parent);
		GridData containerData = new GridData(GridData.FILL, GridData.FILL, true, false);
		containerData.minimumWidth = 350;
		containerData.horizontalSpan = 1;

		container.setLayoutData(containerData);
		container.setLayout(new GridLayout(1, false));

		content = new ConfigCLVerifyAComposite(container, SWT.NONE, false);

		return container;
	}

	@Override
	protected void createButtonsForButtonBar(Composite parent) {
		Button button = createButton(parent, IDialogConstants.OK_ID, IDialogConstants.OK_LABEL, true);
		button.addListener(SWT.Selection, e -> BasicLogger.log(DIALOG_NAME + " dialog closed", LogLevel.INFO,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.CLVERIFYA_TAG_ID)));
	}

	@Override
	protected boolean isResizable() {
		return true;
	}

	@Override
	protected void handleShellCloseEvent() {
		BasicLogger.log(DIALOG_NAME + " closed", LogLevel.INFO,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.CLVERIFYA_TAG_ID));
		super.handleShellCloseEvent();
	}

	@Override
	protected void configureShell(Shell newShell) {
		super.configureShell(newShell);
		newShell.setText(DIALOG_NAME);
	}

	@Override
	protected void buttonPressed(int buttonId) {
		if (buttonId == IDialogConstants.OK_ID) {
			content.savePreferences();
			okPressed();
		}
	}

	public ConfigCLVerifyAComposite getContent() {
		return content;
	}
}