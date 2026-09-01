package de.persosim.simulator.perso;

/**
 * eAT profile 05: Wangari Soyinka, Cabo Verdean.
 * <p>
 * The data come from the requirement's spreadsheet (2026-07-24_eATs.xlsx, column "Profil05"). What it does
 * not name comes from {@link AbstractProfileAT}: the expiry date, the security EFs, the CA/RI keys and the two
 * data groups of an eAT, DG19 (Nebenbestimmungen I) and DG20 (Nebenbestimmungen II), which the spreadsheet
 * leaves blank.
 * <p>
 * What is particular about this one:
 * <ul>
 * <li>The spreadsheet names no region for the address, so the data group carries none.</li>
 * <li>Its community ID is the one place where the spreadsheet is a digit short ("0276 09 05 64 000"). The value
 * below is what CommunityIdMapper computes from the postal code, and the other four agree with the spreadsheet
 * exactly.</li>
 * </ul>
 */
public class ProfileAT05 extends AbstractProfileAT {

	@Override
	protected void updateMrz(PersonalizationDataContainer persoDataContainer) {
		String documentNumber = "00000AT05";
		// The spreadsheet names no sex.
		String sex = "F";
		// The MRZ carries A-Z and '<' only, so the name stands there without its diacritics.
		String mrzLine3 = "SOYINKA<<WANGARI<<<<<<<<<<<<<<";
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
		persoDataContainer.setDg4PlainData("Wangari");
		persoDataContainer.setDg5PlainData("Soyinka");
		persoDataContainer.setDg8PlainData("20000924");
		persoDataContainer.setDg9PlainData("Praia");
		persoDataContainer.setDg10PlainData("CPV");
		// The spreadsheet names no birth name.
		persoDataContainer.setDg13PlainData("");
		persoDataContainer.setDg17StreetPlainData("Frankenstraße 210");
		persoDataContainer.setDg17CityPlainData("Nürnberg");
		persoDataContainer.setDg17CountryPlainData("D");
		persoDataContainer.setDg17ZipPlainData("90461");
		persoDataContainer.setDg18PlainData("02760905640000");

		updateMrz(persoDataContainer);
	}
}
