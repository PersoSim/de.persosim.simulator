package de.persosim.simulator.ui.wizard;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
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
import org.osgi.framework.Bundle;

import de.persosim.simulator.CommandParser;
import de.persosim.simulator.perso.Personalization;

class ProfileMetadata {
	private final String absolutePath;
	private final String filePath;
	private final String fileName;
	private final boolean withOverlayProfile;

	private Personalization perso;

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

	public Personalization loadPerso(boolean haveToReload) {
		if (haveToReload || perso == null) {
			perso = CommandParser.getPerso(absolutePath, withOverlayProfile);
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

	private void createRightArea(Composite parent, Color blue, Color lightGray) {
		Composite rightComposite = new Composite(parent, SWT.BORDER);
		rightComposite.setLayoutData(new GridData(SWT.FILL, SWT.TOP, false, false));
		rightComposite.setData("org.eclipse.e4.ui.css.CssClassName", "rightPanel");

		GridLayout rightLayout = new GridLayout(3, true);
		rightLayout.horizontalSpacing = 20;
		rightLayout.verticalSpacing = 18;
		rightLayout.marginWidth = 10;
		rightLayout.marginHeight = 12;
		rightComposite.setLayout(rightLayout);

		Label headerTable = new Label(rightComposite, SWT.NONE);
		headerTable.setText("Ausgelesene Daten");
		headerTable.setData("org.eclipse.e4.ui.css.CssClassName", "headerTable");

		GridData headerData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		headerData.horizontalSpan = 3;
		headerTable.setLayoutData(headerData);

		createFieldBlock(rightComposite, "Familienname", "MUSTERMANN");
		createFieldBlock(rightComposite, "Geburtsname", "GABLER");
		createFieldBlock(rightComposite, "Vorname(n)", "ERIKA");

		createFieldBlock(rightComposite, "Doktorgrad", "---");
		createFieldBlock(rightComposite, "Geburtsdatum", "12.08.1984");
		createFieldBlock(rightComposite, "Geburtsort", "BERLIN");

		createFieldBlock(rightComposite, "Adresse", "HEIDESTRAßE 17\n51147 KÖLN\nD");
		createFieldBlock(rightComposite, "Dokumentenart", "ID");
		createFieldBlock(rightComposite, "Staatsangehörigkeit", "D");

		createFieldBlock(rightComposite, "Ordens-/\nKünstlername", "---");
		createFieldBlock(rightComposite, "Ausstellender Staat", "D");
		createFieldBlock(rightComposite, "Gültig bis", "30.06.2035");
		new Label(rightComposite, SWT.NONE);
		new Label(rightComposite, SWT.NONE);
	}

	private void createFieldBlock(Composite parent, String labelText, String valueText) {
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
	}

	private void onProfileSelected(String profileName) {
		wizard.setProfileSelection(profileName);
		if (profileFile != null) {
			String absolutePath = profileMetadataList.stream().filter(n -> profileName.equals(n.getFileName()))
					.map(ProfileMetadata::getAbsolutePath).findFirst().orElse("");
			profileFile.setText(absolutePath);
		}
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