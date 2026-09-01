package de.persosim.simulator.perso;

/**
 * eAT profile 02: Alfonso García Paz, Mexican.
 * <p>
 * The data come from the requirement's spreadsheet (2026-07-24_eATs.xlsx, column "Profil02"). What it does
 * not name comes from {@link AbstractProfileAT}: the expiry date, the security EFs, the CA/RI keys and the
 * two data groups of an eAT, DG19 (Nebenbestimmungen I) and DG20 (Nebenbestimmungen II), which the
 * spreadsheet leaves blank.
 * <p>
 * What is particular about this one:
 * <ul>
 * <li>The date of birth is incomplete: only the year is known, so the unknown parts are spaces, which the
 * MRZ writes as &lt; (see AbstractProfile.getMrzLine2of3).</li>
 * <li>The given name carries an i with acute (U+00ED), the address a range of house numbers.</li>
 * </ul>
 */
public class ProfileAT02 extends AbstractProfileAT {

	@Override
	protected void updateMrz(PersonalizationDataContainer persoDataContainer) {
		String documentNumber = "00000AT02";
		// The spreadsheet names no sex.
		String sex = "M";
		// The MRZ carries A-Z and '<' only, so the name stands there without its diacritics.
		String mrzLine3 = "PAZ<<ALFONSO<GARCIA<<<<<<<<<<<";
		String mrz = persoDataContainer.createMrzFromDgs(documentNumber, sex, mrzLine3);

		persoDataContainer.setMrz(mrz);
		persoDataContainer.setEpassDg1PlainData(mrz);
	}

	@Override
	public void setPersoDataContainer() {
		// The base fills the container with the expiry date, the security EFs and the CA/RI key material. The
		// values the spreadsheet names for this eAT are set on top of it.
		super.setPersoDataContainer();

		persoDataContainer.setDg1PlainData("AS");
		persoDataContainer.setDg4PlainData("Alfonso García");
		persoDataContainer.setDg5PlainData("Paz");
		// Exactly eight characters with the unknown parts as spaces, as the ASN.1 date accepts ([0-9 ]{8}).
		persoDataContainer.setDg8PlainData("1969    ");
		persoDataContainer.setDg9PlainData("Tijuana");
		persoDataContainer.setDg10PlainData("MEX");
		// The spreadsheet names no birth name.
		persoDataContainer.setDg13PlainData("");
		persoDataContainer.setDg17StreetPlainData("Klostermark 70-80");
		persoDataContainer.setDg17CityPlainData("Oldenburg");
		persoDataContainer.setDg17StatePlainData("Niedersachsen");
		persoDataContainer.setDg17CountryPlainData("D");
		persoDataContainer.setDg17ZipPlainData("26135");
		persoDataContainer.setDg18PlainData("02760304030000");

		updateMrz(persoDataContainer);
	}
}
