package de.persosim.simulator.perso;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.NoSuchAlgorithmException;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import de.persosim.simulator.cardobjects.AuthObjectIdentifier;
import de.persosim.simulator.cardobjects.ByteDataAuxObject;
import de.persosim.simulator.cardobjects.CardFile;
import de.persosim.simulator.cardobjects.CardObject;
import de.persosim.simulator.cardobjects.ChangeablePasswordAuthObject;
import de.persosim.simulator.cardobjects.DateAuxObject;
import de.persosim.simulator.cardobjects.DedicatedFile;
import de.persosim.simulator.cardobjects.ElementaryFile;
import de.persosim.simulator.cardobjects.FileIdentifier;
import de.persosim.simulator.cardobjects.Iso7816LifeCycleState;
import de.persosim.simulator.cardobjects.KeyIdentifier;
import de.persosim.simulator.cardobjects.KeyPairObject;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.cardobjects.MrzAuthObject;
import de.persosim.simulator.cardobjects.OidIdentifier;
import de.persosim.simulator.cardobjects.PasswordAuthObjectWithRetryCounter;
import de.persosim.simulator.cardobjects.ShortFileIdentifier;
import de.persosim.simulator.documents.Mrz;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.protocols.auxVerification.AuxOid;
import de.persosim.simulator.protocols.ca.Ca;
import de.persosim.simulator.protocols.ri.Ri;
import de.persosim.simulator.protocols.ta.CertificateRole;
import de.persosim.simulator.protocols.ta.RelativeAuthorization;
import de.persosim.simulator.protocols.ta.TerminalType;
import de.persosim.simulator.seccondition.OrSecCondition;
import de.persosim.simulator.seccondition.PaceSecurityCondition;
import de.persosim.simulator.seccondition.PaceWithPasswordRunningSecurityCondition;
import de.persosim.simulator.seccondition.PaceWithPasswordSecurityCondition;
import de.persosim.simulator.seccondition.SecCondition;
import de.persosim.simulator.seccondition.TaSecurityCondition;
import de.persosim.simulator.tlv.Asn1;
import de.persosim.simulator.tlv.Asn1DateWrapper;
import de.persosim.simulator.tlv.Asn1IcaoCountryWrapper;
import de.persosim.simulator.tlv.Asn1IcaoStringWrapper;
import de.persosim.simulator.tlv.Asn1Utf8StringWrapper;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;
import de.persosim.simulator.tlv.PrimitiveTlvDataObject;
import de.persosim.simulator.tlv.TlvDataObject;
import de.persosim.simulator.tlv.TlvDataObjectFactory;
import de.persosim.simulator.tlv.TlvTag;
import de.persosim.simulator.utils.BitField;
import de.persosim.simulator.utils.HexString;
import de.persosim.simulator.utils.Utils;

public abstract class AbstractProfile extends DefaultPersoTestPki {

	/** Fixed text written into the {@code A2} "no place info" variant when persisted to a file. */
	public static final String NO_PLACE_INFO_MARKER = "keine Wohnung in Deutschland";

	/** GeneralPlace CHOICE tags (TR-03110-4): the address sequence, free text, no place info. */
	private static final byte TAG_FREE_TEXT_PLACE = (byte) 0xA1;
	private static final byte TAG_NO_PLACE_INFO = (byte) 0xA2;
	/** Context tags of the optional fields within the GeneralPlace sequence. */
	private static final byte TAG_STREET = (byte) 0xAA;
	private static final byte TAG_CITY = (byte) 0xAB;
	private static final byte TAG_STATE = (byte) 0xAC;
	private static final byte TAG_COUNTRY = (byte) 0xAD;
	private static final byte TAG_ZIP = (byte) 0xAE;

	private static final String DEFAULT_PUK = "9876543210";
	private static final String DEFAULT_CAN = "500540";
	private static final String DEFAULT_PIN = "123456";
	/** Initial value of the PUK's own reset retry counter: how often the PUK may be used. */
	protected static final int PUK_RESET_RETRY_COUNTER = 10;
	/**
	 * How long the PIN of a card in the field is. A transport PIN is one digit shorter and has to be
	 * changed into a full-length one before the eID function is used, so the PIN object of a profile that ships one
	 * has to accept both lengths (see where it is built).
	 */
	private static final int PIN_LENGTH = 6;
	protected PersonalizationDataContainer persoDataContainer;

