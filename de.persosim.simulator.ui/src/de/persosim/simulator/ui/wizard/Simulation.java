package de.persosim.simulator.ui.wizard;

import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

public class Simulation extends Composite {

	private final ProcessWizard wizard;

	public Simulation(Composite parent, int style, UISynchronize sync, ProcessWizard wizard) {
		super(parent, style);
		this.wizard = wizard;
		this.setLayout(new GridLayout(1, false));

		Label info = new Label(this, SWT.WRAP);
		info.setText("Hier kommen später die Simulationselemente hin.");
		info.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
	}
}