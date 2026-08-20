package de.persosim.simulator.ui.handlers;

import org.eclipse.e4.core.di.annotations.Execute;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Shell;

import de.persosim.driver.connector.ui.dialogs.PersoSimFileDialog;

/**
 * This class implements the handler for the select personalization from file menu entry.
 *
 * @author slutters
 *
 */
public class SelectPersoFromFileHandler extends SelectPersoHandler
{
	@Execute
	public void execute(Shell shell)
	{
		// The application's own dialog, not the platform's: its buttons and labels are English whatever the
		// operating system's display language is, and it carries the colour scheme like every other window.
		PersoSimFileDialog dialog = new PersoSimFileDialog(shell, SWT.OPEN);
		dialog.setText("Load Personalization");
		dialog.setFilterExtensions(new String[] { "*.perso", "*.*" });
		dialog.setFilterNames(new String[] { "Personalization files (*.perso)", "All files (*.*)" });
		dialog.setPathMemory(PersoSimFileDialog.MEMORY_PROFILES);

		String pathName = dialog.openDlg();
		if (pathName != null && !pathName.isBlank()) {
			loadPersonalization(pathName, false);
		}
	}
}
