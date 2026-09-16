package de.persosim.simulator.perso;

import java.util.Locale;

import jakarta.annotation.Nullable;

/**
 * Which profile id belongs to which personalization class and to which shipped file. This is the only
 * place where these three names are related.
 * <p>
 * The relation is a table and is never derived from one of the names, for two reasons:
 * <ul>
 * <li>A file name like {@code nPA_06_H-VON-DREBENBUSCH-DALGOSSEN.perso} contains hyphens and is
 * therefore no Java identifier, and no mechanical rule leads back to {@code ProfileNPA06}.</li>
 * <li>The id is the value of the root element's {@code class} attribute. Attribute values
 * are not name-coded by XStream, while an element name would be: the id {@code nPA_01}
 * written as an element reads {@code <nPA__01>}, because {@code XmlFriendlyNameCoder} doubles an
 * underscore.</li>
 * </ul>
 * The order of the constants is the order in which the application offers the profiles.
 *
 * @see PersonalizationFactory#ROOT_ELEMENT
 */
public enum ProfileId {

	NPA_01("nPA_01", ProfileNPA01.class, "nPA_01_E-MUSTERMANN.perso", "Profile01"),
	NPA_02("nPA_02", ProfileNPA02.class, "nPA_02_A-MUSTERMANN.perso", "Profile02"),
	NPA_03("nPA_03", ProfileNPA03.class, "nPA_03_J-MUSTERMANN.perso", "Profile03"),
	NPA_04("nPA_04", ProfileNPA04.class, "nPA_04_COSIC.perso", "Profile04"),
	NPA_05("nPA_05", ProfileNPA05.class, "nPA_05_A-OEZMEN.perso", "Profile05"),
	NPA_06("nPA_06", ProfileNPA06.class, "nPA_06_H-VON-DREBENBUSCH-DALGOSSEN.perso", "Profile06"),
	NPA_07("nPA_07", ProfileNPA07.class, "nPA_07_A-LERCH.perso", "Profile07"),
	NPA_08("nPA_08", ProfileNPA08.class, "nPA_08_K-HILLEBRANDT.perso", "Profile08"),
	NPA_09("nPA_09", ProfileNPA09.class, "nPA_09_UNDER-16.perso", "Profile09"),
	NPA_10("nPA_10", ProfileNPA10.class, "nPA_10_LONG-FIELDS.perso", "Profile10"),
	NPA_11("nPA_11", ProfileNPA11.class, "nPA_11_EXPIRED.perso", "Profile11"),
	NPA_12("nPA_12", ProfileNPA12.class, "nPA_12_SUPPORTED_CHARACTERS_1.perso", "Profile12"),
	NPA_13("nPA_13", ProfileNPA13.class, "nPA_13_SUPPORTED_CHARACTERS_2.perso", "Profile13"),

	EAT_01("eAT_01", ProfileEAT01.class, "eAT_01_K-SATO.perso", "ProfileAT01"),
	EAT_02("eAT_02", ProfileEAT02.class, "eAT_02_A-PAZ.perso", "ProfileAT02"),
	EAT_03("eAT_03", ProfileEAT03.class, "eAT_03_S-ESQUIVEL.perso", "ProfileAT03"),
	EAT_04("eAT_04", ProfileEAT04.class, "eAT_04_A-MACDIARMID.perso", "ProfileAT04"),
	EAT_05("eAT_05", ProfileEAT05.class, "eAT_05_W-SOYINKA.perso", "ProfileAT05"),

	UB_01("UB_01", ProfileUB01.class, "UB_01_M-MUSTERMANN.perso", "ProfileUB01"),
	UB_02("UB_02", ProfileUB02.class, "UB_02_T-MARTINIK.perso", "ProfileUB02"),
	UB_03("UB_03", ProfileUB03.class, "UB_03_M-GARCIA-LOPEZ.perso", "ProfileUB03"),
	UB_04("UB_04", ProfileUB04.class, "UB_04_P-O-RUDAI.perso", "ProfileUB04"),
	UB_05("UB_05", ProfileUB05.class, "UB_05_A-LAERKE.perso", "ProfileUB05"),

	SP_01("SP_01", ProfileSP01.class, "SP_01_UNSUPPORTED_CHARACTERS_1.perso", "ProfileSP01"),
	SP_02("SP_02", ProfileSP02.class, "SP_02_UNSUPPORTED_CHARACTERS_2.perso", "ProfileSP02"),
	SP_03("SP_03", ProfileSP03.class, "SP_03_PROTOCOL_CAV2_ONLY.perso", "ProfileSP03"),
	SP_04("SP_04", ProfileSP04.class, "SP_04_PROTOCOL_CAV3_ONLY.perso", "ProfileSP04"),
	SP_05("SP_05", ProfileSP05.class, "SP_05_PROTOCOL_CA_NOT_SUPPORTED.perso", "ProfileSP05"),
	SP_06("SP_06", ProfileSP06.class, "SP_06_PROTOCOL_TA_NOT_SUPPORTED.perso", "ProfileSP06"),
	SP_07("SP_07", ProfileSP07.class, "SP_07_DG_ALL_EMPTY.perso", "ProfileSP07"),
	SP_08("SP_08", ProfileSP08.class, "SP_08_DG_SHIFTED.perso", "ProfileSP08"),
	SP_09("SP_09", ProfileSP09.class, "SP_09_DG_DG5_TAG_REMOVED.perso", "ProfileSP09"),

	/** The reference card the simulator loads itself. It carries ProfileNPA01's data and is offered nowhere. */
	GT_REF("GT_REF", DefaultPersoGt.class, "DefaultPersoGt.perso", "DefaultPersoGt");

