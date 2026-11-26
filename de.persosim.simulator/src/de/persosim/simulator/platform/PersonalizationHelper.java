package de.persosim.simulator.platform;

import static org.globaltester.logging.BasicLogger.logException;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashSet;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.simulator.cardobjects.CardObject;
import de.persosim.simulator.cardobjects.CardObjectIdentifier;
import de.persosim.simulator.cardobjects.DateAuxObject;
import de.persosim.simulator.cardobjects.DedicatedFile;
import de.persosim.simulator.cardobjects.DedicatedFileIdentifier;
import de.persosim.simulator.cardobjects.ElementaryFile;
import de.persosim.simulator.cardobjects.FileIdentifier;
import de.persosim.simulator.cardobjects.Iso7816LifeCycleState;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.cardobjects.OidIdentifier;
import de.persosim.simulator.cardobjects.ShortFileIdentifier;
import de.persosim.simulator.cardobjects.TrustPointCardObject;
import de.persosim.simulator.cardobjects.TrustPointIdentifier;
import de.persosim.simulator.crypto.certificates.CardVerifiableCertificate;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.exception.CertificateNotParseableException;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.perso.DefaultPersonalization;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.export.OrderedFileList;
import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.protocols.Oid;
import de.persosim.simulator.protocols.Tr03110;
import de.persosim.simulator.protocols.ta.TerminalType;
import de.persosim.simulator.seccondition.SecCondition;
import de.persosim.simulator.tlv.Asn1;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;
import de.persosim.simulator.tlv.PrimitiveTlvDataObject;
import de.persosim.simulator.tlv.TlvDataObjectFactory;
import de.persosim.simulator.tlv.TlvTag;
import de.persosim.simulator.utils.HexString;

/**
 * This class provides various helper methods which may be useful when operating
 * on/with personalizations.
 *
 * @author slutters
 *
 */
public final class PersonalizationHelper {

	private static final String NO_PERSONALIZATION_GIVEN = "No personalization given";

	private PersonalizationHelper() {
		// not intended to be instantiated
	}

	/**
	 * This method accepts a {@link Collection} of type {@link Layer} and a
	 * reference type T. It will return a {@link Collection} of type T which is
	 * an intersecting set of the provided {@link Collection} containing all of
	 * its elements matching the provided type T. The returned
	 * {@link Collection} will never be null but may be empty.
	 *
	 * @param layers
	 *            the layers to check
	 * @param type
	 *            the type to check for
	 * @return the intersecting set
	 */
	public static <T> Collection<T> getCompatibleLayers(Collection<Layer> layers, Class<T> type){
		HashSet<T> result = new HashSet<>();

		for (Layer layer : layers) {
			if (type.isAssignableFrom(layer.getClass())){
				@SuppressWarnings("unchecked")
				T casted = (T)layer;
				result.add(casted);
			}
		}
		return result;
	}

	/**
	 * This method accepts a {@link Collection} of type {@link Layer} and a
	 * reference type T. It will return the single object of type T if such is
	 * found within the provided {@link Collection}. If there is no such object
	 * null will be returned. If there is more than one object of this type an
	 * IllegalArgumentException will be thrown.
	 *
	 * @param layers
	 *            the layers to check
	 * @param type
	 *            the type to check for
	 * @return the matching object
	 */
	public static <T> T getUniqueCompatibleLayer(Collection<Layer> layers, Class<T> type) {
		Collection<T> compatibleLayers = PersonalizationHelper.getCompatibleLayers(layers, type);
		if(compatibleLayers.size() <= 1) {
			if(compatibleLayers.size() == 1) {
				return compatibleLayers.iterator().next();
			} else{
				throw new IllegalArgumentException("no matching layers found");
			}
		} else{
			throw new IllegalArgumentException("more than 1 matching layers found");
		}
	}