	public abstract void setPersoDataContainer();

	public void initPersonalizationDataContainer() {
		if (persoDataContainer == null) {
			setPersoDataContainer();
		}
	}

	public String getPin() {
		return DEFAULT_PIN;
	}

	public String getCan() {
		return DEFAULT_CAN;
	}

	public String getPuk() {
		return DEFAULT_PUK;
	}

	public static String getMrzLine1of3(String documentType, String issuingCountry, String documentNumber) {
		if (documentType == null || documentType.isEmpty() || documentType.length() > 2) {
			throw new IllegalArgumentException("document type must be 1 or 2 characters long");
		}
		if (issuingCountry == null || issuingCountry.isEmpty() || issuingCountry.length() > 3) {
			throw new IllegalArgumentException("issuing country must be between 1 and 3 characters long");
		}
		if (documentNumber == null || documentNumber.length() != 9) {
			throw new IllegalArgumentException("document number must be exactly 9 characters long");
		}

		StringBuilder line1 = new StringBuilder(30);

		line1.append(documentType);
		if (documentType.length() == 1) {
			line1.append(Mrz.Filler);
		}

		line1.append(issuingCountry);
		for (int i = issuingCountry.length(); i < 3; i++) {
			line1.append(Mrz.Filler);
		}

		line1.append(documentNumber);
		line1.append(checkDigit(documentNumber));

		for (int i = 0; i < 15; i++) {
			line1.append(Mrz.Filler);
		}

		return line1.toString();
	}

	/**
	 * Builds line 2 of a TD1 MRZ. Expects the full dates as YYYYMMDD (spaces for unknown parts of the
	 * date of birth), the already built line 1, and tolerates missing sex/nationality (filler per
	 * ICAO 9303).
	 */
	public static String getMrzLine2of3(String mrzLine1, String dob, String sex, String doe, String nation) {
		if (mrzLine1 == null || mrzLine1.length() != 30) {
			throw new IllegalArgumentException("MRZ line 1 must be exactly 30 characters long");
		}
		if (dob == null || dob.length() != 8) {
			throw new IllegalArgumentException("date of birth must be exactly 8 characters long (YYYYMMDD)");
		}
		if (doe == null || doe.length() != 8) {
			throw new IllegalArgumentException("date of expiry must be exactly 8 characters long (YYYYMMDD)");
		}
		if (sex != null && sex.length() > 1) {
			throw new IllegalArgumentException("sex must be a single character");
		}
		if (nation != null && nation.length() > 3) {
			throw new IllegalArgumentException("nationality must be at most 3 characters long");
		}

		// YYMMDD from YYYYMMDD. An incompletely known date of birth carries spaces, which are filler in
		// the MRZ (see the comparison-date handling for age verification).
		String dobField = dob.substring(2).replace(" ", Mrz.Filler);
		String doeField = doe.substring(2);

		// A profile that carries no nationality at all leaves DG10 unset, and concatenating that null would
		// put the four characters "null" into the MRZ.
		// ICAO 9303 fills a field it has no value for, and everything behind the nationality is filler up
		// to the check digit anyway, so the filler is both correct and indistinguishable from a profile
		// that sets an empty string (as ProfileNPA05 does).
		String nationality = nation == null || nation.isBlank() ? Mrz.Filler.repeat(3) : nation;
		// The same for the sex: an unspecified one is the filler in ICAO 9303 (ProfileEAT04 ships one), and
		// concatenating a null would again write the four characters "null".
		String sexField = sex == null || sex.isBlank() ? Mrz.Filler : sex;

		StringBuilder line2 = new StringBuilder(30);
		line2.append(dobField).append(checkDigit(dobField))
				.append(sexField)
				.append(doeField).append(checkDigit(doeField))
				.append(nationality);
		// Optional data: filler up to position 29, built with a single repeat.
		line2.append(Mrz.Filler.repeat(29 - line2.length()));

		// Composite check digit, taken from the built lines at the positions ICAO 9303 names for TD1: line 1
		// positions 6-30, line 2 positions 1-7, 9-15 and 19-29. Reading the ranges from the final lines keeps the
		// computation correct even if the optional data stops being all filler.
		String composite = mrzLine1.substring(5)
				+ line2.substring(0, 7)
				+ line2.substring(8, 15)
				+ line2.substring(18, 29);
		line2.append(checkDigit(composite));

		return line2.toString();
	}

