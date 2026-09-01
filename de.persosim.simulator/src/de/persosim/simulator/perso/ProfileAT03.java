package de.persosim.simulator.perso;

/**
 * eAT profile 03: Sofia Perez Esquivel, Uruguayan.
 * <p>
 * The data come from the requirement's spreadsheet (2026-07-24_eATs.xlsx, column "Profil03"). What it does
 * not name comes from {@link AbstractProfileAT} - the expiry date, the security EFs, the CA/RI keys and the two
 * data groups of an eAT, DG19 (Nebenbestimmungen I) and DG20 (Nebenbestimmungen II), which the spreadsheet
 * leaves blank.
 * <p>
 * What is particular about this one:
 * <ul>
 * <li>The place of birth lies outside the country of nationality and carries an o with acute (U+00F3).</li>
 * <li>The date of birth is the first Day of German Unity.</li>
 * </ul>
 */
public class ProfileAT03 extends AbstractProfileAT {

	@Override
	protected void updateMrz(PersonalizationDataContainer persoDataContainer) {
		String documentNumber = "00000AT03";
		// The spreadsheet names no sex.
		String sex = "F";
		// The MRZ carries A-Z and '<' only, so the name stands there without its diacritics.
		String mrzLine3 = "ESQUIVEL<<SOFIA<PEREZ<<<<<<<<<";
		String mrz = persoDataContainer.createMrzFromDgs(documentNumber, sex, mrzLine3);

		persoDataContainer.setMrz(mrz);
		persoDataContainer.setEpassDg1PlainData(mrz);
	}

	@Override
	public void setPersoDataContainer() {
		// The base fills the container with the expiry date, the security EFs and the CA/RI key material.
		// The values the spreadsheet names for this eAT are set on top of it.
		super.setPersoDataContainer();

		persoDataContainer.setDg1PlainData("AF");
		persoDataContainer.setDg4PlainData("Sofia Perez");
		persoDataContainer.setDg5PlainData("Esquivel");
		persoDataContainer.setDg8PlainData("19901003");
		persoDataContainer.setDg9PlainData("Córdoba");
		persoDataContainer.setDg10PlainData("URY");
		// The spreadsheet names no birth name.
		persoDataContainer.setDg13PlainData("");
		persoDataContainer.setDg17StreetPlainData("Poststraße 72");
		persoDataContainer.setDg17CityPlainData("Eisenhüttenstadt");
		persoDataContainer.setDg17StatePlainData("Brandenburg");
		persoDataContainer.setDg17CountryPlainData("D");
		persoDataContainer.setDg17ZipPlainData("15890");
		persoDataContainer.setDg18PlainData("02761200670120");

		updateMrz(persoDataContainer);
	}
}