	/**
	 * This method recursively sets the card life cycle state for the provided
	 * {@link CardObject} and all of its children to operational activated
	 *
	 * @param objectTree
	 *            the root object for which to set the card life cycle state
	 */
	public static void setLifeCycleStates(CardObject objectTree) {
		Collection<CardObject> children = objectTree.getChildren();
		for (CardObject cardObject : children) {
			setLifeCycleStates(cardObject);
			if (cardObject.getLifeCycleState().isPersonalizationPhase()){
				try {
					if (cardObject.getLifeCycleState() == Iso7816LifeCycleState.CREATION_OPERATIONAL_DEACTIVATED){
						cardObject.updateLifeCycleState(Iso7816LifeCycleState.OPERATIONAL_DEACTIVATED);
					} else {
						cardObject.updateLifeCycleState(Iso7816LifeCycleState.OPERATIONAL_ACTIVATED);
					}
				} catch (AccessDeniedException e) {
					logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				}
			}
		}
	}

	/**
	 * @return the {@link MasterFile} of the given personalization.
	 */
	public static MasterFile getMasterFile(Personalization perso) {
		if (perso == null) {
			BasicLogger.log(NO_PERSONALIZATION_GIVEN, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return null;
		}
		return PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class).getMasterFile();
	}

	/**
	 * Returns the elementary file with the given file identifier under the chosen parent object of a given personalization.
	 * @param perso The {@link Personalization}} to search in.
	 * @param fileIdentifier The file identifier of the file to search.
	 * @param df
	 *            the parent object to search in or <code>null</code> if the
	 *            root element should be searched
	 * @return the found elementary file
	 */
	public static ElementaryFile getElementaryFileFromPerso(Personalization perso, int fileIdentifier, CardObjectIdentifier df) {
		if (perso == null) {
			BasicLogger.log(NO_PERSONALIZATION_GIVEN, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return null;
		}
		CardObject parent;
		MasterFile mf = PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class).getMasterFile();
		if (df != null) {
			Collection<CardObject> parentCandidates = mf.findChildren(df);

			if (parentCandidates.size() != 1) {
				throw new IllegalArgumentException("The chosen parent is ambigous");
			}

			parent = parentCandidates.iterator().next();
		} else {
			parent = mf;
		}

		Collection<CardObject> files = parent.findChildren(new FileIdentifier(fileIdentifier));
		if (files.isEmpty())
			return null;
		return ((ElementaryFile) files.iterator().next());
	}

	/**
	 * Returns the elementary file content  with the given file identifier under the chosen parent object of a given personalization.
	 * @param perso The {@link Personalization}} to search in.
	 * @param fileIdentifier The file identifier of the file to search.
	 * @param df
	 *            the parent object to search in or <code>null</code> if the
	 *            root element should be searched
	 * @return the bytes of the found file
	 * @throws AccessDeniedException
	 */
	public static byte[] getElementaryFileContentFromPerso(Personalization perso, int fileIdentifier, CardObjectIdentifier df) throws AccessDeniedException {
		ElementaryFile ef = getElementaryFileFromPerso(perso, fileIdentifier, df);
		return (ef != null) ? ef.getContent() : null;
	}

	/**
	 * Updates the {@link DateAuxObject} with the given OID in the master file from the data group the date is taken
	 * from, e.g. the date of expiry from DG3. Auxiliary data verification checks against this object, not against
	 * the data group, so both have to be changed together.
	 *
	 * @param perso            the {@link Personalization} to modify
	 * @param oid              the OID of the date, e.g. {@code AuxOid.id_DateOfExpiry}
	 * @param dataGroupContent the encoded data group holding the date
	 * @return {@code true} if an object was updated; {@code false} if the personalization has none with this OID
	 * @throws AccessDeniedException if the object can not be changed any more
	 */
	public static boolean updateDateAuxObject(Personalization perso, Oid oid, byte[] dataGroupContent)
			throws AccessDeniedException {
		MasterFile mf = getMasterFile(perso);
		if (mf == null) {
			return false;
		}
		boolean updated = false;
		for (CardObject object : mf.findChildren(new OidIdentifier(oid))) {
			if (object instanceof DateAuxObject dateAuxObject) {
				dateAuxObject.setDate(TlvDataObjectFactory.createTLVDataObject(dataGroupContent));
				updated = true;
			}
		}
		return updated;
	}

