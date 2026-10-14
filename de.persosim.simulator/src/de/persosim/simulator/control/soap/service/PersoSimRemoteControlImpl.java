package de.persosim.simulator.control.soap.service;

import static org.globaltester.logging.BasicLogger.log;
import static org.globaltester.logging.BasicLogger.logException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;

import javax.jws.WebMethod;
import javax.jws.WebResult;
import javax.jws.WebService;
import javax.jws.soap.SOAPBinding;
import javax.xml.ws.Action;

import org.globaltester.control.AbstractRemoteControlHandler;
import org.globaltester.control.soap.JaxWsSoapAdapter;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.simulator.CommandParser;
import de.persosim.simulator.CommandParserResult;
import de.persosim.simulator.PersoSim;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;
import de.persosim.simulator.utils.HexString;


@WebService(serviceName = "PersoSimRemoteControlService", portName = "PersoSimRemoteControlPort", name = "PersoSimRemoteControl", targetNamespace = "http://service.soap.control.simulator.persosim.de/")
@SOAPBinding(style = SOAPBinding.Style.RPC)
public class PersoSimRemoteControlImpl extends AbstractRemoteControlHandler implements JaxWsSoapAdapter
{
	private static final String NOT_OK_PERSO_PREFIX = "NOT OK. Perso '";

	/** Result code: the call did what it was asked. */
	public static final int RESULT_OK = 0;
	/** Result code: the call was tried and failed (a profile that cannot be loaded, an APDU not processed). */
	public static final int RESULT_FAILED = 1;
	/**
	 * Result code of {@code loadPerso}: what was named is no profile file (it does not exist, is a directory
	 * or is no valid path). Nothing was tried, so a caller can treat it as a wrong argument rather than as a
	 * failure (the PersoSimController does: it reports the answer and ends without an error exit code).
	 */
	public static final int RESULT_NO_SUCH_FILE = 2;
	/** Whether the application may open dialogs. See {@link #enterNonInteractiveMode()}. */
	private static final String PREF_NON_INTERACTIVE = "PREF_NON_INTERACTIVE";

	@Override
	public String getIdentifier()
	{
		return "PersoSimRemoteControl";
	}

	@WebMethod
	@WebResult(partName = "return")
	@Action(input = "http://service.soap.control.simulator.persosim.de/PersoSimRemoteControl/loadPersoRequest", output = "http://service.soap.control.simulator.persosim.de/PersoSimRemoteControl/loadPersoResponse")
	public PersoSimRemoteControlResult loadPerso(String filePath)
	{
		String previousMode = enterNonInteractiveMode();
		try {
			return loadPersoInNonInteractiveMode(filePath);
		}
		finally {
			leaveNonInteractiveMode(previousMode);
		}
	}

