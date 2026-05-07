package de.persosim.simulator.ui.wizard;

import static org.globaltester.logging.BasicLogger.logException;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.stream.Stream;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.Platform;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;
import org.osgi.framework.Bundle;

import de.persosim.simulator.CommandParser;
import de.persosim.simulator.cardobjects.CardObjectIdentifier;
import de.persosim.simulator.cardobjects.DedicatedFileIdentifier;
import de.persosim.simulator.cardobjects.ElementaryFile;
import de.persosim.simulator.cardobjects.FileIdentifier;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.perso.DefaultPersonalization;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.export.OrderedFileList;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;
import de.persosim.simulator.tlv.PrimitiveTlvDataObject;
import de.persosim.simulator.tlv.TlvConstants;
import de.persosim.simulator.tlv.TlvDataObject;
import de.persosim.simulator.tlv.TlvDataObjectFactory;
import de.persosim.simulator.utils.HexString;

class ProfileMetadata {
	private final String absolutePath;
	private final String filePath;
	private final String fileName;
	private final boolean withOverlayProfile;

	private DefaultPersonalization perso;

	public ProfileMetadata(String absolutePath, boolean withOverlayProfile) {
		this.absolutePath = absolutePath;
		int lastSepPos = absolutePath.lastIndexOf("/");
		filePath = absolutePath.substring(0, lastSepPos);
		fileName = absolutePath.substring(lastSepPos + 1, absolutePath.length());
		this.withOverlayProfile = withOverlayProfile;
	}

	public String getAbsolutePath() {
		return absolutePath;
	}

	public String getFilePath() {
		return filePath;
	}

	public String getFileName() {
		return fileName;
	}

	public DefaultPersonalization getPerso() {
		return loadPerso(false);
	}

	public DefaultPersonalization loadPerso(boolean haveToReload) {
		if (haveToReload || perso == null) {
			perso = (DefaultPersonalization) CommandParser.getPerso(absolutePath, withOverlayProfile);
		}
		return perso;
	}
}

public class ProfileSelection extends Composite {

	public static final String DE_PERSOSIM_SIMULATOR_BUNDLE = "de.persosim.simulator";
	public static final String PERSO_PATH = "personalization/profiles/";

	private static final int INPUT_WIDTH = 180;

	private static final int VALUE_HEIGHT = 22;
	private static final int VALUE_HEIGHT_MULTI = 60;

	private Combo profileCombo;
	private Text profileFile;

	private final ProcessWizard wizard;

	private List<ProfileMetadata> profileMetadataList = new ArrayList<>();

	private Label lblFamilyNameValue;
	private Label lblBirthNameValue;
	private Label lblFirstNamesValue;
	private Label lblTitleValue;
	private Label lblBirthDateValue;
	private Label lblBirthPlaceValue;
	private Label lblAddressValue;
	private Label lblDocumentTypeValue;
	private Label lblNationalityValue;
	private Label lblArtistNameValue;
	private Label lblIssuingStateValue;
	private Label lblValidUntilValue;
	private Composite rightComposite;

	public ProfileSelection(Composite parent, int style, ProcessWizard wizard) {
		super(parent, style);
		this.wizard = wizard;
		setLayout(new GridLayout(1, false));

		Color blue = getDisplay().getSystemColor(SWT.COLOR_BLUE);
		Color lightGray = getDisplay().getSystemColor(SWT.COLOR_WIDGET_LIGHT_SHADOW);

		Composite topComposite = new Composite(this, SWT.NONE);
		topComposite.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		GridLayout topLayout = new GridLayout(2, false);
		topLayout.horizontalSpacing = 100;
		topLayout.marginWidth = 20;
		topLayout.marginHeight = 20;
		topComposite.setLayout(topLayout);

		createLeftArea(topComposite);
		createRightArea(topComposite, blue, lightGray);

		Composite bottomComposite = new Composite(this, SWT.NONE);
		bottomComposite.setLayoutData(new GridData(SWT.END, SWT.TOP, true, false));
	}

	public void init() {
		String selected = profileCombo.getText().trim();
		if (!selected.isEmpty()) {
			onProfileSelected(selected);
		}
	}

	private void populateProfileList() {
		try {
			Bundle plugin = Platform.getBundle(DE_PERSOSIM_SIMULATOR_BUNDLE);
			URL url = plugin.getEntry(PERSO_PATH);
			URL resolvedUrl = FileLocator.resolve(url);

			File folder = new File(resolvedUrl.getFile());

			if (folder.isDirectory()) {
				profileMetadataList = populateProfileList(folder);
			}
		} catch (IOException e) {
			e.printStackTrace();
		}
	}