	/**
	 * Get PIN, CAN or PUK from MasterFile
	 *
	 * @param perso      The {@link Personalization}} to search in.
	 * @param passwordID Identifier (e.g. Tr03110.ID_PIN)
	 * @return Password or null if not available
	 */
	public static String getPasswordFromMasterFile(Personalization perso, byte passwordID) {
		if (perso == null) {
			BasicLogger.log(NO_PERSONALIZATION_GIVEN, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return null;
		}
		MasterFile mf = PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class)
				.getMasterFile();
		return ProfileHelper.getPasswordFromMasterFile(mf, passwordID);
	}

	/**
	 * Set PIN, CAN or PUK on the MasterFile, if the matching auth object is changeable.
	 *
	 * @param perso       The {@link Personalization} to modify.
	 * @param passwordID  Identifier (e.g. Tr03110.ID_PIN)
	 * @param newPassword The new password bytes.
	 * @return {@code true} if written; {@code false} if no changeable password object with that id exists.
	 * @throws AccessDeniedException if the auth object rejects the change.
	 */
	public static boolean setPasswordInMasterFile(Personalization perso, byte passwordID, byte[] newPassword)
			throws AccessDeniedException {
		if (perso == null) {
			BasicLogger.log(NO_PERSONALIZATION_GIVEN, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return false;
		}
		MasterFile mf = PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class)
				.getMasterFile();
		return ProfileHelper.setPasswordInMasterFile(mf, passwordID, newPassword);
	}

	/**
	 * Set the allowed password length range of PIN, CAN or PUK on the MasterFile.
	 *
	 * @param perso      The {@link Personalization} to modify.
	 * @param passwordID Identifier (e.g. Tr03110.ID_PIN)
	 * @param minLength  the minimum password length
	 * @param maxLength  the maximum password length
	 * @return {@code true} if set; {@code false} if no changeable password object with that id exists
	 */
	public static boolean setPasswordLengthInMasterFile(Personalization perso, byte passwordID, int minLength,
			int maxLength) {
		if (perso == null) {
			BasicLogger.log(NO_PERSONALIZATION_GIVEN, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return false;
		}
		MasterFile mf = PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class)
				.getMasterFile();
		return ProfileHelper.setPasswordLengthInMasterFile(mf, passwordID, minLength, maxLength);
	}

	/**
	 * Get (reset) retry counter of PIN, CAN or PUK from MasterFile
	 *
	 * @param perso      The {@link Personalization}} to search in.
	 * @param passwordID Identifier (e.g. Tr03110.ID_PIN)
	 * @return Password retry counter or null if not available
	 */
	public static Integer getRetryCounterFromMasterFile(Personalization perso, byte passwordID) {
		if (perso == null) {
			BasicLogger.log(NO_PERSONALIZATION_GIVEN, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return null;
		}
		MasterFile mf = PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class)
				.getMasterFile();
		switch (passwordID) {
		case Tr03110.ID_PIN:
			return ProfileHelper.getPinRetryCounterFromMasterFile(mf, perso);
		case Tr03110.ID_CAN, Tr03110.ID_PUK:
			return ProfileHelper.getResetRetryCounterFromMasterFile(mf, perso, passwordID);
		default:
			return null;
		}
	}

	/**
	 * Get the default (initial) retry/reset counter of PIN, CAN or PUK from the MasterFile: the PIN
	 * retry counter's default value, or the reset retry counter's (pristine) value for CAN/PUK.
	 *
	 * @param perso      The {@link Personalization} to search in.
	 * @param passwordID Identifier (e.g. Tr03110.ID_PIN)
	 * @return the default counter value, or {@code null} if not available
	 */
	public static Integer getDefaultRetryCounterFromMasterFile(Personalization perso, byte passwordID) {
		if (perso == null) {
			BasicLogger.log(NO_PERSONALIZATION_GIVEN, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return null;
		}
		MasterFile mf = PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class)
				.getMasterFile();
		switch (passwordID) {
		case Tr03110.ID_PIN:
			return ProfileHelper.getPinRetryCounterDefaultFromMasterFile(mf);
		case Tr03110.ID_CAN, Tr03110.ID_PUK:
			return ProfileHelper.getResetRetryCounterFromMasterFile(mf, perso, passwordID);
		default:
			return null;
		}
	}

