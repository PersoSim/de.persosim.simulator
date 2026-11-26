package de.persosim.simulator;

import static org.globaltester.logging.BasicLogger.log;
import static org.globaltester.logging.BasicLogger.logException;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;
import org.globaltester.simulator.Simulator;
import org.osgi.framework.Bundle;

import com.thoughtworks.xstream.XStreamException;

import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.PersonalizationFactory;
import de.persosim.simulator.perso.ProfileId;
import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.utils.HexString;

/**
 * This class provides methods that parse console commands for the control of
 * the Simulator and calls the corresponding methods of the {@link Simulator}
 * interface.
 *
 * @author mboonk
 *
 */
public class CommandParser
{
	private static final String PERSONALIZATION_FOR_IDENTIFIER = "Personalization for identifier '";


	public static final int DEFAULT_SIM_PORT = 9876;
	public static final String DEFAULT_SIM_HOST = "localhost";

	public static final String CMD_START = "start";
	public static final String CMD_RESTART = "restart";
	public static final String CMD_STOP = "stop";
	public static final String CMD_EXIT = "exit";
	public static final String ARG_SET_PORT = "-port";
	public static final String CMD_LOAD_PERSONALIZATION = "loadperso";
	public static final String ARG_LOAD_PERSONALIZATION = "-perso";
	public static final String CMD_SEND_APDU = "sendapdu";
	public static final String CMD_HELP = "help";
	public static final String ARG_HELP = "-h";
	public static final String CMD_CONSOLE_ONLY = "--consoleOnly";

	public static final String LOG_UNKNOWN_ARG = "unknown argument";
	public static final String LOG_NO_OPERATION = "nothing to process";

	private static boolean processingCommandLineArguments = false;

	public static final String PERSO_PATH = "personalization/profiles/";
	public static final String PERSO_FILE_POSTFIX = ".perso";

	/**
	 * Told about every personalization a command loaded into the simulator - {@code loadperso} from the
	 * remote control (PersoSimController), the console or the log window's "Load Profile". The user interface
	 * registers here to show what the card now is, exactly as if the user had selected that profile. A
	 * personalization the user interface loads itself does not go through this class and is not reported.
	 */
	private static final List<Consumer<Path>> personalizationLoadedListeners = new CopyOnWriteArrayList<>();

	private CommandParser()
	{
		// hide implicit public constructor
	}

	/**
	 * This method processes the command for starting the simulator.
	 *
	 * @param args
	 *            arguments that may contain a start command
	 * @return whether instantiation and starting was successful
	 */
	public static CommandParserResult cmdStartSimulator(List<String> args) {
		if (args != null && !args.isEmpty()) {
			String cmd = args.get(0);

			if (cmd.equals(CMD_START)) {
				args.remove(0);
				de.persosim.simulator.Activator.getDefault().enableService();
				if (getPersoSim() == null) {
					log(CommandParser.class, "Enabling the PersoSimService failed!", LogLevel.ERROR);
				}

				boolean started = getPersoSim().startSimulator();
				if (started)
					return new CommandParserResult(true, null);
				else
					return new CommandParserResult(false, "PersoSimService not started!");
			}
		}

		return null;
	}

	/**
	 * This method processes the command for stopping the simulator.
	 *
	 * @param args
	 *            arguments that may contain a stop command
	 * @return whether stopping was successful
	 */
	public static CommandParserResult cmdStopSimulator(List<String> args) {
		if (args != null && !args.isEmpty()) {
			String cmd = args.get(0);

			if (cmd.equals(CMD_STOP)) {
				args.remove(0);
				if (getPersoSim() != null) {
					de.persosim.simulator.Activator.getDefault().disableService();
						return new CommandParserResult(true, null);
				}
				else {
					String message = "No running PersoSimService found!";
					log(CommandParser.class, message, LogLevel.WARN);
						return new CommandParserResult(false, message);
				}
			}
		}

		return null;
	}


	/**
	 * This method processes the command for restarting the simulator.
	 *
	 * @param args
	 *            arguments that may contain a restart command
	 * @return whether restarting was successful
	 */
	public static CommandParserResult cmdRestartSimulator(List<String> args) {
		if (args != null && !args.isEmpty()) {
			String cmd = args.get(0);

			if (cmd.equals(CMD_RESTART)) {
				args.remove(0);
				if (getPersoSim() != null) {
					boolean restarted = getPersoSim().restartSimulator();
					if (restarted)
						return new CommandParserResult(true, null);
					else
						return new CommandParserResult(false, "PersoSimService not restarted!");
				}
				else {
					String message = "No running PersoSimService found!";
					log(CommandParser.class, message, LogLevel.WARN);
						return new CommandParserResult(false, message);
				}
			}
		}

		return null;
	}


