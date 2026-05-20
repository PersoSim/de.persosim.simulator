package de.persosim.simulator.adapter.socket.ui.handlers;

import org.eclipse.e4.core.di.annotations.CanExecute;
import org.eclipse.e4.core.di.annotations.Execute;
import org.eclipse.e4.ui.model.application.ui.basic.MPart;
import org.eclipse.e4.ui.model.application.ui.menu.MItem;
import org.eclipse.e4.ui.model.application.ui.menu.MMenuItem;
import org.eclipse.e4.ui.workbench.modeling.EPartService;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.driver.connector.CommManager;
import de.persosim.driver.connector.ui.parts.ReaderPart;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.preferences.PreferenceConstants;
import de.persosim.simulator.preferences.PreferenceConstants.ReaderType;
import jakarta.inject.Inject;

public class VSmartcardHandler
{
	public static final String NAME = PreferenceConstants.PREF_COMM_TYPE_VSMARTCARD;
	private EPartService partService;

	@Inject
	public VSmartcardHandler(EPartService partService)
	{
		this.partService = partService;
	}

	@CanExecute
	public boolean checkState(final MItem mItem)
	{
		// ID of part as defined in fragment.e4xmi application model
		MPart readerPart = partService.findPart("de.persosim.driver.connector.ui.parts.reader");
		if (readerPart.getObject() instanceof ReaderPart mPart) {
			mItem.setSelected(NAME.equals(mPart.getCurrentCommType()));
		}
		return true;
	}

	@Execute
	public void execute(MMenuItem menuItem)
	{
		boolean isSelected = menuItem.isSelected();
		BasicLogger.log("VSmartcard interface menu entry selected: " + !isSelected, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.VSMARTCARD_TAG_ID));
		// ID of part as defined in fragment.e4xmi application model
		MPart readerPart = partService.findPart("de.persosim.driver.connector.ui.parts.reader");
		if (readerPart.getObject() instanceof ReaderPart mPart) {
			mPart.switchReaderType(ReaderType.EXTERNAL, CommManager.getCommForType(NAME), isSelected);
		}
	}

}