	/**
	 * Sets the counter the Credentials view shows: the tries the PIN has left (its initial value stays, so
	 * unblocking with the PUK restores the full count), or the reset retry counter of CAN or PUK. The
	 * counterpart of {@link #getRetryCounterFromMasterFile(Personalization, byte)}.
	 *
	 * @param perso      The {@link Personalization} to modify.
	 * @param passwordID Identifier (e.g. Tr03110.ID_PIN)
	 * @param value      the new counter value
	 * @return {@code true} if written; {@code false} if no matching counter object exists
	 */
	public static boolean setRetryCounterInMasterFile(Personalization perso, byte passwordID, int value) {
		if (perso == null) {
			BasicLogger.log(NO_PERSONALIZATION_GIVEN, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return false;
		}
		MasterFile mf = PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class)
				.getMasterFile();
		switch (passwordID) {
		case Tr03110.ID_PIN:
			return ProfileHelper.setPinRetryCounterInMasterFile(mf, value);
		case Tr03110.ID_CAN, Tr03110.ID_PUK:
			return ProfileHelper.setResetRetryCounterInMasterFile(mf, passwordID, value);
		default:
			return false;
		}
	}

	/**
	 * Set the default (initial) retry/reset counter of PIN, CAN or PUK on the MasterFile.
	 *
	 * @param perso      The {@link Personalization} to modify.
	 * @param passwordID Identifier (e.g. Tr03110.ID_PIN)
	 * @param value      the new default counter value
	 * @return {@code true} if written; {@code false} if no matching counter object exists
	 */
	public static boolean setDefaultRetryCounterInMasterFile(Personalization perso, byte passwordID, int value) {
		if (perso == null) {
			BasicLogger.log(NO_PERSONALIZATION_GIVEN, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return false;
		}
		MasterFile mf = PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class)
				.getMasterFile();
		switch (passwordID) {
		case Tr03110.ID_PIN:
			return ProfileHelper.setPinRetryCounterDefaultInMasterFile(mf, value);
		case Tr03110.ID_CAN, Tr03110.ID_PUK:
			return ProfileHelper.setResetRetryCounterInMasterFile(mf, passwordID, value);
		default:
			return false;
		}
	}

	/**
	 * The two data groups only a residence permit (eAT) has: DG19 "Nebenbestimmungen I" and
	 * DG20 "Nebenbestimmungen II" of the eID application (BSI TR-03127, "Residence Permit I/II" in
	 * TR-03110 part 4). Both are free text. The chip has no normative list of values. DG19 holds the text
	 * of the card's notes field, DG20 the overflow that goes onto the supplementary sheet.
	 * <p>
	 * A card of another type does not have the files, which is why they can be created and removed here:
	 * an eID card or nPA must answer a SELECT of them with "file not found", not with empty content.
	 */
	private static final int[] RESIDENCE_PERMIT_DGS = { 19, 20 };

