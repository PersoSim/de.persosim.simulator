package de.persosim.simulator.perso;

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.annotation.Nullable;

/**
 * What each shipped profile is for, in one sentence: the text the wizard shows as a tooltip for
 * the selected profile and the generated profile overview prints under its name.
 * <p>
 * It lives in the core, not next to one of its two readers, because both have to show the same text: the
 * application (Profile Selection page, Retrieved Data header) and the document
 * {@code perso.ProfileOverview} writes. The texts are plain text: a tooltip cannot show
 * markup, and the document escapes what it prints anyway.
 * <p>
 * The key is the profile's file name, which both callers have at hand. A profile
 * this build does not know (one a user made by hand) has no purpose text.
 */
public final class ProfilePurpose {

	private static final Map<String, String> PURPOSE = purposes();

	private ProfilePurpose() {
		// utility class
	}

	/**
	 * @param fileName the profile's file name, e.g. {@code nPA_01_E-MUSTERMANN.perso}
	 * @return what that profile is for, or {@code null} where nothing is written down about it
	 */
	@Nullable
	public static String of(@Nullable String fileName) {
		return fileName == null ? null : PURPOSE.get(fileName);
	}

	/**
	 * @param profile the profile
	 * @return what it is for, or {@code null} where nothing is written down about it
	 */
	@Nullable
	public static String of(@Nullable ProfileId profile) {
		return profile == null ? null : PURPOSE.get(profile.fileName());
	}

	/** @return the file names that carry a purpose text, in the order the profiles are offered */
	public static Map<String, String> all() {
		return PURPOSE;
	}