	/** The ICAO 9303 check digit of the given field, as the character to append. */
	private static char checkDigit(String field) {
		return (char) Mrz.computeChecksum(field.getBytes(), 0, field.length());
	}

	/** The document-side MRZ input: line 1 plus the expiry date in line 2. */
	public record MrzDocumentData(String documentType, String issuingCountry,
			String documentNumber, String dateOfExpiry) {}

	/** The holder-side MRZ input of line 2. */
	public record MrzHolderData(String dateOfBirth, String sex, String nationality) {}

	public static String getMrz(MrzDocumentData document, MrzHolderData holder, String mrzLine3) {
		String mrzLine1 = getMrzLine1of3(document.documentType(), document.issuingCountry(),
				document.documentNumber());
		String mrzLine2 = getMrzLine2of3(mrzLine1, holder.dateOfBirth(), holder.sex(),
				document.dateOfExpiry(), holder.nationality());
		return mrzLine1 + mrzLine2 + mrzLine3;
	}

	@Override
	public MasterFile buildObjectTree() throws AccessDeniedException {
		initPersonalizationDataContainer();
		MasterFile objectTree = super.buildObjectTree();
		addEfCardAccess(objectTree);
		addEfCardSecurity(objectTree);
		addEfChipSecurity(objectTree);
		return objectTree;
	}

	@Override
	public boolean isPinEnabled() {
		initPersonalizationDataContainer();
		return persoDataContainer.isPinEnabled();
	}
	@Override
	protected void addEpassDatagroup1(DedicatedFile ePassAppl) throws AccessDeniedException {
		String mrz = persoDataContainer.getEpassDg1PlainData();
		if (mrz == null)
			return;
		byte[] mrzPlainBytes = mrz.getBytes(StandardCharsets.US_ASCII);

		ConstructedTlvDataObject ePassDg1 = new ConstructedTlvDataObject(new TlvTag((byte) 0x61));
		PrimitiveTlvDataObject ePassDg1Sub = new PrimitiveTlvDataObject(new TlvTag(new byte[]{(byte) 0x5F, (byte) 0x1F}), mrzPlainBytes);
		ePassDg1.addTlvDataObject(ePassDg1Sub);

		// ePass DG1
		CardFile epassDg1 = new ElementaryFile(
				new FileIdentifier(0x0101),
				new ShortFileIdentifier(0x01),
				ePassDg1.toByteArray(),
				new PaceSecurityCondition(),
				SecCondition.DENIED,
				SecCondition.DENIED);
		ePassAppl.addChild(epassDg1);
	}

	@Override
	protected void addAuthObjects(MasterFile mf) throws NoSuchAlgorithmException,
			IOException, AccessDeniedException {
		if (persoDataContainer.getMrz() != null) {
			MrzAuthObject mrz = new MrzAuthObject(
					new AuthObjectIdentifier(1),
					persoDataContainer.getMrz());
			mf.addChild(mrz);
		}

		ChangeablePasswordAuthObject can = getCanAuthObject();
		mf.addChild(can);

		PasswordAuthObjectWithRetryCounter pin = getPinAuthObject();
		mf.addChild(pin);

		if (!isPinEnabled()) {
			pin.updateLifeCycleState(Iso7816LifeCycleState.CREATION_OPERATIONAL_DEACTIVATED);
		}

		ChangeablePasswordAuthObject puk = new ChangeablePasswordAuthObject(
				new AuthObjectIdentifier(ID_PUK), DEFAULT_PUK.getBytes(StandardCharsets.UTF_8),
				"PUK", 10, 10, SecCondition.DENIED, SecCondition.DENIED, getPukResetRetryCounter());
		mf.addChild(puk);
	}

