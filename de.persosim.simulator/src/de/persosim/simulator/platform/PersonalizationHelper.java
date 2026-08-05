package de.persosim.simulator.platform;

import static org.globaltester.logging.BasicLogger.logException;

import java.util.Collection;
import java.util.HashSet;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.simulator.cardobjects.CardObject;
import de.persosim.simulator.cardobjects.CardObjectIdentifier;
import de.persosim.simulator.cardobjects.ElementaryFile;
import de.persosim.simulator.cardobjects.FileIdentifier;
import de.persosim.simulator.cardobjects.Iso7816LifeCycleState;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.cardobjects.TrustPointCardObject;
import de.persosim.simulator.cardobjects.TrustPointIdentifier;
import de.persosim.simulator.crypto.certificates.CardVerifiableCertificate;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.exception.CertificateNotParseableException;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.protocols.Tr03110;
import de.persosim.simulator.protocols.ta.TerminalType;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;

/**
 * This class provides various helper methods which may be useful when operating
 * on/with personalizations.
 *
 * @author slutters
 *
 */
public final class PersonalizationHelper {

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
	 * Returns the elementary file with the given file identifier under the chosen parent object of a given personalization.
	 * @param perso The {@link Personalization}} to search in.
	 * @param fileIdentifier The file identifier of the file to search.
	 * @param df
	 *            the parent object to search in or <code>null</code> if the
	 *            root element should be searched
	 * @return the found elementary file
	 */
	/**
	 * @return the {@link MasterFile} of the given personalization.
	 */
	public static MasterFile getMasterFile(Personalization perso) {
		if (perso == null) {
			BasicLogger.log("No personalization given", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return null;
		}
		return PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class).getMasterFile();
	}

	public static ElementaryFile getElementaryFileFromPerso(Personalization perso, int fileIdentifier, CardObjectIdentifier df) {
		if (perso == null) {
			BasicLogger.log("No personalization given", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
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
	 * Get PIN, CAN or PUK from MasterFile
	 *
	 * @param perso      The {@link Personalization}} to search in.
	 * @param passwordID Identifier (e.g. Tr03110.ID_PIN)
	 * @return Password or null if not available
	 */
	public static String getPasswordFromMasterFile(Personalization perso, byte passwordID) {
		if (perso == null) {
			BasicLogger.log("No personalization given", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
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
			BasicLogger.log("No personalization given", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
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
			BasicLogger.log("No personalization given", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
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
			BasicLogger.log("No personalization given", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return null;
		}
		MasterFile mf = PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class)
				.getMasterFile();
		switch (passwordID) {
		case Tr03110.ID_PIN:
			return ProfileHelper.getPinRetryCounterFromMasterFile(mf, perso);
		case Tr03110.ID_CAN:
		case Tr03110.ID_PUK:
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
			BasicLogger.log("No personalization given", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return null;
		}
		MasterFile mf = PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class)
				.getMasterFile();
		switch (passwordID) {
		case Tr03110.ID_PIN:
			return ProfileHelper.getPinRetryCounterDefaultFromMasterFile(mf);
		case Tr03110.ID_CAN:
		case Tr03110.ID_PUK:
			return ProfileHelper.getResetRetryCounterFromMasterFile(mf, perso, passwordID);
		default:
			return null;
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
			BasicLogger.log("No personalization given", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return false;
		}
		MasterFile mf = PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class)
				.getMasterFile();
		switch (passwordID) {
		case Tr03110.ID_PIN:
			return ProfileHelper.setPinRetryCounterDefaultInMasterFile(mf, value);
		case Tr03110.ID_CAN:
		case Tr03110.ID_PUK:
			return ProfileHelper.setResetRetryCounterInMasterFile(mf, passwordID, value);
		default:
			return false;
		}
	}

	/**
	 * Parses a binary CVCA certificate (the raw {@code *.cvcert} content).
	 *
	 * @param cvcData the binary certificate bytes
	 * @return the parsed certificate, or {@code null} if it cannot be parsed
	 */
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