	private PersoSimRemoteControlResult loadPersoInNonInteractiveMode(String filePath)
	{
		String command = CommandParser.CMD_LOAD_PERSONALIZATION + " " + filePath;
		log("Executing command: '" + command + "'", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		String[] commands = CommandParser.parseCommand(command);

		Path rootPathPersoFiles = ProfileHelper.getRootPathPersoFiles();
		if (rootPathPersoFiles != null)
			log("Root path Perso files: '" + rootPathPersoFiles.toAbsolutePath().toString() + "'", LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		// A name that is no path may mean one of the shipped profiles. ProfileHelper resolves it through
		// ProfileId, so the id, the file name, the personalization class and the profile number all work,
		// the same set CommandParser accepts at the console. It is resolved to the file below the
		// profiles root, which is also what makes the profile's overlay apply below.
		Path shippedProfile = ProfileHelper.resolveShippedProfile(filePath);
		if (shippedProfile != null) {
			filePath = shippedProfile.toString();
			log("Standard Profile file path: '" + filePath + "'", LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			commands[1] = filePath;
		}

		Path pathPerso = null;

		try {
			pathPerso = Path.of(filePath);
		}
		catch (IllegalArgumentException e) {
			logException("Invalid file path: '" + filePath + "'", e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			String resultMessage = NOT_OK_PERSO_PREFIX + filePath + "' could not be loaded. Invalid file path: '" + filePath + "'.";
			log(resultMessage, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return createResult(RESULT_NO_SUCH_FILE, resultMessage);
		}

		if (!Files.exists(pathPerso)) {
			String resultMessage = NOT_OK_PERSO_PREFIX + filePath + "' could not be loaded. File does not exist.";
			log(resultMessage, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return createResult(RESULT_NO_SUCH_FILE, resultMessage);
		}
		if (Files.isDirectory(pathPerso)) {
			String resultMessage = NOT_OK_PERSO_PREFIX + filePath + "' could not be loaded. Path is a directory.";
			log(resultMessage, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return createResult(RESULT_NO_SUCH_FILE, resultMessage);
		}

		boolean withOverlay = false;

		log("Path Perso file: '" + pathPerso.toAbsolutePath().toString() + "'", LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		if ((rootPathPersoFiles != null) && (pathPerso.startsWith(rootPathPersoFiles) || pathPerso.startsWith(rootPathPersoFiles.toAbsolutePath().toString().replace('\\', '/')))) {
			log("Default profiles root path", LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			Path pathPersoOverlay = Path.of(ProfileHelper.getOverlayFilePath(pathPerso));
			if (Files.exists(pathPersoOverlay) && !Files.isDirectory(pathPersoOverlay)) {
				log("Overlay file '" + pathPersoOverlay.toAbsolutePath().toString() + "' exists.", LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				withOverlay = true;
			}
			else {
				log("Overlay file '" + pathPersoOverlay.toAbsolutePath().toString() + "' does not exist.", LogLevel.WARN, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			}
		}

		PersoSim persoSim = de.persosim.simulator.Activator.getDefault().getSim();
		if (persoSim != null && !persoSim.isRunning()) {
			persoSim.startSimulator();
		}

		CommandParserResult commandParserResult = CommandParser.cmdLoadPersonalization(new ArrayList<>(Arrays.asList(commands)), withOverlay);

		int resultCode = 0;
		String resultMessage;
		if (commandParserResult.isOk()) {
			// CommandParserResult contains no message (null)
			resultMessage = "OK. Perso '" + filePath + "' loaded " + (withOverlay ? "with" : "without") + " overlay.";
			log(resultMessage, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}
		else {
			resultCode = 1;
			resultMessage = NOT_OK_PERSO_PREFIX + filePath + "' could not be loaded. " + commandParserResult.getMessage();
			log(resultMessage, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}

		return createResult(resultCode, resultMessage);
	}

	@WebMethod
	@WebResult(partName = "return")
	@Action(input = "http://service.soap.control.simulator.persosim.de/PersoSimRemoteControl/sendApduRequest", output = "http://service.soap.control.simulator.persosim.de/PersoSimRemoteControl/sendApduResponse")
	public PersoSimRemoteControlResult sendApdu(String apduAsHexString)
	{
		String previousMode = enterNonInteractiveMode();
		try {
			return sendApduInNonInteractiveMode(apduAsHexString);
		}
		finally {
			leaveNonInteractiveMode(previousMode);
		}
	}

	private PersoSimRemoteControlResult sendApduInNonInteractiveMode(String apduAsHexString)
	{
		String command = CommandParser.CMD_SEND_APDU + " " + apduAsHexString;
		log("Executing command: '" + command + "'", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		PersoSim persoSim = de.persosim.simulator.Activator.getDefault().getSim();
		if (persoSim != null && !persoSim.isRunning()) {
			persoSim.startSimulator();
		}

		String[] commands = CommandParser.parseCommand(command);

		CommandParserResult commandParserResult = CommandParser.cmdSendApdu(new ArrayList<>(Arrays.asList(commands)));

		String commandParserResultMessage = commandParserResult.getMessage();
		int resultCode = 0;
		String resultMessage = null;
		String resultAsHex = null;
		String resultPrettyPrint =null;
		if (commandParserResult.isOk()) {
			resultAsHex = commandParserResult.getResultAsHex();
			resultPrettyPrint = commandParserResultMessage.trim();
			resultMessage = "OK. SendApdu Result: '" + resultPrettyPrint + "'";
			log(resultMessage, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		} else {
			resultCode = 1;
			resultMessage = "NOT OK. SendApdu Result: '" + commandParserResultMessage + "'";
			log(resultMessage, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}

		return createResult(resultCode, resultMessage, resultAsHex, resultPrettyPrint);
	}

	@WebMethod
	@WebResult(partName = "return")
	@Action(input = "http://service.soap.control.simulator.persosim.de/PersoSimRemoteControl/resetRequest", output = "http://service.soap.control.simulator.persosim.de/PersoSimRemoteControl/resetResponse")
	public PersoSimRemoteControlResult reset()
	{
		String previousMode = enterNonInteractiveMode();
		try {
			return resetInNonInteractiveMode();
		}
		finally {
			leaveNonInteractiveMode(previousMode);
		}
	}

	private PersoSimRemoteControlResult resetInNonInteractiveMode()
	{
		log("Executing reset card", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		PersoSim persoSim = de.persosim.simulator.Activator.getDefault().getSim();
		int resultCode = 0;
		String resultMessage = null;
		String resultPrettyPrint = null;
		String resultHex = null;
		if (persoSim != null && persoSim.isRunning()) {
			byte[] atr = persoSim.cardReset();
			resultHex = HexString.encode(atr);
			resultPrettyPrint = HexString.dump(atr).trim();
			resultMessage = "OK. Card reset done (ATR: '" + resultPrettyPrint + "').";
		}
		else {
			resultMessage = "OK. PersoSim is not running. Nothing to reset.";
		}
		log(resultMessage, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		return createResult(resultCode, resultMessage, resultHex, resultPrettyPrint);
	}

	/**
	 * Switches PersoSim into non-interactive mode for the duration of a remote call and remembers what
	 * it was.
	 * <p>
	 * The mode decides whether a failed command opens a modal error dialog
	 * ({@code de.persosim.simulator.ui.Activator.executeUserCommands}, the path behind the log window's
	 * "Load Profile"): a dialog nobody is there to click would leave the application waiting. The callers
	 * restore the mode in a {@code finally}, so an exception cannot leave PersoSim non-interactive for the
	 * rest of the session, and they restore what it had been, not {@code false}.
	 *
	 * @return the mode to restore, for {@link #leaveNonInteractiveMode(String)}
	 */
	private static String enterNonInteractiveMode()
	{
		String previousMode = PersoSimPreferenceManager.getPreference(PREF_NON_INTERACTIVE);
		PersoSimPreferenceManager.storePreference(PREF_NON_INTERACTIVE, Boolean.TRUE.toString());
		return previousMode;
	}

	/**
	 * @param previousMode what {@link #enterNonInteractiveMode()} found, {@code null} if the preference
	 *                     was not set at all. That is restored as the interactive mode, the value the
	 *                     application sets at startup
	 */
	private static void leaveNonInteractiveMode(String previousMode)
	{
		PersoSimPreferenceManager.storePreference(PREF_NON_INTERACTIVE,
				previousMode == null ? Boolean.FALSE.toString() : previousMode);
	}

	@Override
	public <T> T getAdapter(Class<T> c)
	{
		if (c == JaxWsSoapAdapter.class) {
			return c.cast(this);
		}
		return null;
	}

	/**
	 * Helper method, cause standard wsimport does not create parameterized constructors.
	 */
	public static PersoSimRemoteControlResult createResult(int resultCode, String resultMessage, String resultAsHex, String resultPrettyPrint)
	{
		PersoSimRemoteControlResult result = new PersoSimRemoteControlResult();
		result.setResultCode(resultCode);
		result.setResultMessage(resultMessage);
		result.setResultAsHex(resultAsHex);
		result.setResultPrettyPrint(resultPrettyPrint);
		return result;
	}

	/**
	 * Helper method, cause standard wsimport does not create parameterized constructors.
	 */
	public static PersoSimRemoteControlResult createResult(int resultCode, String resultMessage)
	{
		PersoSimRemoteControlResult result = new PersoSimRemoteControlResult();
		result.setResultCode(resultCode);
		result.setResultMessage(resultMessage);
		return result;
	}

}