	protected PasswordAuthObjectWithRetryCounter getPinAuthObject() {
		// The minimum comes from the PIN the profile actually ships: a profile with an ordinary PIN gets
		// 6..6 as before, while one shipping a transport PIN gets 5..6, so the shorter PIN is valid as it is
		// and Change Reference Data can turn it into a full-length one. Deriving it means the two can never
		// contradict each other.
		return new PasswordAuthObjectWithRetryCounter(new AuthObjectIdentifier(3),
				getPin().getBytes(StandardCharsets.UTF_8), "PIN", getPin().length(), PIN_LENGTH, 3,
				new TaSecurityCondition(TerminalType.AT,
						new RelativeAuthorization(CertificateRole.TERMINAL, new BitField(38).flipBit(5))),
				new OrSecCondition(new PaceWithPasswordSecurityCondition("PIN"), new PaceWithPasswordSecurityCondition("PUK")),
				new PaceWithPasswordSecurityCondition("PUK"),
				new PaceWithPasswordRunningSecurityCondition("PIN"));
	}

	protected ChangeablePasswordAuthObject getCanAuthObject() {
		return new ChangeablePasswordAuthObject(new AuthObjectIdentifier(ID_CAN),
				DEFAULT_CAN.getBytes(StandardCharsets.UTF_8), "CAN", 6, 6, SecCondition.DENIED, SecCondition.DENIED);
	}

	/**
	 * The PUK's own reset retry counter, i.e. how often the PUK itself may still be used: every profile offered on
	 * the Profile Selection page ships it with {@link #PUK_RESET_RETRY_COUNTER}. A profile may override this with
	 * {@code -1} for a PUK without a reset retry counter (the "Reset Counter" of the Credentials view then stays
	 * empty), as the reference card {@link DefaultPersoGt} does.
	 *
	 * @return the counter's initial value, or {@code -1} for a PUK without a reset retry counter
	 */
	protected int getPukResetRetryCounter() {
		return PUK_RESET_RETRY_COUNTER;
	}

	@Override
	protected void addAdditionalObjects(MasterFile mf) throws NoSuchAlgorithmException,
			IOException, AccessDeniedException {
		for (CardObject current : persoDataContainer.getAdditionalObjects()) {
			mf.addChild(current);
		}
	}

	@Override
	protected void addAuxData(MasterFile mf) throws AccessDeniedException {

		initPersonalizationDataContainer();

		byte[] communityId = HexString.toByteArray(persoDataContainer.getDg18PlainData());
		mf.addChild(new ByteDataAuxObject(new OidIdentifier(
				AuxOid.id_CommunityID), communityId));

		Date dateOfBirth = Utils.getDate(persoDataContainer.getDg8PlainData(), Utils.DATE_SET_MAX_VALUE);
		mf.addChild(new DateAuxObject(new OidIdentifier(AuxOid.id_DateOfBirth),
				dateOfBirth));

		Date validityDate = Utils.getDate(persoDataContainer.getDg3PlainData());
		mf.addChild(new DateAuxObject(new OidIdentifier(AuxOid.id_DateOfExpiry),
				validityDate));
	}

	@Override
	protected void addEidDg1(DedicatedFile eIdAppl) throws AccessDeniedException {
		initPersonalizationDataContainer();
		ConstructedTlvDataObject dg1Tlv = Asn1IcaoStringWrapper.getInstance().encode(new TlvTag((byte) 0x61), persoDataContainer.getDg1PlainData());

		CardFile eidDg1 = new ElementaryFile(new FileIdentifier(0x0101),
				new ShortFileIdentifier(0x01),
				dg1Tlv.toByteArray(),
				getAccessRightReadEidDg(1),
				SecCondition.DENIED,
				SecCondition.DENIED);
		eIdAppl.addChild(eidDg1);
	}

	@Override
	protected void addEidDg2(DedicatedFile eIdAppl) throws AccessDeniedException {
		initPersonalizationDataContainer();
		ConstructedTlvDataObject dg2Tlv = Asn1IcaoCountryWrapper.getInstance().encode(new TlvTag((byte) 0x62), persoDataContainer.getDg2PlainData());

		CardFile eidDg1 = new ElementaryFile(new FileIdentifier(0x0102),
				new ShortFileIdentifier(0x02),
				dg2Tlv.toByteArray(),
				getAccessRightReadEidDg(2),
				SecCondition.DENIED,
				SecCondition.DENIED);
		eIdAppl.addChild(eidDg1);
	}

