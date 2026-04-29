package de.persosim.simulator.ui.parts;

import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.swt.widgets.Composite;

import de.persosim.simulator.ui.wizard.ProcessWizard;
import jakarta.annotation.PostConstruct;
import jakarta.inject.Inject;

public class WizardPart {

	private final UISynchronize sync;

	@Inject
	public WizardPart(UISynchronize sync) {
		this.sync = sync;
	}

	@PostConstruct
	public void createUI(Composite parent) {
		new ProcessWizard(parent, sync);
	}
}