	private List<ProfileMetadata> populateProfileList(File folder) {
		if (!folder.isDirectory()) {
			throw new IllegalArgumentException("provided File object must be a folder");
		}
		List<ProfileMetadata> profileList = new ArrayList<>();
		Path startPath = Paths.get(folder.getAbsolutePath());
		try (Stream<Path> stream = Files.walk(startPath)) {
			profileList = stream.filter(Files::isRegularFile) // files only
					.map(path -> new ProfileMetadata(path.toAbsolutePath().toString().trim().replace("\\", "/"), true))
					.toList();
		} catch (IOException e) {
			e.printStackTrace();
		}
		return profileList;
	}

	private void createLeftArea(Composite parent) {
		Composite leftComposite = new Composite(parent, SWT.BORDER);
		GridData leftData = new GridData(SWT.BEGINNING, SWT.TOP, false, false);
		leftData.widthHint = 300;
		leftComposite.setLayoutData(leftData);
		leftComposite.setData("org.eclipse.e4.ui.css.CssClassName", "leftPanel");

		GridLayout leftLayout = new GridLayout(1, false);
		leftLayout.verticalSpacing = 10;
		leftLayout.marginWidth = 15;
		leftLayout.marginHeight = 15;
		leftComposite.setLayout(leftLayout);

		Button predefinedPersoTemplate = new Button(leftComposite, SWT.RADIO);
		predefinedPersoTemplate.setText("Predefined Perso Template");
		predefinedPersoTemplate.setSelection(true);

		Label lblSelectTheProfile = new Label(leftComposite, SWT.NONE);
		lblSelectTheProfile.setText("Select the profile:");

		populateProfileList();

		profileCombo = new Combo(leftComposite, SWT.DROP_DOWN | SWT.READ_ONLY);
		profileCombo.setItems(profileMetadataList.stream().map(p -> p.getFileName()).toArray(String[]::new));
		profileCombo.select(1);
		GridData comboData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
		comboData.widthHint = INPUT_WIDTH;
		profileCombo.setLayoutData(comboData);
		profileCombo.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
			String selected = profileCombo.getText().trim();
			if (!selected.isEmpty()) {
				onProfileSelected(selected);
			}
		}));

		Button persoFromFile = new Button(leftComposite, SWT.RADIO); // SWT.PUSH
		persoFromFile.setText("Perso from file");
		persoFromFile.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				if (persoFromFile.getSelection()) {
					onProfileFileSelected();
				}
			}
		});

		Button persoEditor = new Button(leftComposite, SWT.RADIO);
		persoEditor.setText("PersoSim Editor");
		persoEditor.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				onProfileEditorSelected();
			}
		});

		Label lblSelectedFile = new Label(leftComposite, SWT.NONE);
		lblSelectedFile.setText("Selected File:");
		GridData fileLabelData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
		fileLabelData.verticalIndent = 12;
		lblSelectedFile.setLayoutData(fileLabelData);

		profileFile = new Text(leftComposite, SWT.BORDER);
		GridData fileTextData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
		fileTextData.widthHint = INPUT_WIDTH;
		profileFile.setLayoutData(fileTextData);
		profileFile.setText("<not set>");
	}

	private void updateRightArea(DefaultPersonalization perso) {
		if (perso == null) {
			return;
		}

		DedicatedFileIdentifier dfApplEID = new DedicatedFileIdentifier(
				HexString.toByteArray(DefaultPersonalization.AID_EID));

		String familyName = getDatagroupContent(perso, OrderedFileList.FID_DG5, dfApplEID);
		String birthName = getDatagroupContent(perso, OrderedFileList.FID_DG13, dfApplEID);
		String givenNames = getDatagroupContent(perso, OrderedFileList.FID_DG4, dfApplEID);
		String academicTitle = getDatagroupContent(perso, OrderedFileList.FID_DG7, dfApplEID);
		String birthDate = getDatagroupContent(perso, OrderedFileList.FID_DG8, dfApplEID);
		String placeOfBirth = getDatagroupContent(perso, OrderedFileList.FID_DG9, dfApplEID);
		String address = getDatagroupContent(perso, OrderedFileList.FID_DG22, dfApplEID); // aktuell email ???
		String documentType = getDatagroupContent(perso, OrderedFileList.FID_DG1, dfApplEID);
		String nationality = getDatagroupContent(perso, OrderedFileList.FID_DG10, dfApplEID);
		String nomDePlume = getDatagroupContent(perso, OrderedFileList.FID_DG6, dfApplEID);
		String issuingEntity = getDatagroupContent(perso, OrderedFileList.FID_DG2, dfApplEID);
		String validityPeriod = getDatagroupContent(perso, OrderedFileList.FID_DG3, dfApplEID);

		// Example update logic. Adapt the parsing to your actual data structure
		lblFamilyNameValue.setText(extractValueOrDefault(familyName, "---"));
		lblBirthNameValue.setText(extractValueOrDefault(birthName, "---"));
		lblFirstNamesValue.setText(extractValueOrDefault(givenNames, "---"));

		lblTitleValue.setText(extractValueOrDefault(academicTitle, "---"));
		lblBirthDateValue.setText(extractValueOrDefault(birthDate, "---"));
		lblBirthPlaceValue.setText(extractValueOrDefault(placeOfBirth, "---"));

		lblAddressValue.setText(extractValueOrDefault(address, "---"));
		lblDocumentTypeValue.setText(extractValueOrDefault(documentType, "---"));
		lblNationalityValue.setText(extractValueOrDefault(nationality, "---"));

		lblArtistNameValue.setText(extractValueOrDefault(nomDePlume, "---"));
		lblIssuingStateValue.setText(extractValueOrDefault(issuingEntity, "---"));
		lblValidUntilValue.setText(extractValueOrDefault(validityPeriod, "---"));

		rightComposite.layout(true, true);
		redraw();
	}

	private String extractValueOrDefault(String value, String defaultValue) {
		return value == null || value.isBlank() ? defaultValue : value;
	}

	private void createRightArea(Composite parent, Color blue, Color lightGray) {
		rightComposite = new Composite(parent, SWT.BORDER);
		rightComposite.setLayoutData(new GridData(SWT.FILL, SWT.TOP, false, false));
		rightComposite.setData("org.eclipse.e4.ui.css.CssClassName", "rightPanel");

		GridLayout rightLayout = new GridLayout(3, true);
		rightLayout.horizontalSpacing = 20;
		rightLayout.verticalSpacing = 18;
		rightLayout.marginWidth = 10;
		rightLayout.marginHeight = 12;
		rightComposite.setLayout(rightLayout);

		Label headerTable = new Label(rightComposite, SWT.NONE);
		headerTable.setText("Retreived Data");
		headerTable.setData("org.eclipse.e4.ui.css.CssClassName", "headerTable");

		GridData headerData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		headerData.horizontalSpan = 3;
		headerTable.setLayoutData(headerData);

		lblFamilyNameValue = createFieldBlock(rightComposite, "Family name", "MUSTERMANN");
		lblBirthNameValue = createFieldBlock(rightComposite, "Brith name", "GABLER");
		lblFirstNamesValue = createFieldBlock(rightComposite, "Given name(s)", "ERIKA");

		lblTitleValue = createFieldBlock(rightComposite, "Doctoral degree", "---");
		lblBirthDateValue = createFieldBlock(rightComposite, "Date of birth", "12.08.1984");
		lblBirthPlaceValue = createFieldBlock(rightComposite, "Place of birth", "BERLIN");

		lblAddressValue = createFieldBlock(rightComposite, "Address", "HEIDESTRAßE 17\n51147 KÖLN\nD");
		lblDocumentTypeValue = createFieldBlock(rightComposite, "Document type", "ID");
		lblNationalityValue = createFieldBlock(rightComposite, "Nationality", "D");

		lblArtistNameValue = createFieldBlock(rightComposite, "Religious/\nartistic name", "---");
		lblIssuingStateValue = createFieldBlock(rightComposite, "Issuing country", "D");
		lblValidUntilValue = createFieldBlock(rightComposite, "Valid until", "30.06.2035");
	}

	private Label createFieldBlock(Composite parent, String labelText, String valueText) {
		Composite fieldComposite = new Composite(parent, SWT.NONE);
		GridData fieldData = new GridData(SWT.BEGINNING, SWT.TOP, false, false);
		fieldData.widthHint = 150;
		fieldComposite.setLayoutData(fieldData);

		GridLayout fieldLayout = new GridLayout(1, false);
		fieldLayout.marginWidth = 0;
		fieldLayout.marginHeight = 0;
		fieldLayout.verticalSpacing = 12;
		fieldComposite.setLayout(fieldLayout);

		Label lbl = new Label(fieldComposite, SWT.NONE);
		lbl.setText(labelText);
		lbl.setData("org.eclipse.e4.ui.css.CssClassName", "fieldHeader");
		lbl.setLayoutData(new GridData(SWT.BEGINNING, SWT.TOP, false, false));

		Label value = new Label(fieldComposite, SWT.WRAP);
		value.setText(valueText);
		value.setData("org.eclipse.e4.ui.css.CssClassName", "fieldValue");

		GridData valueData = new GridData(SWT.BEGINNING, SWT.TOP, false, false);
		valueData.widthHint = 100;
		valueData.heightHint = valueText.contains("\n") ? VALUE_HEIGHT_MULTI : VALUE_HEIGHT;
		value.setLayoutData(valueData);

		return value;
	}

	private void onProfileSelected(String profileName) {
		wizard.setProfileSelection(profileName);
		if (profileFile != null) {
			String absolutePath = profileMetadataList.stream().filter(n -> profileName.equals(n.getFileName()))
					.map(ProfileMetadata::getAbsolutePath).findFirst().orElse("");
			profileFile.setText(absolutePath);
		}

		ProfileMetadata metadata = profileMetadataList.stream().filter(n -> profileName.equals(n.getFileName()))
				.findFirst().orElse(null);
		if (metadata == null) {
			return;
		}

		DefaultPersonalization perso = metadata.getPerso();

		updateRightArea(perso);
	}

	public String getDatagroupContent(Personalization perso, String fidAsString, CardObjectIdentifier dfParent) {
		String dgContent = null;
		try {
			ElementaryFile ef = PersonalizationHelper.getElementaryFileFromPerso(perso,
					new FileIdentifier(HexString.toByteArray(fidAsString)).getFileIdentifier(), dfParent);
			if (ef == null) {
				return null;
			}
			TlvDataObject obj = TlvDataObjectFactory.createTLVDataObject(ef.getContent());
			StringJoiner joiner = new StringJoiner(", ");
			extractPrimitiveStrings(joiner, obj);
			dgContent = joiner.toString();
		} catch (AccessDeniedException e) {
			logException(e.getMessage(), e, LogLevel.ERROR,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}
		return dgContent;
	}

	private void extractPrimitiveStrings(StringJoiner joiner, TlvDataObject data) {
		if (data instanceof PrimitiveTlvDataObject primitiveData) {
			joiner.add(getStringFromTlv(primitiveData));
		} else if (data instanceof ConstructedTlvDataObject constructedData) {
			for (TlvDataObject current : constructedData.getTlvDataObjectContainer().getTlvObjects()) {
				extractPrimitiveStrings(joiner, current);
			}
		}
	}

	private String getStringFromTlv(PrimitiveTlvDataObject tlv) {
		if (tlv.getTlvTag().equals(TlvConstants.TAG_IA5_STRING)
				|| tlv.getTlvTag().equals(TlvConstants.TAG_PRINTABLE_STRING)
				|| tlv.getTlvTag().equals(TlvConstants.TAG_NUMERIC_STRING)) {
			return new String(tlv.getValueField(), StandardCharsets.US_ASCII);
		} else if (tlv.getTlvTag().equals(TlvConstants.TAG_UTF8_STRING)) {
			return new String(tlv.getValueField(), StandardCharsets.UTF_8);
		}
		return new String(tlv.getValueField());
	}

	private void onProfileFileSelected() {
		FileDialog fileDialog = new FileDialog(getShell(), SWT.OPEN);
		fileDialog.setText("Select a profile file");
		fileDialog.setFilterExtensions(new String[] { "*.perso", "*.*" });
		fileDialog.setFilterNames(new String[] { "Perso files (*.perso)", "All files (*.*)" });

		String filePath = fileDialog.open();
		if (filePath != null && !filePath.trim().isEmpty()) {
			profileCombo.clearSelection();
			profileCombo.deselectAll();
			wizard.setProfileSelection(new ProfileMetadata(filePath.trim().replace("\\", "/"), false).getFileName());
			profileFile.setText(filePath);
		}
	}

	private void onProfileEditorSelected() {
		wizard.setProfileSelection("<PersoSimEditor>");
		profileCombo.clearSelection();
		profileCombo.deselectAll();
		profileFile.setText("<PersoSimEditor>");
	}
}