	@Override
	protected void addEidDg3(DedicatedFile eIdAppl) throws AccessDeniedException {
		initPersonalizationDataContainer();
		ConstructedTlvDataObject dg3Tlv = Asn1DateWrapper.getInstance().encode(new TlvTag((byte) 0x63), persoDataContainer.getDg3PlainData());

		CardFile eidDg3 = new ElementaryFile(new FileIdentifier(0x0103),
				new ShortFileIdentifier(0x03),
				dg3Tlv.toByteArray(),
				getAccessRightReadEidDg(3),
				SecCondition.DENIED,
				SecCondition.DENIED);
		eIdAppl.addChild(eidDg3);
	}

	@Override
	protected void addEidDg4(DedicatedFile eIdAppl) throws AccessDeniedException {
		initPersonalizationDataContainer();
		ConstructedTlvDataObject dg4Tlv = Asn1Utf8StringWrapper.getInstance().encode(new TlvTag((byte) 0x64), persoDataContainer.getDg4PlainData());

		CardFile eidDg4 = new ElementaryFile(new FileIdentifier(0x0104),
				new ShortFileIdentifier(0x04),
				dg4Tlv.toByteArray(),
				getAccessRightReadEidDg(4),
				SecCondition.DENIED,
				SecCondition.DENIED);
		eIdAppl.addChild(eidDg4);
	}

	@Override
	protected void addEidDg5(DedicatedFile eIdAppl) throws AccessDeniedException {
		initPersonalizationDataContainer();
		ConstructedTlvDataObject dg5Tlv = Asn1Utf8StringWrapper.getInstance().encode(new TlvTag((byte) 0x65), persoDataContainer.getDg5PlainData());

		CardFile eidDg5 = new ElementaryFile(
				new FileIdentifier(0x0105),
				new ShortFileIdentifier(0x05),
				dg5Tlv.toByteArray(),
				getAccessRightReadEidDg(5),
				SecCondition.DENIED,
				SecCondition.DENIED);
		eIdAppl.addChild(eidDg5);
	}

	@Override
	protected void addEidDg6(DedicatedFile eIdAppl) throws AccessDeniedException {
		initPersonalizationDataContainer();
		ConstructedTlvDataObject dg6Tlv = Asn1Utf8StringWrapper.getInstance().encode(new TlvTag((byte) 0x66), persoDataContainer.getDg6PlainData());

		CardFile eidDg6 = new ElementaryFile(
				new FileIdentifier(0x0106),
				new ShortFileIdentifier(0x06),
				dg6Tlv.toByteArray(),
				getAccessRightReadEidDg(6),
				SecCondition.DENIED,
				SecCondition.DENIED);
		eIdAppl.addChild(eidDg6);
	}

	@Override
	protected void addEidDg7(DedicatedFile eIdAppl) throws AccessDeniedException {
		initPersonalizationDataContainer();
		ConstructedTlvDataObject dg7Tlv = Asn1Utf8StringWrapper.getInstance().encode(new TlvTag((byte) 0x67), persoDataContainer.getDg7PlainData());

		CardFile eidDg7 = new ElementaryFile(new FileIdentifier(0x0107),
				new ShortFileIdentifier(0x07),
				dg7Tlv.toByteArray(),
				getAccessRightReadEidDg(7),
				SecCondition.DENIED,
				SecCondition.DENIED);
		eIdAppl.addChild(eidDg7);
	}

	@Override
	protected void addEidDg8(DedicatedFile eIdAppl) throws AccessDeniedException {
		initPersonalizationDataContainer();

		ConstructedTlvDataObject dg8Tlv = Asn1DateWrapper.getInstance().encode(new TlvTag((byte) 0x68), persoDataContainer.getDg8PlainData());

		CardFile eidDg8 = new ElementaryFile(new FileIdentifier(0x0108),
				new ShortFileIdentifier(0x08),
				dg8Tlv.toByteArray(),
				getAccessRightReadEidDg(8),
				SecCondition.DENIED,
				SecCondition.DENIED);
		eIdAppl.addChild(eidDg8);
	}

	@Override
	protected void addEidDg9(DedicatedFile eIdAppl) throws AccessDeniedException {
		initPersonalizationDataContainer();

		ConstructedTlvDataObject dg9Tlv = getGeneralPlaceDgTlv(new TlvTag((byte) 0x69), null, persoDataContainer.getDg9PlainData(), null, null, null);

		CardFile eidDg9 = new ElementaryFile(
				new FileIdentifier(0x0109),
				new ShortFileIdentifier(0x09),
				dg9Tlv.toByteArray(),
				getAccessRightReadEidDg(9),
				SecCondition.DENIED,
				SecCondition.DENIED);
		eIdAppl.addChild(eidDg9);
	}

