package de.persosim.simulator.perso;

/**
 * eAT profile 01: Kenzaburō Satō, Japanese.
 * <p>
 * The data come from the requirement's spreadsheet (2026-07-24_eATs.xlsx, column "Profil01"). What it does
 * not name comes from {@link AbstractProfileAT} - the expiry date, the security EFs, the CA/RI keys and the two
 * data groups of an eAT, DG19 (Nebenbestimmungen I) and DG20 (Nebenbestimmungen II), which the spreadsheet
 * leaves blank.
 * <p>
 * What is particular about this one:
 * <ul>
 * <li>Vor- und Familienname carry an o with macron (U+014D).</li>
 * <li>The date of birth is the day the first "Bombe" went into service at Bletchley Park.</li>
 * </ul>
 */
public class ProfileAT01 extends AbstractProfileAT {

	@Override
	protected void updateMrz(PersonalizationDataContainer persoDataContainer) {
		String documentNumber = "00000AT01";
		// The spreadsheet names no sex.
		String sex = "M";
		// The MRZ carries A-Z and '<' only, so the name stands there without its diacritics.
		String mrzLine3 = "SATO<<KENZABURO<<<<<<<<<<<<<<<";
		String mrz = persoDataContainer.createMrzFromDgs(documentNumber, sex, mrzLine3);

		persoDataContainer.setMrz(mrz);
		persoDataContainer.setEpassDg1PlainData(mrz);
	}

	@Override
	public void setPersoDataContainer() {
		// The base fills the container with the expiry date, the security EFs and the CA/RI key material. The
		// values the spreadsheet names for this eAT are set on top of it.
		super.setPersoDataContainer();

		persoDataContainer.setDg1PlainData("AR");
		persoDataContainer.setDg4PlainData("Kenzaburō");
		persoDataContainer.setDg5PlainData("Satō");
		persoDataContainer.setDg8PlainData("19400518");
		persoDataContainer.setDg9PlainData("Yokohama");
		persoDataContainer.setDg10PlainData("JPN");
		persoDataContainer.setDg13PlainData("Kawabata");
		persoDataContainer.setDg17StreetPlainData("Dasbachstraße 15 b");
		persoDataContainer.setDg17CityPlainData("Trier");
		persoDataContainer.setDg17StatePlainData("Rheinland-Pfalz");
		persoDataContainer.setDg17CountryPlainData("D");
		persoDataContainer.setDg17ZipPlainData("54292");
		persoDataContainer.setDg18PlainData("02760702110000");

		updateMrz(persoDataContainer);
	}
}
