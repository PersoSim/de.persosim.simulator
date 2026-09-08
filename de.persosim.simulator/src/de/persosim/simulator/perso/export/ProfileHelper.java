package de.persosim.simulator.perso.export;

import static org.globaltester.logging.BasicLogger.log;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.InvalidAlgorithmParameterException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.AlgorithmParameterSpec;
import java.security.spec.ECFieldFp;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

import org.globaltester.cryptoprovider.Crypto;
import org.globaltester.cryptoprovider.bc.CryptoProviderUtil;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.simulator.CommandParser;
import de.persosim.simulator.cardobjects.AuthObjectIdentifier;
import de.persosim.simulator.cardobjects.CardObject;
import de.persosim.simulator.cardobjects.ChangeablePasswordAuthObject;
import de.persosim.simulator.cardobjects.KeyPairObject;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.cardobjects.OidIdentifier;
import de.persosim.simulator.cardobjects.PasswordAuthObject;
import de.persosim.simulator.cardobjects.PasswordAuthObjectWithRetryCounter;
import de.persosim.simulator.crypto.CryptoUtil;
import de.persosim.simulator.crypto.StandardizedDomainParameters;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.PersonalizationFactory;
import de.persosim.simulator.platform.CommandProcessor;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.preferences.IniPreferenceStoreAccessor;
import de.persosim.simulator.protocols.Tr03110;
import de.persosim.simulator.protocols.ri.Ri;
import de.persosim.simulator.protocols.ri.RiOid;
import de.persosim.simulator.utils.HexString;
import jakarta.annotation.Nullable;

public abstract class ProfileHelper
{
	public static final String PERSO_FILES_PARENT_DIR = "profiles";
	public static final String PERSO_FILE_SUFFIX = ".perso";
	/**
	 * Bundled profiles that are never shown: {@code DefaultPersoGt.perso} is the reference card the
	 * simulator loads by itself and has the same data as {@code nPA_01_E-MUSTERMANN.perso}, so a second entry
	 * with the same content would only confuse. Kept in one place, because everything that lists
	 * profiles has to leave them out: the wizard's dropdowns and file dialog as well as the generated
	 * profile overview.
	 */
	public static final List<String> PROFILES_NOT_SHOWN = List.of("DefaultPersoGt.perso");
	public static final String OVERLAY_PROFILES_FILES_ROOT_PATH = "profiles_overlays_root_path";
	public static final String OVERLAY_PROFILES_FILES_PARENT_DIR = "profiles_overlays";
	public static final String OVERLAY_PROFILE_FILE_SUFFIX = ".json";
	public static final String OVERLAY_PROFILES_PREFS_FILE = OVERLAY_PROFILES_FILES_PARENT_DIR + ".preferences";

	/** Directory (sibling of {@code profiles}) holding imported CVCA trust-anchor {@code *.cvcert} files. */
	public static final String TRUSTANCHORS_FILES_PARENT_DIR = "trustanchors";
	/** Preference key to override the trust-anchors directory (defaults to {@code <persoRoot>/../trustanchors}). */
	public static final String TRUSTANCHORS_FILES_ROOT_PATH = "trustanchors_root_path";
	/** File-name suffix of a binary CVCA trust-anchor certificate. */
	public static final String TRUSTANCHOR_FILE_SUFFIX = ".cvcert";

	public static final String OVERLAY_PROFILES_PREF_CREATE_MISSING_PROFILES_OVERLAYS = "create_missing_profiles_overlays"; // default: true
	public static final String OVERLAY_PROFILES_PREF_OVERLAY_ALL = "overlay_all"; // default: true
	public static final String OVERLAY_PROFILES_PREF_PRETTY_PRINT = "pretty_print"; // default: false

	/**
	 * @param fileName a profile file name, e.g. {@code nPA_01_E-MUSTERMANN.perso}
	 * @return whether the profile may be shown in a list of profiles, see {@link #PROFILES_NOT_SHOWN}
	 */
	public static boolean isProfileShown(String fileName)
	{
		return fileName != null && !PROFILES_NOT_SHOWN.contains(fileName);
	}

	private static IniPreferenceStoreAccessor preferenceStoreAccessor = null;
	private static Path rootPathPersoFiles = null;
	private static Path rootPathProfileOverlays = null;


	private ProfileHelper()
	{
		// Do nothing
	}