	@Override
	protected void addEidDg10(DedicatedFile eIdAppl) throws AccessDeniedException {
		initPersonalizationDataContainer();
		String plainData = persoDataContainer.getDg10PlainData();
		if (plainData == null || plainData.isEmpty()) {
			// do not create DG
			return;
		}

		ConstructedTlvDataObject dg10Tlv = Asn1IcaoCountryWrapper.getInstance().encode(new TlvTag((byte) 0x6A), persoDataContainer.getDg10PlainData());

		CardFile eidDg10 = new ElementaryFile(new FileIdentifier(0x010A),
				new ShortFileIdentifier(0x0A),
				dg10Tlv.toByteArray(),
				getAccessRightReadEidDg(10),
				SecCondition.DENIED,
				SecCondition.DENIED);
		eIdAppl.addChild(eidDg10);
	}

	@Override
	protected void addEidDg11(DedicatedFile eIdAppl) throws AccessDeniedException {
		// do not create DG
	}

	@Override
	protected void addEidDg12(DedicatedFile eIdAppl) throws AccessDeniedException {
		// do not create DG
	}

	@Override
	protected void addEidDg13(DedicatedFile eIdAppl) throws AccessDeniedException {
		initPersonalizationDataContainer();
		ConstructedTlvDataObject dg13Tlv = Asn1Utf8StringWrapper.getInstance().encode(new TlvTag((byte) 0x6D), persoDataContainer.getDg13PlainData());

		CardFile eidDg13 = new ElementaryFile(new FileIdentifier(0x010D),
				new ShortFileIdentifier(0x0D),
				dg13Tlv.toByteArray(),
				getAccessRightReadEidDg(13),
				SecCondition.DENIED,
				SecCondition.DENIED);
		eIdAppl.addChild(eidDg13);
	}

	@Override
	protected void addEidDg14(DedicatedFile eIdAppl) throws AccessDeniedException {
		// do not create DG
	}

	@Override
	protected void addEidDg15(DedicatedFile eIdAppl) throws AccessDeniedException {
		// do not create DG
	}

	@Override
	protected void addEidDg16(DedicatedFile eIdAppl) throws AccessDeniedException {
		// do not create DG
	}

	protected void addEfCardAccess(MasterFile mf) throws AccessDeniedException {
		initPersonalizationDataContainer();

		TlvDataObject efCardAccessTlv = TlvDataObjectFactory.createTLVDataObject(persoDataContainer.getEfCardAccess());

		CardFile eidDgCardAccess = new ElementaryFile(new FileIdentifier(0x011C),
				new ShortFileIdentifier(0x1C),
				efCardAccessTlv.toByteArray(),
				SecCondition.ALLOWED,
				SecCondition.DENIED,
				SecCondition.DENIED);
		mf.addChild(eidDgCardAccess);
	}

	protected void addEfCardSecurity(MasterFile mf) throws AccessDeniedException {
		initPersonalizationDataContainer();

		TlvDataObject efCardSecurityTlv = TlvDataObjectFactory.createTLVDataObject(persoDataContainer.getEfCardSecurity());

		CardFile eidDgCardSecurity = new ElementaryFile(new FileIdentifier(0x011D),
				new ShortFileIdentifier(0x1D),
				efCardSecurityTlv.toByteArray(),
				new TaSecurityCondition(),
				SecCondition.DENIED,
				SecCondition.DENIED);
		mf.addChild(eidDgCardSecurity);
	}

	protected void addEfChipSecurity(MasterFile mf) throws AccessDeniedException {
		initPersonalizationDataContainer();

		TlvDataObject efChipSecurityTlv = TlvDataObjectFactory.createTLVDataObject(persoDataContainer.getEfChipSecurity());


		SecCondition taWithIs = new TaSecurityCondition(TerminalType.IS, null);
        SecCondition taWithAtPrivileged = new TaSecurityCondition(
                        TerminalType.AT, new RelativeAuthorization(
                                        CertificateRole.TERMINAL, new BitField(38).flipBit(3)));

		CardFile eidDgChipSecurity = new ElementaryFile(new FileIdentifier(0x011B),
				new ShortFileIdentifier(0x1B),
				efChipSecurityTlv.toByteArray(),
				new OrSecCondition(taWithIs, taWithAtPrivileged),
				SecCondition.DENIED,
				SecCondition.DENIED);
		mf.addChild(eidDgChipSecurity);

	}

