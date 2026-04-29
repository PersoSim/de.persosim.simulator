package de.persosim.simulator.ui.wizard;

import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;

public class PersoSimLogDialog extends Dialog {

	private final UISynchronize sync;

	public PersoSimLogDialog(Shell parentShell, UISynchronize sync) {
		super(parentShell);
		this.sync = sync;
		setShellStyle(SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
	}

	@Override
	protected Control createDialogArea(Composite parent) {
		Composite container = (Composite) super.createDialogArea(parent);
		new PersoSimLogComposite(container, SWT.NONE, sync).setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		return container;
	}

}