	/** @return whether {@code dgNumber} is one of the two residence-permit data groups */
	public static boolean isResidencePermitDataGroup(int dgNumber) {
		for (int candidate : RESIDENCE_PERMIT_DGS) {
			if (candidate == dgNumber) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The content of a residence-permit data group: the text as the free-text choice, i.e.
	 * {@code 73/74 { A1 { 0C text } }} - the structure {@code DefaultPersonalization} and the eAT profiles
	 * write.
	 *
	 * @param dgNumber 19 or 20
	 * @param text     the text of the data group, may be empty
	 * @return the encoded content of the elementary file
	 */
	public static byte[] residencePermitContent(int dgNumber, String text) {
		if (!isResidencePermitDataGroup(dgNumber)) {
			throw new IllegalArgumentException("DG" + dgNumber + " is no residence permit data group");
		}
		ConstructedTlvDataObject dgTlv = new ConstructedTlvDataObject(new TlvTag((byte) (0x60 + dgNumber)));
		ConstructedTlvDataObject freeText = new ConstructedTlvDataObject(new TlvTag((byte) 0xA1));
		freeText.addTlvDataObject(new PrimitiveTlvDataObject(new TlvTag(Asn1.UNIVERSAL_UTF8_STRING),
				text == null ? new byte[0] : text.getBytes(StandardCharsets.UTF_8)));
		dgTlv.addTlvDataObject(freeText);
		return dgTlv.toByteArray();
	}

	/**
	 * @param perso    the personalization to look in
	 * @param dgNumber 19 or 20
	 * @return whether the personalization carries that residence-permit data group at all
	 */
	public static boolean hasResidencePermitDataGroup(Personalization perso, int dgNumber) {
		return getElementaryFileFromPerso(perso, fileIdentifierOfEidDg(dgNumber), eidApplication()) != null;
	}

	/**
	 * Sets the text of a residence-permit data group, creating the elementary file if the
	 * personalization does not have it yet. This turns a card of another type into a residence permit. The
	 * access conditions are the ones every eID data group gets, taken from the personalization itself so
	 * they cannot drift from the profiles.
	 *
	 * @param perso    the personalization to change
	 * @param dgNumber 19 or 20
	 * @param text     the text to store, may be empty
	 * @return {@code true} if the data group now carries that text, {@code false} if it could not be
	 *         written (no eID application, access denied, or the personalization does not define the
	 *         access conditions of an eID data group)
	 */
	public static boolean setResidencePermitDataGroup(Personalization perso, int dgNumber, String text) {
		if (!isResidencePermitDataGroup(dgNumber)) {
			return false;
		}
		try {
			ElementaryFile existing = getElementaryFileFromPerso(perso, fileIdentifierOfEidDg(dgNumber),
					eidApplication());
			if (existing != null) {
				existing.setContent(residencePermitContent(dgNumber, text));
				return true;
			}
			if (!(perso instanceof DefaultPersonalization defaultPerso)) {
				return false;
			}
			DedicatedFile eIdAppl = eidApplicationOf(perso);
			if (eIdAppl == null) {
				return false;
			}
			ElementaryFile created = new ElementaryFile(new FileIdentifier(fileIdentifierOfEidDg(dgNumber)),
					new ShortFileIdentifier(shortFileIdentifierOfEidDg(dgNumber)),
					residencePermitContent(dgNumber, text),
					defaultPerso.getAccessRightReadEidDg(dgNumber),
					DefaultPersonalization.getAccessRightUpdateEidDg(dgNumber), SecCondition.DENIED);
			eIdAppl.addChild(created);
			return true;
		} catch (AccessDeniedException | RuntimeException e) {
			logException("DG" + dgNumber + " could not be written", e, LogLevel.WARN,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return false;
		}
	}

	/**
	 * Removes a residence-permit data group, so a SELECT of it is answered with "file not found" again,
	 * as a card that is not a residence permit has to answer it.
	 *
	 * @param perso    the personalization to change
	 * @param dgNumber 19 or 20
	 * @return {@code true} if the data group is gone (also when it was not there to begin with),
	 *         {@code false} if it could not be removed
	 */
	public static boolean removeResidencePermitDataGroup(Personalization perso, int dgNumber) {
		if (!isResidencePermitDataGroup(dgNumber)) {
			return false;
		}
		try {
			ElementaryFile existing = getElementaryFileFromPerso(perso, fileIdentifierOfEidDg(dgNumber),
					eidApplication());
			if (existing == null) {
				return true;
			}
			DedicatedFile eIdAppl = eidApplicationOf(perso);
			if (eIdAppl == null) {
				return false;
			}
			eIdAppl.removeChild(existing);
			return true;
		} catch (AccessDeniedException | RuntimeException e) {
			logException("DG" + dgNumber + " could not be removed", e, LogLevel.WARN,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return false;
		}
	}

	/** @return the identifier of the eID application, the DF the eID data groups live in */
	private static CardObjectIdentifier eidApplication() {
		return new DedicatedFileIdentifier(HexString.toByteArray(DefaultPersonalization.AID_EID));
	}

	/** @return the eID application of the personalization, or {@code null} if it has none */
	private static DedicatedFile eidApplicationOf(Personalization perso) {
		MasterFile masterFile = getMasterFile(perso);
		if (masterFile == null) {
			return null;
		}
		for (CardObject child : masterFile.getChildren()) {
			if (child instanceof DedicatedFile df && eidApplication().matches(df)) {
				return df;
			}
		}
		return null;
	}

	/** @return the file identifier of a residence-permit data group, as the file list defines it */
	private static int fileIdentifierOfEidDg(int dgNumber) {
		String fid = dgNumber == 19 ? OrderedFileList.FID_DG19 : OrderedFileList.FID_DG20;
		return new FileIdentifier(HexString.toByteArray(fid)).getFileIdentifier();
	}

	/** @return the short file identifier of a residence-permit data group, as the file list defines it */
	private static int shortFileIdentifierOfEidDg(int dgNumber) {
		String sfi = dgNumber == 19 ? OrderedFileList.SFI_DG19 : OrderedFileList.SFI_DG20;
		return HexString.toByteArray(sfi)[0] & 0xFF;
	}

	public static CardVerifiableCertificate parseCvca(byte[] cvcData) {
		try {
			return new CardVerifiableCertificate(new ConstructedTlvDataObject(cvcData));
		} catch (CertificateNotParseableException | RuntimeException e) {
			logException(e.getMessage(), e, LogLevel.WARN,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return null;
		}
	}

	/**
	 * @return the {@link TrustPointCardObject} of the given terminal type in the personalization's
	 *         MasterFile, or {@code null} if none exists
	 */
	public static TrustPointCardObject getTrustPoint(Personalization perso, TerminalType terminalType) {
		MasterFile mf = getMasterFile(perso);
		if (mf == null) {
			return null;
		}
		for (CardObject curCardObject : mf.findChildren(new TrustPointIdentifier(terminalType))) {
			if (curCardObject instanceof TrustPointCardObject trustPoint) {
				return trustPoint;
			}
		}
		return null;
	}

	/**
	 * @return the certificate holder reference (CHR) of the current trust-anchor certificate of the
	 *         given terminal type, or {@code null} if there is no trust point / certificate
	 */
	public static String getTrustPointHolderReference(Personalization perso, TerminalType terminalType) {
		TrustPointCardObject trustPoint = getTrustPoint(perso, terminalType);
		if (trustPoint == null || trustPoint.getCurrentCertificate() == null) {
			return null;
		}
		return trustPoint.getCurrentCertificate().getCertificateHolderReference().toString();
	}

	/**
	 * Assigns a new CVCA trust anchor of the given terminal type to the personalization: the parsed
	 * certificate replaces the current one (any previous certificate is discarded). Creates the trust
	 * point if the MasterFile has none yet.
	 *
	 * @param cvcData the binary CVCA certificate ({@code *.cvcert} content)
	 * @return {@code true} on success; {@code false} if the certificate cannot be parsed/applied
	 */
	public static boolean setTrustPointCertificate(Personalization perso, TerminalType terminalType, byte[] cvcData) {
		CardVerifiableCertificate cvc = parseCvca(cvcData);
		if (cvc == null) {
			return false;
		}
		MasterFile mf = getMasterFile(perso);
		if (mf == null) {
			return false;
		}
		try {
			TrustPointCardObject existing = getTrustPoint(perso, terminalType);
			if (existing != null) {
				existing.setCurrentCertificate(cvc);
			} else {
				mf.addChild(new TrustPointCardObject(new TrustPointIdentifier(terminalType), cvc));
			}
			return true;
		} catch (AccessDeniedException | RuntimeException e) {
			logException(e.getMessage(), e, LogLevel.WARN,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return false;
		}
	}
}