	/**
	 * This method returns the TLV structure for a data group containing an ASN.1 type GeneralPlace.
	 * The GeneralPlace is a CHOICE: with several fields set it is the address sequence (fields that
	 * are {@code null} are omitted), with exactly one field set it is a freeTextPlace, with none it
	 * is the noPlaceInfo marker.
	 *
	 * @param tlvTag the tag to be used for this data group
	 * @return the TLV structure for a data group containing an ASN.1 type GeneralPlace
	 */
	public static ConstructedTlvDataObject getGeneralPlaceDgTlv(TlvTag tlvTag, String streetString,
			String cityString, String stateString, String countryString, String zipString) {
		ConstructedTlvDataObject generalPlaceDgTlv = new ConstructedTlvDataObject(tlvTag);
		generalPlaceDgTlv.addTlvDataObject(
				buildGeneralPlace(streetString, cityString, stateString, countryString, zipString));
		return generalPlaceDgTlv;
	}

	private static ConstructedTlvDataObject buildGeneralPlace(String street, String city, String state,
			String country, String zip) {
		List<String> present = Stream.of(street, city, state, country, zip)
				.filter(Objects::nonNull)
				.toList();

		if (present.isEmpty()) {
			return textChoice(TAG_NO_PLACE_INFO, NO_PLACE_INFO_MARKER);
		}
		if (present.size() == 1) {
			return textChoice(TAG_FREE_TEXT_PLACE, present.get(0));
		}

		ConstructedTlvDataObject sequence = new ConstructedTlvDataObject(new TlvTag((byte) 0x30));
		// Street, city and state are UTF8Strings, country and zip are PrintableStrings (ASCII).
		addPlaceField(sequence, TAG_STREET, street, Asn1.UNIVERSAL_UTF8_STRING, StandardCharsets.UTF_8);
		addPlaceField(sequence, TAG_CITY, city, Asn1.UNIVERSAL_UTF8_STRING, StandardCharsets.UTF_8);
		addPlaceField(sequence, TAG_STATE, state, Asn1.UNIVERSAL_UTF8_STRING, StandardCharsets.UTF_8);
		addPlaceField(sequence, TAG_COUNTRY, country, (byte) 0x13, StandardCharsets.US_ASCII);
		addPlaceField(sequence, TAG_ZIP, zip, (byte) 0x13, StandardCharsets.US_ASCII);
		return sequence;
	}

	/** One CHOICE alternative that carries just a UTF8String: freeTextPlace or noPlaceInfo. */
	private static ConstructedTlvDataObject textChoice(byte choiceTag, String text) {
		ConstructedTlvDataObject choice = new ConstructedTlvDataObject(new TlvTag(choiceTag));
		choice.addTlvDataObject(new PrimitiveTlvDataObject(new TlvTag(Asn1.UNIVERSAL_UTF8_STRING),
				text.getBytes(StandardCharsets.UTF_8)));
		return choice;
	}

	/** Appends one optional field of the GeneralPlace sequence; {@code null} values are omitted. */
	private static void addPlaceField(ConstructedTlvDataObject sequence, byte contextTag, String value,
			byte stringTag, Charset charset) {
		if (value == null) {
			return;
		}
		ConstructedTlvDataObject element = new ConstructedTlvDataObject(new TlvTag(contextTag));
		element.addTlvDataObject(new PrimitiveTlvDataObject(new TlvTag(stringTag), value.getBytes(charset)));
		sequence.addTlvDataObject(element);
	}