	/** The suffix of a personalization file, as {@code ProfileHelper.PERSO_FILE_SUFFIX} spells it. */
	private static final String PERSO_FILE_SUFFIX = ".perso";

	/** Where the personalization classes live, for resolving a fully qualified name. */
	private static final String PACKAGE = "de.persosim.simulator.perso.";

	private final String id;
	private final Class<? extends Personalization> persoClass;
	private final String fileName;
	private final String classNameBeforeTheRename;

	ProfileId(String id, Class<? extends Personalization> persoClass, String fileName,
			String classNameBeforeTheRename) {
		this.id = id;
		this.persoClass = persoClass;
		this.fileName = fileName;
		this.classNameBeforeTheRename = classNameBeforeTheRename;
	}

	/** @return the id, i.e. what the root element's {@code class} attribute holds */
	public String id() {
		return id;
	}

	/** @return the personalization class the profile's file deserializes to */
	public Class<? extends Personalization> clazz() {
		return persoClass;
	}

	/** @return the name of the shipped {@code .perso} file */
	public String fileName() {
		return fileName;
	}

	/**
	 * The name this profile's personalization class has in older PersoSim versions ({@code Profile01} for
	 * {@code ProfileNPA01}, {@code ProfileAT02} for {@code ProfileEAT02}, {@code ProfileSpecial01} for
	 * {@code ProfileSP01}, and for the UB profiles and {@code DefaultPersoGt} it is the current name).
	 * <p>
	 * It is needed only to find an overlay profile written by an older PersoSim, which is
	 * named after that class. Otherwise a fresh overlay would be created next to it with newly generated RI
	 * keys, so keys somebody had persisted would silently stop being used.
	 *
	 * @return the class name in older PersoSim versions
	 */
	public String classNameBeforeTheRename() {
		return classNameBeforeTheRename;
	}

	/**
	 * The id of a loaded or freshly built personalization. It names its overlay profile and is written
	 * into its file.
	 * <p>
	 * The class has to match exactly: {@code DefaultPersoGt} extends
	 * {@code ProfileNPA01}, so anything based on assignability would answer with the wrong profile.
	 *
	 * @param persoClass a personalization class, may be {@code null}
	 * @return its id, or {@code null} for a class this table does not know (a profile a user made by
	 *         hand)
	 */
	@Nullable
	public static ProfileId of(@Nullable Class<?> persoClass) {
		if (persoClass == null) {
			return null;
		}
		for (ProfileId profile : values()) {
			if (profile.persoClass.equals(persoClass)) {
				return profile;
			}
		}
		return null;
	}

	/**
	 * Resolves what a caller writes down: a command line's {@code loadperso} argument, the root
	 * element of a {@code .perso} file, an overlay's name. Accepted, in this order:
	 * <ol>
	 * <li>the id itself ({@code nPA_01})</li>
	 * <li>the shipped file name, with or without its suffix ({@code nPA_01_E-MUSTERMANN.perso})</li>
	 * <li>the personalization class, simple or fully qualified ({@code ProfileNPA01},
	 * {@code de.persosim.simulator.perso.ProfileNPA01}), which an old {@code .perso} file has as its root
	 * element, or the name that class has in older PersoSim versions ({@code Profile01}), found in even
	 * older files</li>
	 * <li>a plain profile number, which is the historic {@code loadperso 1} form and means the nPA
	 * profile of that number</li>
	 * </ol>
	 * Names are compared without regard to case, so a hand-typed {@code npa_01} works too.
	 *
	 * @param identifier what to resolve, may be {@code null}
	 * @return the profile it names, or {@code null} if it names none
	 */
	@Nullable
	public static ProfileId of(@Nullable String identifier) {
		if (identifier == null || identifier.isBlank()) {
			return null;
		}
		String wanted = identifier.trim();
		for (ProfileId profile : values()) {
			if (equalsIgnoringCase(profile.id, wanted) || equalsIgnoringCase(profile.fileName, wanted)
					|| equalsIgnoringCase(withoutSuffix(profile.fileName), wanted)
					|| equalsIgnoringCase(profile.persoClass.getSimpleName(), wanted)
					|| equalsIgnoringCase(profile.persoClass.getName(), wanted)
					|| equalsIgnoringCase(profile.classNameBeforeTheRename, wanted)
					|| equalsIgnoringCase(PACKAGE + profile.classNameBeforeTheRename, wanted)) {
				return profile;
			}
		}
		return byNumber(wanted);
	}

	/**
	 * @param identifier a candidate profile number, e.g. {@code 1} or {@code 01}
	 * @return the nPA profile of that number (the historic meaning of {@code loadperso <n>}), or
	 *         {@code null} if the identifier is no number or names no profile
	 */
	@Nullable
	private static ProfileId byNumber(String identifier) {
		int number;
		try {
			number = Integer.parseInt(identifier);
		}
		catch (NumberFormatException e) {
			return null;
		}
		String wantedId = String.format("nPA_%02d", number);
		for (ProfileId profile : values()) {
			if (profile.id.equals(wantedId)) {
				return profile;
			}
		}
		return null;
	}

	private static boolean equalsIgnoringCase(String one, String other) {
		return one.toLowerCase(Locale.ROOT).equals(other.toLowerCase(Locale.ROOT));
	}

	private static String withoutSuffix(String fileName) {
		return fileName.endsWith(PERSO_FILE_SUFFIX)
				? fileName.substring(0, fileName.length() - PERSO_FILE_SUFFIX.length())
				: fileName;
	}
}