	/**
	 * This method processes the send APDU command according to the provided arguments.
	 *
	 * @param args
	 *            the arguments provided for processing
	 * @return whether processing has been successful
	 */
	public static CommandParserResult cmdSendApdu(List<String> args) {
		if ((args != null) && (args.size() >= 2)) {
			String cmd = args.get(0);

			if (cmd.equals(CMD_SEND_APDU)) {
				String result;
				if (getPersoSim() != null) {
					try {
						PersoSim sim = getPersoSim();
						CommandParserResult commandParserResult = sendCmdApdu(sim, "sendApdu " + args.get(1));
		    			args.remove(0);
		    			args.remove(0);
		    			return commandParserResult; // ok
		    		} catch(RuntimeException e) {
		    			result = "Unable to send APDU! Reason is: " + e.getMessage();
						logException(result, e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		    			args.remove(0);
		    			return new CommandParserResult(false, result, e);
		    		}
				} else {
					String message = "Please enable the PersoSimService before sending APDUs!";
					log(CommandParser.class, message, LogLevel.WARN);
					return new CommandParserResult(false, message);
				}
			} else{
				return new CommandParserResult(false, "No send APDU command!");
			}
		}

		return null;
	}

	/**
	 * This method prints the help menu to the command line.
	 */
	private static void printHelpArgs()
	{
		log(CommandParser.class, "Available commands:", LogLevel.INFO);
		log(CommandParser.class, ARG_LOAD_PERSONALIZATION + " <file name>", LogLevel.INFO);
		log(CommandParser.class, ARG_SET_PORT + " <port number>", LogLevel.INFO);
		log(CommandParser.class, ARG_HELP, LogLevel.INFO);
	}

	/**
	 * This method prints the help menu to the user command line.
	 */
	private static void printHelpCmd()
	{
		log(CommandParser.class, "Available commands:", LogLevel.INFO);
		log(CommandParser.class, CMD_SEND_APDU + " <hexstring>", LogLevel.INFO);
		log(CommandParser.class, CMD_LOAD_PERSONALIZATION + " <file name>", LogLevel.INFO);
		log(CommandParser.class, CMD_START, LogLevel.INFO);
		log(CommandParser.class, CMD_RESTART, LogLevel.INFO);
		log(CommandParser.class, CMD_STOP, LogLevel.INFO);
		log(CommandParser.class, CMD_HELP, LogLevel.INFO);
	}

	/**
	 * This method processes the load personalization command according to the provided arguments.
	 *
	 * @param args
	 *            the arguments provided for processing the load personalization command
	 * @return whether processing of the load personalization command has been successful
	 */
	public static CommandParserResult cmdLoadPersonalization(List<String> args, boolean withOverlayProfile) {

		if ((args != null) && (args.size() >= 2)) {
			String cmd = args.get(0);

			if (cmd.equals(CMD_LOAD_PERSONALIZATION) || cmd.equals(ARG_LOAD_PERSONALIZATION)) {

				String arg = args.get(1);

				args.remove(0);
				args.remove(0);

				Personalization perso = null;
				try {
					perso = getPerso(arg, withOverlayProfile);
				} catch (IllegalArgumentException e) {
					String message = "Unable to load personalization!";
					logException(message, e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
					return new CommandParserResult(false, message, e);
				}

				if (perso != null) {
					PersoSim sim = getPersoSim();
					if (sim != null) {
						if (sim.loadPersonalization(perso)){
							notifyPersonalizationLoaded(arg);
							return new CommandParserResult(true, null);
						}
					} else {
						String message = "Please enable the PersoSimService before loading a personalization!";
						log(CommandParser.class, message, LogLevel.WARN);
						return new CommandParserResult(false, message);
					}
				}
			}
		}

		return null;
	}

	/**
	 * This method parses the given identifier and loads the personalization
	 *
	 * @param identifier
	 * @param withOverlayProfile
	 * @return a personalization object
	 * @throws IllegalArgumentException if the identifier does not reference a loadable perso
	 */
	public static Personalization getPerso(String identifier, boolean withOverlayProfile) throws IllegalArgumentException {
		log("Trying to load personalization for identifier '" + identifier + "'", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		InputStream stream = null;

		if (Files.exists(Paths.get(identifier))) {
			try {
				stream = Files.newInputStream(Paths.get(identifier));
			} catch (IOException e) {
				throw new IllegalArgumentException("Unable to load personalization from file!", e);
			}
		}
		else {
			// No path, so the identifier names one of the shipped profiles: its id, its file name or (the historic
			// form of this command) its profile number. ProfileId is the single table that resolves all of them, so
			// none of the three can drift away from the files.

			if (Activator.getContext() == null) {
				throw new IllegalArgumentException("Loading a shipped profile by id, name or number is supported only when running within an OSGi environment!");
			}

			ProfileId profile = ProfileId.of(identifier);
			if (profile == null) {
				throw new IllegalArgumentException("Identifier '" + identifier + "' is no existing path and names none of the shipped profiles!");
			}

			log("trying to load the shipped profile '" + profile.id() + "' (" + profile.fileName() + ")", LogLevel.INFO,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

			Bundle plugin = Activator.getContext().getBundle();

			// PERSO_PATH ends with the separator a bundle entry uses. A File.separator here would be a
			// backslash on Windows, which is not what Bundle.getEntry expects.
			String entry = PERSO_PATH + profile.fileName();
			URL url = plugin.getEntry(entry);
			if (url == null) {
				throw new IllegalArgumentException("The shipped profile '" + profile.id() + "' was not found at '" + entry + "'!");
			}

			try {
				stream = url.openConnection().getInputStream();
			} catch (IOException e) {
				throw new IllegalArgumentException("Unable to load personalization from Bundle content!", e);
			}
		}

		// load perso from the identified file
		Personalization perso = null;
		try {
			perso = (Personalization) PersonalizationFactory.unmarshal(stream);
			if (perso != null)
				log(CommandParser.class, PERSONALIZATION_FOR_IDENTIFIER + identifier + "' (Profile: '" + perso.getClass().getSimpleName() + "') loaded.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			else {
				String message = PERSONALIZATION_FOR_IDENTIFIER + identifier + "' could not be loaded!";
				log(CommandParser.class, message, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				throw new IllegalArgumentException(message);
			}
		} catch (XStreamException e) {
			throw new IllegalArgumentException("Unable to deserialize personalization!", e);
		}

		if (withOverlayProfile)
			ProfileHelper.handleOverlayProfile(perso);
		else
			log(PERSONALIZATION_FOR_IDENTIFIER + identifier + "' (Profile: '" + perso.getClass().getSimpleName() + "') will NOT be overlaid.", LogLevel.INFO,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		return perso;
	}

	public static List<CommandParserResult> executeUserCommands(boolean withOverlayProfile, String... args) {
		List<CommandParserResult> results = new ArrayList<>();

		if ((args == null) || (args.length == 0)) {
			log(CommandParser.class, LOG_NO_OPERATION, LogLevel.INFO);
			// results.add(new CommandParserResult(true, LOG_NO_OPERATION)); // do not add entry to results
			return results;
		}

		ArrayList<String> currentArgs = new ArrayList<>(Arrays.asList(args)); // plain return value of Arrays.asList() does not support required remove operation

		for (int i = currentArgs.size() - 1; i >= 0; i--) {
			if (currentArgs.get(i) == null) {
				currentArgs.remove(i);
			}
		}

		if (currentArgs.isEmpty()) {
			log(CommandParser.class, LOG_NO_OPERATION, LogLevel.INFO);
			// results.add(new CommandParserResult(true, LOG_NO_OPERATION)); // do not add entry to results
			return results;
		}

		int noOfArgsWhenCheckedLast;
		while (!currentArgs.isEmpty()) {
			noOfArgsWhenCheckedLast = currentArgs.size();

			CommandParserResult result = cmdLoadPersonalization(currentArgs, withOverlayProfile);
			if (result != null)
				results.add(result);
			result = cmdSendApdu(currentArgs);
			if (result != null)
				results.add(result);
			result = cmdStartSimulator(currentArgs);
			if (result != null)
				results.add(result);
			result = cmdRestartSimulator(currentArgs);
			if (result != null)
				results.add(result);
			result = cmdStopSimulator(currentArgs);
			if (result != null)
				results.add(result);
			result = cmdHelp(currentArgs);
			if (result != null)
				results.add(result);

			if (noOfArgsWhenCheckedLast == currentArgs.size()) {
				// first command in queue has not been processed
				String currentArgument = currentArgs.get(0);
				log(CommandParser.class, LOG_UNKNOWN_ARG + " \"" + currentArgument + "\" will be ignored, processing of arguments stopped", LogLevel.WARN);
				currentArgs.remove(0);
				printHelpCmd();
				break;
			}
		}
		return results;
	}

	/**
	 * This method implements the execution of commands initiated by command line arguments.
	 *
	 * @param args
	 *            the parsed commands and arguments
	 */
	public static void handleArgs(String... args)
	{
		if ((args == null) || (args.length == 0)) {
			log(CommandParser.class, LOG_NO_OPERATION, LogLevel.INFO);
			return;
		}

		processingCommandLineArguments = true;

		List<String> currentArgs = Arrays.asList(args);
		// the list returned by Arrays.asList() does not support optional but required remove operation
		currentArgs = new ArrayList<>(currentArgs);

		for (int i = currentArgs.size() - 1; i >= 0; i--) {
			if (currentArgs.get(i) == null) {
				currentArgs.remove(i);
			}
		}

		if (currentArgs.isEmpty()) {
			log(CommandParser.class, LOG_NO_OPERATION, LogLevel.INFO);
			return;
		}

		int noOfArgsWhenCheckedLast;
		while (!currentArgs.isEmpty()) {
			noOfArgsWhenCheckedLast = currentArgs.size();

			cmdLoadPersonalization(currentArgs, true);
			cmdHelp(currentArgs);

			if (!currentArgs.isEmpty() && currentArgs.get(0).equals(CMD_CONSOLE_ONLY)) {
				// do no actual processing, i.e. prevent simulator from logging unknown command error as command has already been processed
				// command is passed on as part of unprocessed original command line arguments
				currentArgs.remove(0);
			}

			if (noOfArgsWhenCheckedLast == currentArgs.size()) {
				// first command in queue has not been processed
				String currentArgument = currentArgs.get(0);
				log(CommandParser.class, LOG_UNKNOWN_ARG + " \"" + currentArgument + "\" will be ignored, processing of arguments stopped", LogLevel.ERROR);
				currentArgs.remove(0);
				printHelpCmd();
				break;
			}
		}

		processingCommandLineArguments = false;
	}

	public static CommandParserResult cmdHelp(List<String> args) {
		if (args != null && !args.isEmpty()) {
			String cmd = args.get(0);

			if (cmd.equals(CMD_HELP) || cmd.equals(ARG_HELP)) {
				args.remove(0);

				if (processingCommandLineArguments) {
					printHelpArgs();
				}
				else {
					printHelpCmd();
				}
				return new CommandParserResult(true, null);
			}
		}

		return null;
	}

	/**
	 * Transmit an APDU to the card
	 *
	 * @param cmd
	 *            string containing the command
	 * @return the response
	 */
	private static CommandParserResult sendCmdApdu(Simulator sim, String cmd)
	{
		cmd = cmd.trim();

		Pattern cmdSendApduPattern = Pattern.compile("^send[aA]pdu ([0-9a-fA-F\\s]+)$");
		Matcher matcher = cmdSendApduPattern.matcher(cmd);
		if (!matcher.matches()) {
			throw new RuntimeException("invalid arguments to sendApdu");
		}
		String apdu = matcher.group(1);
		return exchangeApdu(sim, apdu);

	}

	/**
	 * Transmit the given APDU to the simulator where it will be processed
	 * and answered by a response. The response APDU is received from the
	 * simulator and returned to the caller as HexString.
	 *
	 * @param cmdApdu
	 *            HexString containing the CommandAPDU
	 * @return the response
	 */
	private static CommandParserResult exchangeApdu(Simulator sim, String cmdApdu)
	{
		cmdApdu = cmdApdu.replaceAll("\\s", ""); // remove any whitespace
		byte[] apduResponseRaw = sim.processCommand(HexString.toByteArray(cmdApdu));
		String respApdu = HexString.dump(apduResponseRaw);
		log("> " + cmdApdu, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.APDU_TAG_ID));
		log("< " + respApdu, LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.APDU_TAG_ID));
		return new CommandParserResult(true, respApdu, HexString.encode(apduResponseRaw));
	}


	/**
	 * This method parses the provided String object for commands and possible
	 * arguments. First the provided String is trimmed. If the String is empty,
	 * the returned array will be of length 0. If the String does not contain at
	 * least one space character ' ', the whole String will be returned as first
	 * and only element of an array of length 1. If the String does contain at
	 * least one space character ' ', the substring up to but not including the
	 * position of the first occurrence will be the first element of the
	 * returned array. The rest of the String will be trimmed and, if not of
	 * length 0, form the second array element.
	 *
	 * IMPL extend to parse for multiple arguments add recognition of "
	 * characters as indication of file names allowing white spaces in between.
	 *
	 * @param args
	 *            the argument String to be parsed
	 * @return the parsed arguments
	 */
	public static String[] parseCommand(String args)
	{
		String argsInput = args.trim();

		int index = argsInput.indexOf(" ");

		if (index >= 0) {
			String cmd = argsInput.substring(0, index);
			String params = argsInput.substring(index).trim();
			return new String[] { cmd, params };
		}
		else {
			if (argsInput.length() > 0) {
				return new String[] { argsInput };
			}
			else {
				return new String[0];
			}
		}
	}

	public static void executeUserCommands(String cmd)
	{
		String trimmedCmd = cmd.trim();
		String[] args = parseCommand(trimmedCmd);

		executeUserCommands(true, args);
	}

	public static void showExceptionToUser(Exception e)
	{
		log(CommandParser.class, "Exception: " + e.getMessage(), LogLevel.INFO);
		logException(e.getMessage(), e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.COMMAND_PROCESSOR_TAG_ID));
		BasicLogger.logException(CommandParser.class, e, LogLevel.ERROR);
	}

	/**
	 * Registers a listener told about every personalization a command loaded, with the file it came from.
	 * It is called on the thread that ran the command (for the remote control an HTTP thread), so a user
	 * interface has to hand it over to its own thread.
	 *
	 * @param listener receives the absolute path of the loaded file
	 */
	public static void addPersonalizationLoadedListener(Consumer<Path> listener) {
		if (listener != null && !personalizationLoadedListeners.contains(listener)) {
			personalizationLoadedListeners.add(listener);
		}
	}

	/** @param listener a listener registered with {@link #addPersonalizationLoadedListener}. It is told nothing more */
	public static void removePersonalizationLoadedListener(Consumer<Path> listener) {
		personalizationLoadedListeners.remove(listener);
	}

	/**
	 * Tells the listeners which file a command just loaded. A listener that fails is logged and does not keep the
	 * others from being told. The personalization is loaded either way.
	 *
	 * @param identifier what the command named: a path, or the id, file name or number of a shipped profile
	 */
	static void notifyPersonalizationLoaded(String identifier) {
		Path loaded = loadedProfilePath(identifier);
		if (loaded == null) {
			log(CommandParser.class, "Loaded personalization '" + identifier
					+ "' names no file, so it cannot be shown as the selected profile", LogLevel.DEBUG);
			return;
		}
		for (Consumer<Path> listener : personalizationLoadedListeners) {
			try {
				listener.accept(loaded);
			} catch (RuntimeException e) {
				logException("A listener failed on the loaded personalization '" + loaded + "'", e, LogLevel.WARN,
						new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			}
		}
	}

	/**
	 * @param identifier what a {@code loadperso} command named
	 * @return the file it loaded: the given path where it exists, else the shipped profile it names (by id,
	 *         file name or number); {@code null} where it names no file
	 */
	@SuppressWarnings("java:S1166") // a text that is no path may still name a shipped profile
	static Path loadedProfilePath(String identifier) {
		if (identifier == null || identifier.isBlank()) {
			return null;
		}
		try {
			Path path = Paths.get(identifier);
			if (Files.isRegularFile(path)) {
				return path.toAbsolutePath().normalize();
			}
		} catch (InvalidPathException e) {
			// not a path, but it may still name a shipped profile
		}
		return ProfileHelper.resolveShippedProfile(identifier);
	}

	private static PersoSim getPersoSim()
	{
		return de.persosim.simulator.Activator.getDefault().getSim();
	}
}