	@Override
	protected void addEidDg17(DedicatedFile eIdAppl) throws AccessDeniedException {
		initPersonalizationDataContainer();

		ConstructedTlvDataObject dg17Tlv = getGeneralPlaceDgTlv(
				new TlvTag((byte) 0x71),
				persoDataContainer.getDg17StreetPlainData(),
				persoDataContainer.getDg17CityPlainData(),
				persoDataContainer.getDg17StatePlainData(),
				persoDataContainer.getDg17CountryPlainData(),
				persoDataContainer.getDg17ZipPlainData());

		CardFile eidDg17 = new ElementaryFile(
				new FileIdentifier(0x0111),
				new ShortFileIdentifier(0x11),
				dg17Tlv.toByteArray(),
				getAccessRightReadEidDg(17),
				getAccessRightUpdateEidDg(17),
				SecCondition.DENIED);
		eIdAppl.addChild(eidDg17);
	}

	/**
	 * This method returns the TLV structure for a data group containing an ASN.1 type CommunityId.
	 * @param tlvTag the tag to be used for this data group
	 * @param content the content to be placed in the ASN.1 type CommunityId
	 * @return the TLV structure for a data group containing an ASN.1 type CommunityId
	 */
	public static ConstructedTlvDataObject getCommunityIdDgTlv(TlvTag tlvTag, String content) {
		ConstructedTlvDataObject communityIdDgTlv = new ConstructedTlvDataObject(tlvTag);
		PrimitiveTlvDataObject communityIdTlv = new PrimitiveTlvDataObject(new TlvTag(Asn1.UNIVERSAL_OCTET_STRING), HexString.toByteArray(content));
		communityIdDgTlv.addTlvDataObject(communityIdTlv);

		return communityIdDgTlv;
	}

	@Override
	protected void addEidDg18(DedicatedFile eIdAppl) throws AccessDeniedException {
		initPersonalizationDataContainer();

		ConstructedTlvDataObject dg18Tlv = getCommunityIdDgTlv(new TlvTag((byte) 0x72), persoDataContainer.getDg18PlainData());

		CardFile eidDg18 = new ElementaryFile(new FileIdentifier(0x0112),
				new ShortFileIdentifier(0x12),
				dg18Tlv.toByteArray(),
				getAccessRightReadEidDg(18),
				getAccessRightUpdateEidDg(18),
				SecCondition.DENIED);
		eIdAppl.addChild(eidDg18);
	}

	@Override
	protected void addEidDg19(DedicatedFile eIdAppl) throws AccessDeniedException {
		// do not create DG
	}

	@Override
	protected void addEidDg20(DedicatedFile eIdAppl) throws AccessDeniedException {
		// do not create DG
	}

	@Override
	protected void addEidDg21(DedicatedFile eIdAppl) throws AccessDeniedException {
		// do not create DG
	}

	@Override
	protected void addEidDg22(DedicatedFile eIdAppl) throws AccessDeniedException {
		// do not create DG
	}

	@Override
	protected void addCaKeys(MasterFile mf) throws AccessDeniedException {
		initPersonalizationDataContainer();

		List<KeyPair> caKeys = persoDataContainer.getCaKeys();
		List<Integer> caKeyIds = persoDataContainer.getCaKeyIds();
		List<Boolean> caKeyPriv = persoDataContainer.getCaKeyPrivileges();

		// CA static key pair PICC
		KeyPairObject caKey;
		for(int i=0; i<caKeys.size(); i++) {
			caKey = new KeyPairObject(caKeys.get(i), new KeyIdentifier(caKeyIds.get(i)), caKeyPriv.get(i));
			caKey.addOidIdentifier(Ca.OID_IDENTIFIER_id_CA_ECDH_AES_CBC_CMAC_128);
			mf.addChild(caKey);
		}
	}

	@Override
	protected void addRiKeys(MasterFile mf) throws AccessDeniedException {
		initPersonalizationDataContainer();

		List<KeyPair> riKeys = persoDataContainer.getRiKeys();
		List<Integer> riKeyIds = persoDataContainer.getRiKeyIds();
		List<Boolean> riKeyAuthorizedOnly = persoDataContainer.getRiKeyAuthorizedOnly();

		// RI static key pair PICC
		KeyPairObject riKey;
		boolean authorizedOnly;
		for(int i=0; i<riKeys.size(); i++) {
			authorizedOnly = riKeyAuthorizedOnly.get(i);

			riKey = new KeyPairObject(riKeys.get(i), new KeyIdentifier(riKeyIds.get(i)), authorizedOnly);
			riKey.addOidIdentifier(new OidIdentifier(Ri.id_RI_ECDH_SHA_256));

			mf.addChild(riKey);
		}
	}

}
