package de.persosim.simulator.perso;

/**
 * eAT profile 04: Dr. Alanis MacDiarmid, New Zealander.
 * <p>
 * The data come from the requirement's spreadsheet (2026-07-24_eATs.xlsx, column "Profil04"). What it does
 * not name comes from {@link AbstractProfileAT}: the expiry date, the security EFs, the CA/RI keys and the two
 * data groups of an eAT, DG19 (Nebenbestimmungen I) and DG20 (Nebenbestimmungen II), which the spreadsheet
 * leaves blank.
 * <p>
 * What is particular about this one:
 * <ul>
 * <li>The only one of the five with a doctoral degree (DG7).</li>
 * <li>The spreadsheet writes the street over two lines (barracks, then building and street). The data group holds
 * one string, so the lines are joined by a comma.</li>
 * <li>The date of birth is the day the Zentralstelle fuer das Chiffrierwesen was renamed, which later became the
 * BSI.</li>
 * </ul>
 */
public class ProfileAT04 extends AbstractProfileAT {

	@Override
	protected void updateMrz(PersonalizationDataContainer persoDataContainer) {
		String documentNumber = "00000AT04";
		// The spreadsheet names no sex.
		String sex = "F";
		// The MRZ carries A-Z and '<' only, so the name stands there without its diacritics.
		String mrzLine3 = "MACDIARMID<<ALANIS<<<<<<<<<<<<";
		String mrz = persoDataContainer.createMrzFromDgs(documentNumber, sex, mrzLine3);

		persoDataContainer.setMrz(mrz);
		persoDataContainer.setEpassDg1PlainData(mrz);
	}

	@Override
	public void setPersoDataContainer() {
		// The base fills the container with the expiry date, the security EFs and the CA/RI key material.
		// The values the spreadsheet names for this eAT are set on top of it.
		super.setPersoDataContainer();

		persoDataContainer.setDg1PlainData("AR");
		persoDataContainer.setDg4PlainData("Alanis");
		persoDataContainer.setDg5PlainData("MacDiarmid");
		persoDataContainer.setDg7PlainData("Dr.");
		persoDataContainer.setDg8PlainData("19890601");
		persoDataContainer.setDg9PlainData("Wellington City");
		persoDataContainer.setDg10PlainData("NZL");
		persoDataContainer.setDg13PlainData("Rutherford");
		persoDataContainer.setDg17StreetPlainData("Graf-Stauffenberg-Kaserne, Gebäude 80, Binger Str. 28");
		persoDataContainer.setDg17CityPlainData("Sigmaringen");
		persoDataContainer.setDg17StatePlainData("Baden-Württemberg");
		persoDataContainer.setDg17CountryPlainData("D");
		persoDataContainer.setDg17ZipPlainData("72488");
		persoDataContainer.setDg18PlainData("02760804370104");

		updateMrz(persoDataContainer);
	}
}