	private static Map<String, String> purposes() {
		Map<String, String> purpose = new LinkedHashMap<>();
		purpose.put("nPA_01_E-MUSTERMANN.perso",
				"The plain reference card: every field set, ordinary lengths.");
		purpose.put("nPA_02_A-MUSTERMANN.perso",
				"No nationality and no birth name: a card issued before 01.11.2019, when DG10 was "
				+ "optional. Also the only profile with a five-digit transport PIN, which has to be changed "
				+ "before the eID function is used.");
		purpose.put("nPA_03_J-MUSTERMANN.perso",
				"Three given names, a compound family name, a religious name and a doctoral degree.");
		purpose.put("nPA_04_COSIC.perso",
				"Given names replaced by \"---\" and a partial date of birth (year and month only).");
		purpose.put("nPA_05_A-OEZMEN.perso",
				"Date of birth reduced to the year, no nationality, ß/ẞ in the data.");
		purpose.put("nPA_06_H-VON-DREBENBUSCH-DALGOSSEN.perso",
				"Hyphenated given name, nobiliary particles and two stacked doctoral degrees.");
		purpose.put("nPA_07_A-LERCH.perso",
				"No street: the residence is a municipality only. Long place of birth with an "
				+ "abbreviation.");
		purpose.put("nPA_08_K-HILLEBRANDT.perso",
				"\"No residence in Germany\": DG17 carries that marker, so DG18 stays empty.");
		purpose.put("nPA_09_UNDER-16.perso",
				"Underage holder and a validity that ends earlier than the rest.");
		purpose.put("nPA_10_LONG-FIELDS.perso",
				"Maximum field lengths everywhere, as the layout and encoding stress case.");
		purpose.put("nPA_11_EXPIRED.perso",
				"Validity already elapsed: the expired-document case.");
		purpose.put("nPA_12_SUPPORTED_CHARACTERS_1.perso",
				"First half of the permitted character set (DIN 91379 as BSI TR-03123 part 3 restricts "
				+ "it): the data groups list characters in ascending order, no words.");
		purpose.put("nPA_13_SUPPORTED_CHARACTERS_2.perso",
				"Second half of the permitted character set. With nPA_12 it makes up the complete set, "
				+ "including the characters only places and titles may carry.");
		purpose.put("SP_01_UNSUPPORTED_CHARACTERS_1.perso",
				"Only characters that are not permitted in the text fields (DIN 91379 characters the eID "
				+ "datatypes exclude, plus the three the TR-03123 schema excludes) - the rejection case. The "
				+ "structural data stay valid: document type, nationality, dates, country and ZIP of the "
				+ "address.");
		purpose.put("SP_02_UNSUPPORTED_CHARACTERS_2.perso",
				"nPA_01 carrying the three characters the TR-03123 schema excludes from the datatypes A "
				+ "and B (U+0113/U+014D with U+030D, U+1E17) - appended to the given name in DG4 and as the "
				+ "doctoral degree in DG7, i.e. a rejection in an otherwise ordinary card.");
		purpose.put("SP_03_PROTOCOL_CAV2_ONLY.perso",
				"nPA_01 offering only Chip Authentication v2: CAv3 is neither announced nor executed, and "
				+ "the Pseudonymous Signature Authentication goes with it (it needs CAv3). EF.CardAccess "
				+ "was regenerated, so the announcement matches the protocol list.");
		purpose.put("SP_04_PROTOCOL_CAV3_ONLY.perso",
				"nPA_01 offering only Chip Authentication v3: CAv2 is neither announced nor executed.");
		purpose.put("SP_05_PROTOCOL_CA_NOT_SUPPORTED.perso",
				"nPA_01 without any Chip Authentication (neither CAv2 nor CAv3) and without the "
				+ "Pseudonymous Signature Authentication, which needs CAv3. EF.CardAccess carries no "
				+ "ChipAuthenticationInfo and no CA key at all.");
		purpose.put("SP_06_PROTOCOL_TA_NOT_SUPPORTED.perso",
				"nPA_01 without Terminal Authentication: no TerminalAuthenticationInfo is announced, "
				+ "while CAv2 and CAv3 are both offered as in nPA_01.");
		purpose.put("SP_07_DG_ALL_EMPTY.perso",
				"nPA_01 with every field of every data group empty. The data groups are present but carry "
				+ "nothing, which a terminal has to tell apart from an absent data group. The MRZ carries "
				+ "nPA_01's data with the profile's own document number, so PACE with the MRZ still works.");
		purpose.put("SP_08_DG_SHIFTED.perso",
				"nPA_01 with the content of every data group moved one field on, in the order the "
				+ "Retrieved Data view shows them (DG5, DG13, DG4, DG7, ..., DG18, back to DG5). "
				+ "Every field is wrong. All but DG2 and DG8 are filled, as they receive nPA_01's empty DG6 and DG7.");
		purpose.put("SP_09_DG_DG5_TAG_REMOVED.perso",
				"nPA_01 with DG5 stored without its data group tag. The file holds the bare UTF8String "
				+ "instead of tag 65 wrapping it. All other data groups are nPA_01's.");
		purpose.put("UB_01_M-MUSTERMANN.perso",
				"eID card for union citizens, Finnish nationality, German address.");
		purpose.put("UB_02_T-MARTINIK.perso",
				"Czech nationality with an address in the United Kingdom. DG18 is the country code "
				+ "alone.");
		purpose.put("UB_03_M-GARCIA-LOPEZ.perso",
				"Spanish nationality, religious name and doctoral degree, German address.");
		purpose.put("UB_04_P-O-RUDAI.perso",
				"Irish nationality, partial date of birth, artistic name.");
		purpose.put("UB_05_A-LAERKE.perso",
				"Norwegian nationality with a Finnish address. Nationality, residence and DG18 all "
				+ "differ.");
		purpose.put("eAT_01_K-SATO.perso",
				"eAT (residence permit), Japanese nationality. The given and family name contain an o with "
				+ "macron.");
		purpose.put("eAT_02_A-PAZ.perso",
				"eAT with an incomplete date of birth (year only), i with acute in the given name and a "
				+ "range of house numbers in the address.");
		purpose.put("eAT_03_S-ESQUIVEL.perso",
				"eAT whose place of birth lies outside the country of nationality, with o with acute.");
		purpose.put("eAT_04_A-MACDIARMID.perso",
				"eAT with a doctoral degree and an address whose street the spreadsheet writes over two "
				+ "lines.");
		purpose.put("eAT_05_W-SOYINKA.perso",
				"eAT with Cabo Verdean nationality, whose address carries no region.");
		return java.util.Collections.unmodifiableMap(purpose);
	}
}