	@Nullable
	public static synchronized IniPreferenceStoreAccessor getPreferenceStoreAccessorInstance()
	{
		if (getRootPathPersoFiles() == null) {
			// The store lives next to the profiles. Without that path there is none to read, so the caller
			// gets null (the @Nullable contract) instead of a NullPointerException from here.
			BasicLogger.log("Personalization root path not set", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return preferenceStoreAccessor;
		}
		if (preferenceStoreAccessor == null) {
			preferenceStoreAccessor = new IniPreferenceStoreAccessor(Paths.get(getRootPathPersoFiles().getParent().toAbsolutePath().toString(), OVERLAY_PROFILES_PREFS_FILE));
		}
		return preferenceStoreAccessor;
	}

	public static synchronized void setRootPathPersoFiles(Path rootPathPersoFilesToSet)
	{
		rootPathPersoFiles = rootPathPersoFilesToSet;
		log("Personalization root path is '" + rootPathPersoFiles.toAbsolutePath().toString() + "'.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		String rootAbsPathPersoFilesAsString = rootPathPersoFiles.toAbsolutePath().toString();
		Path rootPathOverlays = null;
		String rootPathOverlaysCfg = getPreferenceStoreAccessorInstance().get(ProfileHelper.OVERLAY_PROFILES_FILES_ROOT_PATH);
		if (rootPathOverlaysCfg != null) {
			rootPathOverlaysCfg = rootPathOverlaysCfg.trim();
			if (rootPathOverlaysCfg.contains("$HOME")) {
				String userHome = System.getProperty("user.home");
				if (userHome == null)
					BasicLogger.log("$HOME configured, but not set (user.home = null)", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				rootPathOverlaysCfg = rootPathOverlaysCfg.replace("$HOME", userHome);
			}
			rootPathOverlays = Path.of(rootPathOverlaysCfg);
			try {
				Files.createDirectories(rootPathOverlays);
			}
			catch (IOException e) {
				BasicLogger.logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			}

			if (Files.exists(rootPathOverlays) && Files.isDirectory(rootPathOverlays)) {
				log("Configured Overlays Profiles root path is '" + rootPathOverlays + "'.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				rootPathProfileOverlays = rootPathOverlays;
				return;
			}
			else {
				log("Configured Overlays Profiles root path '" + rootPathOverlays + "' does not exist or is not a directory. Default path will be used.", LogLevel.WARN,
						new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			}
		}
		rootPathProfileOverlays = Path
				.of(rootAbsPathPersoFilesAsString.substring(0, rootAbsPathPersoFilesAsString.lastIndexOf(ProfileHelper.PERSO_FILES_PARENT_DIR)) + ProfileHelper.OVERLAY_PROFILES_FILES_PARENT_DIR);
		log("Overlays Profiles root path is '" + rootPathProfileOverlays + "'.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
	}

	@Nullable
	public static synchronized Path getRootPathPersoFiles()
	{
		return rootPathPersoFiles;
	}

	@Nullable
	public static synchronized Path getRootPathProfileOverlays()
	{
		return rootPathProfileOverlays;
	}

	/**
	 * Returns the directory holding imported CVCA trust-anchor {@code *.cvcert} files, creating it if
	 * necessary. Uses the {@link #TRUSTANCHORS_FILES_ROOT_PATH} preference if set (with {@code $HOME}
	 * expansion), otherwise defaults to a {@code trustanchors} directory next to the {@code profiles}
	 * directory (i.e. {@code personalization/trustanchors}).
	 *
	 * @return the trust-anchors directory, or {@code null} if the personalization root path is unset
	 */
	@Nullable
	public static synchronized Path getRootPathTrustAnchors()
	{
		Path base = null;
		IniPreferenceStoreAccessor prefs = getPreferenceStoreAccessorInstance();
		String cfg = prefs == null ? null : prefs.get(TRUSTANCHORS_FILES_ROOT_PATH);
		if (cfg != null && !cfg.isBlank()) {
			cfg = cfg.trim();
			if (cfg.contains("$HOME")) {
				String userHome = System.getProperty("user.home");
				if (userHome == null)
					BasicLogger.log("$HOME configured, but not set (user.home = null)", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				else
					cfg = cfg.replace("$HOME", userHome);
			}
			base = Path.of(cfg);
		}
		else if (getRootPathPersoFiles() != null) {
			base = getRootPathPersoFiles().getParent().resolve(TRUSTANCHORS_FILES_PARENT_DIR);
		}
		if (base == null) {
			BasicLogger.log("Trust-anchors root path could not be resolved (personalization root path not set)", LogLevel.WARN,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return null;
		}
		try {
			Files.createDirectories(base);
		}
		catch (IOException e) {
			BasicLogger.logException(e.getMessage(), e, LogLevel.WARN, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}
		return base;
	}

	@Nullable
	private static KeyPairObject findKeyPairObject(MasterFile masterFile, OidIdentifier oid, Boolean privilegedOnly, Integer primaryId)
	{
		KeyPairObject keyPairObject = null;
		for (CardObject curCardObject : masterFile.findChildren(oid)) {
			if (curCardObject instanceof KeyPairObject curKeyPairObject) {
				boolean curKeyPairObjectPrivilegedOnly = curKeyPairObject.isPrivilegedOnly();
				int curKeyPairObjectPrimaryId = curKeyPairObject.getPrimaryIdentifier().getInteger();
				if ((privilegedOnly == null || (Boolean.TRUE.equals(privilegedOnly) && curKeyPairObjectPrivilegedOnly) || (Boolean.FALSE.equals(privilegedOnly) && !curKeyPairObjectPrivilegedOnly))
						&& (primaryId == null || primaryId.intValue() == curKeyPairObjectPrimaryId)) {
					keyPairObject = curKeyPairObject;
					break;
				}
			}
		}
		return keyPairObject;
	}

	@Nullable
	public static KeyPairObject findKeyPairObjectExt(MasterFile masterFile, OidIdentifier oid, Boolean privilegedOnly, Integer primaryId)
	{
		KeyPairObject keyPairObject = ProfileHelper.findKeyPairObject(masterFile, oid, privilegedOnly, primaryId);
		if (keyPairObject == null)
			keyPairObject = ProfileHelper.findKeyPairObject(masterFile, oid, privilegedOnly, null);
		if (keyPairObject == null) {
			BasicLogger.log("KeyPairObject not found", LogLevel.WARN, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return null;
		}
		return keyPairObject;
	}

	public static void getAllPathsRecursively(Path currentPath, List<Path> allFiles) throws IOException
	{
		if (!Files.exists(currentPath))
			return;
		try (DirectoryStream<Path> stream = Files.newDirectoryStream(currentPath)) {
			for (Path entry : stream) {
				if (Files.isDirectory(entry)) {
					getAllPathsRecursively(entry, allFiles);
				}
				else {
					allFiles.add(entry);
				}
			}
		}
	}

	public static void deleteDirectory(String rootDirPathToDelete) throws IOException
	{
		if (!Files.exists(Path.of(rootDirPathToDelete)))
			return;
		try (var dirStream = Files.walk(Paths.get(rootDirPathToDelete))) {
			dirStream.map(Path::toFile).sorted(Comparator.reverseOrder()).forEach(java.io.File::delete);
		}
	}


	@Nullable
	private static KeyPairObject updateKeyPairObject(MasterFile masterFile, OidIdentifier oid, Boolean privilegedOnly, Integer primaryId)
	{
		KeyPairObject foundKeyPairObject = ProfileHelper.findKeyPairObjectExt(masterFile, oid, privilegedOnly, primaryId);
		if (foundKeyPairObject == null) {
			return null;
		}

		KeyPair newKeyPair = null;
		try {
			newKeyPair = generateNewECKeyPair();
		}
		catch (NoSuchAlgorithmException | InvalidAlgorithmParameterException e) {
			BasicLogger.logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}
		try {
			if (newKeyPair != null)
				foundKeyPairObject.setKeyPair(newKeyPair);
		}
		catch (AccessDeniedException e) {
			BasicLogger.logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}

		return foundKeyPairObject;
	}

	public static void updateKeyPairObjectsFromOverlayProfile(MasterFile masterFile, List<Key> keysFromOverlayProfile)
	{
		for (Key currentKey : keysFromOverlayProfile) {
			KeyPairObject foundKeyPairObject = ProfileHelper.findKeyPairObjectExt(masterFile, new OidIdentifier(currentKey.getOidInternal()), currentKey.getPrivilegedOnly(), currentKey.getId());
			if (foundKeyPairObject == null) {
				return;
			}

			PrivateKey privateKey = null;
			try {
				String keyHex = currentKey.getContent();
				byte[] privateKeyRaw = HexString.toByteArray(keyHex);
				KeyFactory keyFactory = KeyFactory.getInstance("EC", Crypto.getCryptoProvider());
				PKCS8EncodedKeySpec keySpec = new PKCS8EncodedKeySpec(privateKeyRaw);
				privateKey = keyFactory.generatePrivate(keySpec);
			}
			catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
				BasicLogger.logException("Cannot generate new private key.", e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				return;
			}

			PublicKey publicKey = null;
			try {
				publicKey = CryptoProviderUtil.convertECPublicKeyFromECPrivateKey(privateKey);
			}
			catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
				BasicLogger.logException("Cannot generate new public key.", e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				return;
			}
			KeyPair keyPair = new KeyPair(publicKey, privateKey);
			try {
				foundKeyPairObject.setKeyPair(keyPair);
			}
			catch (AccessDeniedException e) {
				BasicLogger.logException("Cannot generate new key pair.", e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				return;
			}
		}
	}

	public static String getDumpPublicKey(KeyPairObject keyPairObject)
	{
		ECPublicKey pubKey = (ECPublicKey) keyPairObject.getKeyPair().getPublic();
		int referenceLength = CryptoUtil.getPublicPointReferenceLengthL(((ECFieldFp) pubKey.getParams().getCurve().getField()).getP());
		byte[] pubKeyBytes = CryptoUtil.encode(pubKey.getW(), referenceLength, CryptoUtil.ENCODING_UNCOMPRESSED);
		return HexString.dump(pubKeyBytes);
	}

	public static String getDumpPrivateKey(KeyPairObject keyPairObject)
	{
		ECPrivateKey privKey = (ECPrivateKey) keyPairObject.getKeyPair().getPrivate();
		byte[] privKeyBytes = privKey.getS().toByteArray();
		return HexString.dump(privKeyBytes);
	}

	public static void dumpKeyPairObjectPersoSimEditor(KeyPairObject keyPairObject, String keyPairSuffixToLog)
	{
		BasicLogger.log("Public Key " + keyPairSuffixToLog + ":\n" + getDumpPublicKey(keyPairObject), LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		BasicLogger.log("Private Key " + keyPairSuffixToLog + ":\n" + getDumpPrivateKey(keyPairObject), LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
	}

	public static KeyPair generateNewECKeyPair() throws NoSuchAlgorithmException, InvalidAlgorithmParameterException
	{
		KeyPairGenerator kpg = KeyPairGenerator.getInstance("ECDH");
		AlgorithmParameterSpec params = StandardizedDomainParameters.getDomainParameterSetById(13).getAlgorithmParameterSpec();
		kpg.initialize(params);
		return kpg.generateKeyPair();
	}

	/**
	 * Finds one of the two Restricted Identification key pairs in the MasterFile.
	 *
	 * @param masterFile the MasterFile to search
	 * @param riKeyId    {@link OrderedKeyList#ID_RI_1_SPERRMERKMAL} or {@link OrderedKeyList#ID_RI_2_PSEUDONYM}
	 * @return the matching {@link KeyPairObject}, or {@code null} if not found
	 */
	public static KeyPairObject findRiKeyPairObject(MasterFile masterFile, int riKeyId)
	{
		OidIdentifier riOid = new OidIdentifier(new RiOid(Ri.id_RI_ECDH_SHA_256));
		Boolean privilegedOnly = riKeyId == OrderedKeyList.ID_RI_2_PSEUDONYM ? Boolean.TRUE : Boolean.FALSE;
		return findKeyPairObjectExt(masterFile, riOid, privilegedOnly, riKeyId);
	}

	/**
	 * Persists the current key pairs of the given personalization into its JSON overlay profile
	 * (creating the overlay file at the overlays root if none exists yet).
	 *
	 * @return the absolute path of the written overlay file, or {@code null} if writing failed
	 */
	public static String persistOverlayProfileForPerso(Personalization perso)
	{
		String overlayFilePath = getOverlayProfileFilePathForPerso(perso);
		if (overlayFilePath == null) {
			String overlayFileName = perso.getClass().getSimpleName() + OVERLAY_PROFILE_FILE_SUFFIX;
			if ("DefaultPerso.json".equals(overlayFileName))
				overlayFileName = "DefaultPersoGt.json"; // special editor case
			overlayFilePath = getRootPathProfileOverlays().toAbsolutePath().toString() + java.io.File.separator + overlayFileName;
		}

		OverlayProfile overlayProfile = new ProfileMapper().mapPersoToOverlayProfile(perso);
		String prettyPrintCfg = getPreferenceStoreAccessorInstance().get(OVERLAY_PROFILES_PREF_PRETTY_PRINT);
		boolean prettyPrint = prettyPrintCfg != null
				&& ("true".equalsIgnoreCase(prettyPrintCfg.trim()) || "yes".equalsIgnoreCase(prettyPrintCfg.trim()));
		String jsonSerialized = overlayProfile.serialize(prettyPrint);

		try {
			Path path = Path.of(overlayFilePath);
			if (path.getParent() != null) {
				Files.createDirectories(path.getParent());
			}
			Files.write(path, jsonSerialized.getBytes(StandardCharsets.UTF_8));
			return path.toAbsolutePath().toString();
		}
		catch (IOException e) {
			BasicLogger.logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return null;
		}
	}


	/** @return whether the overlay profiles are written pretty-printed, according to the preferences */
	private static boolean isPrettyPrintConfigured()
	{
		String prettyPrintCfg = ProfileHelper.getPreferenceStoreAccessorInstance().get(ProfileHelper.OVERLAY_PROFILES_PREF_PRETTY_PRINT);
		return prettyPrintCfg != null
				&& ("true".equalsIgnoreCase(prettyPrintCfg.trim()) || "yes".equalsIgnoreCase(prettyPrintCfg.trim()));
	}

	/**
	 * @param perso       the personalization to map
	 * @param prettyPrint whether the JSON is pretty-printed
	 * @return the overlay profile of the personalization, with freshly created RI keys
	 */
	private static String overlayProfileWithNewRIKeys(Personalization perso, boolean prettyPrint)
	{
		MasterFile masterFile = PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class).getMasterFile();

		// Create new RI keys and update overlay profile
		updateKeyPairObject(masterFile, new OidIdentifier(new RiOid(Ri.id_RI_ECDH_SHA_256)), Boolean.FALSE, Integer.valueOf(OrderedKeyList.ID_RI_1_SPERRMERKMAL));
		updateKeyPairObject(masterFile, new OidIdentifier(new RiOid(Ri.id_RI_ECDH_SHA_256)), Boolean.TRUE, Integer.valueOf(OrderedKeyList.ID_RI_2_PSEUDONYM));

		OverlayProfile overlayProfile = new ProfileMapper().mapPersoToOverlayProfile(perso);
		return overlayProfile.serialize(prettyPrint);
	}


	public static void createMissingOverlayProfileFile(String persoFileAbsFilePath, String overlayFileAbsFilePath)
	{
		createMissingOverlayProfileFile(persoFileAbsFilePath, overlayFileAbsFilePath, isPrettyPrintConfigured());
	}

	/**
	 * Writes the overlay profile of one personalization file.
	 *
	 * @param persoFileAbsFilePath   the personalization file to read
	 * @param overlayFileAbsFilePath where the overlay profile is written
	 * @param prettyPrint            whether the JSON is pretty-printed
	 */
	public static void createMissingOverlayProfileFile(String persoFileAbsFilePath, String overlayFileAbsFilePath, boolean prettyPrint)
	{
		Personalization perso = CommandParser.getPerso(persoFileAbsFilePath, true);
		String jsonSerialized = overlayProfileWithNewRIKeys(perso, prettyPrint);
		try {
			Files.write(Path.of(overlayFileAbsFilePath), jsonSerialized.getBytes(StandardCharsets.UTF_8));
		}
		catch (IOException e) {
			BasicLogger.logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}

	}

	private static String createMissingOverlayProfileDirectories(String pathPersoAbsFilePath, String pathPersoFileName)
	{
		String pathAfterRootPathProfiles = pathPersoAbsFilePath.substring(pathPersoAbsFilePath.lastIndexOf(PERSO_FILES_PARENT_DIR) + PERSO_FILES_PARENT_DIR.length() + java.io.File.separator.length());
		int pathAfterRootPathProfilesLength = pathAfterRootPathProfiles.length() - pathPersoFileName.length();

		// Create related overlays directories (if not available)
		String overlayPath = rootPathProfileOverlays.toAbsolutePath().toString();
		String pathAfterRootPathProfilesWithoutFileName = "";
		if (pathAfterRootPathProfilesLength > 0) {
			pathAfterRootPathProfilesWithoutFileName = pathAfterRootPathProfiles.substring(0, pathAfterRootPathProfilesLength - java.io.File.separator.length());
			overlayPath = overlayPath + java.io.File.separator;
		}
		try {
			Files.createDirectories(Path.of(overlayPath + pathAfterRootPathProfilesWithoutFileName));
		}
		catch (IOException e) {
			BasicLogger.logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}
		return pathAfterRootPathProfilesWithoutFileName;
	}

	public static String getOverlayFilePath(Path pathPerso)
	{
		String pathPersoAbsFilePath = pathPerso.toAbsolutePath().toString();
		String pathPersoFileName = pathPerso.getFileName().toString();
		String pathAfterRootPathPersosWithoutFileName = ProfileHelper.createMissingOverlayProfileDirectories(pathPersoAbsFilePath, pathPersoFileName);

		// Named after the personalization class in the file, not after the file. See overlayNameOf.
		String currentFileNameOverlay = overlayNameOf(pathPerso);
		if (pathAfterRootPathPersosWithoutFileName != null && !pathAfterRootPathPersosWithoutFileName.isEmpty())
			pathAfterRootPathPersosWithoutFileName = pathAfterRootPathPersosWithoutFileName + File.separator;
		return rootPathProfileOverlays.toAbsolutePath().toString() + File.separator + pathAfterRootPathPersosWithoutFileName + currentFileNameOverlay;
	}


	public static void createAllMissingOverlayProfileFiles(Path rootPathProfiles)
	{
		IniPreferenceStoreAccessor preferenceStoreAccessor = ProfileHelper.getPreferenceStoreAccessorInstance();
		String createMissing = preferenceStoreAccessor.get(OVERLAY_PROFILES_PREF_CREATE_MISSING_PROFILES_OVERLAYS);
		if (createMissing != null && ("false".equalsIgnoreCase(createMissing.trim()) || "no".equalsIgnoreCase(createMissing.trim()))) {
			BasicLogger.log("Creating of Profiles Overlays is disabled. Missing Profiles Overlays files will NOT be created.", LogLevel.INFO,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return;
		}

		log("Personalization root path is '" + rootPathProfiles.toString() + "'.", LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		List<Path> allProfileFilePaths = new ArrayList<>();
		try {
			ProfileHelper.getAllPathsRecursively(rootPathProfiles, allProfileFilePaths);
		}
		catch (IOException e) {
			BasicLogger.logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}

		log("Overlays Profiles root path is '" + rootPathProfileOverlays.toAbsolutePath() + "'.", LogLevel.DEBUG,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		createOverlayProfileFiles(allProfileFilePaths, ProfileHelper::getOverlayFilePath, isPrettyPrintConfigured());
	}

	/**
	 * Creates the missing overlay profiles of a profile directory below the given overlays directory.
	 * This variant takes both roots instead of using the configured ones, so a caller (or a test) can
	 * work on its own directories without touching the shared configuration.
	 *
	 * @param rootPathProfiles the directory holding the {@code .perso} files
	 * @param rootPathOverlays the directory the overlay profiles are written to, mirroring the profiles'
	 *                         directory structure
	 * @param prettyPrint      whether the JSON is pretty-printed
	 * @throws IOException if the profile directory cannot be read
	 */
	public static void createAllMissingOverlayProfileFiles(Path rootPathProfiles, Path rootPathOverlays,
			boolean prettyPrint) throws IOException
	{
		List<Path> allProfileFilePaths = new ArrayList<>();
		ProfileHelper.getAllPathsRecursively(rootPathProfiles, allProfileFilePaths);
		createOverlayProfileFiles(allProfileFilePaths, perso -> overlayPathIn(rootPathProfiles, rootPathOverlays, perso),
				prettyPrint);
	}

	/**
	 * @param rootPathProfiles the profiles root
	 * @param rootPathOverlays the overlays root
	 * @param persoFile        a profile file below the profiles root
	 * @return where its overlay profile belongs: the same relative directory below the overlays root, and
	 *         the name of the personalization class the file holds, plus the overlay suffix
	 */
	private static String overlayPathIn(Path rootPathProfiles, Path rootPathOverlays, Path persoFile)
	{
		Path relativeDirectory = rootPathProfiles.toAbsolutePath().relativize(persoFile.toAbsolutePath()).getParent();
		Path target = rootPathOverlays.toAbsolutePath();
		if (relativeDirectory != null) {
			target = target.resolve(relativeDirectory);
		}
		return target.resolve(overlayNameOf(persoFile)).toString();
	}

	/**
	 * The overlay of a profile is named after its personalization class, not after its file:
	 * {@link #getOverlayProfileFilePathForPerso(Personalization)} looks for that name and the RCP's
	 * "Persist" writes it, and a {@link Personalization} knows its class but not the file it came from. With
	 * a file like {@code eAT_01_K-SATO.perso}, naming the overlay after the file would create an overlay
	 * that is never found again.
	 *
	 * @param persoFile a personalization file
	 * @return the name its overlay profile has to have
	 */
	private static String overlayNameOf(Path persoFile)
	{
		String fileName = persoFile.getFileName().toString();
		try {
			Personalization perso = CommandParser.getPerso(persoFile.toAbsolutePath().toString(), true);
			if (perso != null) {
				return perso.getClass().getSimpleName() + OVERLAY_PROFILE_FILE_SUFFIX;
			}
		}
		catch (RuntimeException e) {
			// An outdated or foreign file, or one whose personalization class is missing from this build:
			// deserializing it throws. Answering with the file's own name keeps the caller's per-file
			// try/catch in charge, which reports and skips this one file. One unusable profile must not
			// stop the others, and above all it must not keep the application from starting.
			BasicLogger.log("Cannot read '" + fileName + "' to name its overlay profile, using the file name.",
					LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}
		return fileName.substring(0, fileName.lastIndexOf(PERSO_FILE_SUFFIX)) + OVERLAY_PROFILE_FILE_SUFFIX;
	}

	/**
	 * Writes the overlay profile of every given personalization file that has none yet. A file that
	 * cannot be read is reported and skipped: one unusable profile must not stop the others, and above
	 * all it must not prevent the application from starting. That happens with a foreign or outdated
	 * {@code .perso}, or with one whose personalization class is missing from this build.
	 *
	 * @param persoFilePaths the personalization files to process
	 * @param overlayPathOf  where the overlay profile of a personalization file belongs
	 * @param prettyPrint    whether the JSON is pretty-printed
	 */
	private static void createOverlayProfileFiles(List<Path> persoFilePaths,
			java.util.function.Function<Path, String> overlayPathOf, boolean prettyPrint)
	{
		for (Path currentPath : persoFilePaths) {
			String currentAbsFilePath = currentPath.toAbsolutePath().toString();
			String currentAbsFilePathOverlay = overlayPathOf.apply(currentPath);
			if (Files.exists(Path.of(currentAbsFilePathOverlay))) {
				log("Overlay Profile file '" + currentAbsFilePathOverlay + "' already exists.", LogLevel.DEBUG,
						new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				continue;
			}
			log("Overlay Profile file '" + currentAbsFilePathOverlay + "' does not exist and will be created.",
					LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			try {
				Path overlayDirectory = Path.of(currentAbsFilePathOverlay).getParent();
				if (overlayDirectory != null) {
					Files.createDirectories(overlayDirectory);
				}
				ProfileHelper.createMissingOverlayProfileFile(currentAbsFilePath, currentAbsFilePathOverlay, prettyPrint);
				log("Overlay Profile file '" + currentAbsFilePathOverlay + "' created successfully.", LogLevel.INFO,
						new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			}
			catch (IOException | RuntimeException e) {
				BasicLogger.logException("Profile file '" + currentAbsFilePath
						+ "' could not be read and is skipped. No Overlay Profile was created for it", e,
						LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			}
		}
	}


	@Nullable
	public static String getOverlayProfileFilePathForPerso(Personalization perso)
	{
		if (rootPathProfileOverlays == null) {
			// Without a configured overlays root there is nothing to look for.
			return null;
		}
		String overlayProfileFilePath = null;
		List<Path> allOverlayProfileFilePaths = new ArrayList<>();
		try {
			ProfileHelper.getAllPathsRecursively(rootPathProfileOverlays, allOverlayProfileFilePaths);
		}
		catch (IOException e) {
			BasicLogger.logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}
		String persoFileName = perso.getClass().getSimpleName() + OVERLAY_PROFILE_FILE_SUFFIX;
		if ("DefaultPerso.json".equals(persoFileName))
			persoFileName = "DefaultPersoGt.json"; // special editor case
		for (Path current : allOverlayProfileFilePaths) {
			String currentAsString = current.toString();
			if (currentAsString.endsWith(persoFileName)) {
				overlayProfileFilePath = currentAsString;
				log("Found Overlay Profile file for '" + perso.getClass().getSimpleName() + "' : '" + overlayProfileFilePath + "'.", LogLevel.INFO,
						new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				break;
			}
		}
		if (overlayProfileFilePath == null)
			log("Found no Overlay Profile file for '" + perso.getClass().getSimpleName() + " in root path: '" + getRootPathProfileOverlays().toString() + "'.", LogLevel.INFO,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		return overlayProfileFilePath;
	}

	public static void handleOverlayProfile(Personalization perso)
	{
		IniPreferenceStoreAccessor preferenceStoreAccessor = ProfileHelper.getPreferenceStoreAccessorInstance();
		if (preferenceStoreAccessor == null) {
			// No personalization root path configured (yet): there is no overlay store to read, so the
			// profile is used as it is instead of failing.
			BasicLogger.log("No Profiles Overlays store configured. Profile '" + perso.getClass().getSimpleName()
					+ "' will NOT be overlaid.", LogLevel.DEBUG,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return;
		}
		String createMissing = preferenceStoreAccessor.get(OVERLAY_PROFILES_PREF_CREATE_MISSING_PROFILES_OVERLAYS);
		if (createMissing != null && ("false".equalsIgnoreCase(createMissing.trim()) || "no".equalsIgnoreCase(createMissing.trim()))) {
			BasicLogger.log("Creating of Profiles Overlays is disabled. Profile '" + perso.getClass().getSimpleName() + "' will NOT be overlaid.", LogLevel.INFO,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return;
		}
		// preferenceStoreAccessor.set(OVERLAY_PROFILES_PREF_OVERLAY_ALL, "true");
		String overlayAll = preferenceStoreAccessor.get(OVERLAY_PROFILES_PREF_OVERLAY_ALL);
		if (overlayAll != null && ("false".equalsIgnoreCase(overlayAll.trim()) || "no".equalsIgnoreCase(overlayAll.trim()))) {
			BasicLogger.log("Profiles Overlaying is disabled. Profile '" + perso.getClass().getSimpleName() + "' will NOT be overlaid.", LogLevel.INFO,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return;
		}

		BasicLogger.log("Profile '" + perso.getClass().getSimpleName() + "' will be overlaid.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		OverlayProfile overlayProfile = getOverlayProfileForPerso(perso, false);
		if (overlayProfile == null)
			return;
		MasterFile masterFile = PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class).getMasterFile();
		ProfileHelper.updateKeyPairObjectsFromOverlayProfile(masterFile, overlayProfile.getKeys());
		BasicLogger.log("Profile '" + perso.getClass().getSimpleName() + "' overlaid successfully.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
	}

	@Nullable
	public static OverlayProfile getOverlayProfileForPerso(Personalization perso, boolean hasToExist)
	{
		String overlayProfileFilePath = ProfileHelper.getOverlayProfileFilePathForPerso(perso);
		if (overlayProfileFilePath == null) {
			if (hasToExist)
				BasicLogger.log("Cannot get Overlay Profile file path for personalization '" + perso.getClass().getSimpleName() + "'.", LogLevel.ERROR,
						new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return null;
		}
		return getOverlayProfile(overlayProfileFilePath);
	}

	@Nullable
	public static OverlayProfile getOverlayProfile(String overlayProfileFilePath)
	{
		String overlaySerialized;
		try {
			overlaySerialized = ProfileHelper.readOverlayProfileFromFile(overlayProfileFilePath);
		}
		catch (IOException e) {
			return null;
		}
		return (OverlayProfile) ProfileBase.deserialize(overlaySerialized, OverlayProfile.class);
	}

	public static Personalization readPersoFromFile(String persoFilePath) throws IOException
	{
		try (Reader reader = Files.newBufferedReader(Path.of(persoFilePath))) {
			return (Personalization) PersonalizationFactory.unmarshal(reader);
		}
		catch (IOException e) {
			BasicLogger.logException("Reading the personalization file '" + persoFilePath + "' failed.", e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			throw e;
		}
	}

	public static String readOverlayProfileFromFile(String overlayProfileFilePath) throws IOException
	{
		try {
			return Files.readString(Path.of(overlayProfileFilePath));
		}
		catch (IOException e) {
			BasicLogger.logException("Reading the Overlay Profile file '" + overlayProfileFilePath + "' failed.", e, LogLevel.ERROR,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			throw e;
		}
	}

	@Nullable
	public static String getPasswordFromMasterFile(MasterFile masterFile, byte passwordID) {
		String password = null;
		AuthObjectIdentifier passwordOID = new AuthObjectIdentifier(passwordID);
		Collection<CardObject> cardObjects = masterFile.findChildren(passwordOID);
		for (CardObject cardObject : cardObjects) {
			if (cardObject instanceof PasswordAuthObject passwordObject) {
				password = new String(passwordObject.getPassword());
				break;
			}
		}
		return password;
	}

	/**
	 * Sets PIN, CAN or PUK on the MasterFile, if the matching auth object is changeable.
	 *
	 * @param masterFile  the MasterFile to modify
	 * @param passwordID  {@code Tr03110.ID_PIN} / {@code ID_CAN} / {@code ID_PUK}
	 * @param newPassword the new password bytes
	 * @return {@code true} if written; {@code false} if no changeable password object with that id exists
	 * @throws AccessDeniedException if the auth object rejects the change (e.g. access conditions)
	 */
	public static boolean setPasswordInMasterFile(MasterFile masterFile, byte passwordID, byte[] newPassword)
			throws AccessDeniedException {
		AuthObjectIdentifier passwordOID = new AuthObjectIdentifier(passwordID);
		Collection<CardObject> cardObjects = masterFile.findChildren(passwordOID);
		for (CardObject cardObject : cardObjects) {
			if (cardObject instanceof ChangeablePasswordAuthObject passwordObject) {
				passwordObject.setPassword(newPassword);
				return true;
			}
		}
		return false;
	}

	/**
	 * Sets the allowed password length range of PIN, CAN or PUK on the MasterFile.
	 *
	 * @return {@code true} if set; {@code false} if no changeable password object with that id exists
	 */
	public static boolean setPasswordLengthInMasterFile(MasterFile masterFile, byte passwordID, int minLength,
			int maxLength) {
		AuthObjectIdentifier passwordOID = new AuthObjectIdentifier(passwordID);
		Collection<CardObject> cardObjects = masterFile.findChildren(passwordOID);
		for (CardObject cardObject : cardObjects) {
			if (cardObject instanceof ChangeablePasswordAuthObject passwordObject) {
				passwordObject.setPasswordLength(minLength, maxLength);
				return true;
			}
		}
		return false;
	}

	@Nullable
	public static Integer getPinRetryCounterFromMasterFile(MasterFile masterFile, Personalization perso) {
		Integer counter = null;
		AuthObjectIdentifier oid = new AuthObjectIdentifier(Tr03110.ID_PIN);
		Collection<CardObject> cardObjects = masterFile.findChildren(oid);
		for (CardObject cardObject : cardObjects) {
			if (cardObject instanceof PasswordAuthObjectWithRetryCounter pinObject) {
				counter = pinObject.getRetryCounterCurrentValue();
				break;
			}
		}
		return counter;
	}

	/**
	 *
	 * @param masterFile
	 * @param perso
	 * @param passwordID Tr03110.ID_CAN or Tr03110.ID_PUK
	 * @return
	 */
	@Nullable
	public static Integer getResetRetryCounterFromMasterFile(MasterFile masterFile, Personalization perso, byte passwordID) {
		Integer counter = null;
		AuthObjectIdentifier oid = new AuthObjectIdentifier(passwordID);
		Collection<CardObject> cardObjects = masterFile.findChildren(oid);
		for (CardObject cardObject : cardObjects) {
			if (cardObject instanceof ChangeablePasswordAuthObject passwordObject) {
				if (passwordObject.isResetRetryCounterAvailable())
					counter = passwordObject.getResetRetryCounterCurrentValue();
				break;
			}
		}
		return counter;
	}

	/**
	 * Gets the default (initial) PIN retry counter value from the MasterFile.
	 *
	 * @return the default retry counter, or {@code null} if no PIN retry-counter object exists
	 */
	@Nullable
	public static Integer getPinRetryCounterDefaultFromMasterFile(MasterFile masterFile) {
		AuthObjectIdentifier oid = new AuthObjectIdentifier(Tr03110.ID_PIN);
		for (CardObject cardObject : masterFile.findChildren(oid)) {
			if (cardObject instanceof PasswordAuthObjectWithRetryCounter pinObject) {
				return pinObject.getRetryCounterDefaultValue();
			}
		}
		return null;
	}

	/**
	 * Sets the default (initial) PIN retry counter value on the MasterFile.
	 *
	 * @return {@code true} if written; {@code false} if no PIN retry-counter object exists
	 */
	public static boolean setPinRetryCounterDefaultInMasterFile(MasterFile masterFile, int newDefaultValue) {
		AuthObjectIdentifier oid = new AuthObjectIdentifier(Tr03110.ID_PIN);
		for (CardObject cardObject : masterFile.findChildren(oid)) {
			if (cardObject instanceof PasswordAuthObjectWithRetryCounter pinObject) {
				pinObject.setRetryCounterDefaultValue(newDefaultValue);
				return true;
			}
		}
		return false;
	}

	/**
	 * Sets the reset retry counter value of PIN, CAN or PUK on the MasterFile (its pristine/default
	 * value for profile authoring). If the auth object had no reset retry counter yet, setting a value
	 * makes one available.
	 *
	 * @return {@code true} if written; {@code false} if no changeable password object with that id exists
	 */
	public static boolean setResetRetryCounterInMasterFile(MasterFile masterFile, byte passwordID, int value) {
		AuthObjectIdentifier oid = new AuthObjectIdentifier(passwordID);
		for (CardObject cardObject : masterFile.findChildren(oid)) {
			if (cardObject instanceof ChangeablePasswordAuthObject passwordObject) {
				passwordObject.setResetRetryCounterCurrentValue(value);
				return true;
			}
		}
		return false;
	}
}
