
package de.persosim.simulator.adapter.socket.ui.handlers;

import org.eclipse.e4.core.di.annotations.Execute;
import org.eclipse.e4.ui.model.application.ui.basic.MPart;
import org.eclipse.e4.ui.workbench.modeling.EPartService;
import org.eclipse.swt.widgets.Shell;

import de.persosim.driver.connector.ui.parts.ReaderPart;
import de.persosim.simulator.adapter.socket.ui.parts.ConfigCLVerifyADialog;
import de.persosim.simulator.preferences.PreferenceConstants;
import jakarta.inject.Inject;

public class ConfigureCLVerifyAHandler
{

	@Inject
	private EPartService partService;

	@Execute
	public void execute(Shell shell)
	{
		// ID of part as defined in fragment.e4xmi application model
		MPart readerPart = partService.findPart("de.persosim.driver.connector.ui.parts.reader");

		// disable reader while configuring
		if (readerPart.getObject() instanceof ReaderPart mPart) {
			mPart.switchReaderType(PreferenceConstants.ReaderType.NONE, null, true);
		}

		// configuration dialog
		ConfigCLVerifyADialog dialog = new ConfigCLVerifyADialog(shell);
		dialog.open();

		//restart reader
		if (readerPart.getObject() instanceof ReaderPart mPart) {
			mPart.restartReader();
		}
	}
}