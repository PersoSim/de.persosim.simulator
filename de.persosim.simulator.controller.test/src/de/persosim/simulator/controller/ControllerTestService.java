package de.persosim.simulator.controller;

import java.nio.file.Files;
import java.nio.file.Path;

import javax.jws.WebService;

import de.persosim.simulator.CommandParser;
import de.persosim.simulator.PersoSim;
import de.persosim.simulator.control.soap.service.PersoSimRemoteControl;
import de.persosim.simulator.control.soap.service.PersoSimRemoteControlResult;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.utils.HexString;

/**
 * The other end of the controller's SOAP calls: the published contract {@link PersoSimRemoteControl}, answered by a
 * real {@link PersoSim}.
 * <p>
 * It is the counterpart of {@code PersoSimRemoteControlImpl}, which cannot be used here because it reaches for the
 * simulator through the OSGi activator ({@code Activator.getDefault().getSim()}) and for the Eclipse preference
 * store. Neither exists in a plain test run. For the controller nothing changes: the same endpoint, the same
 * interface, the same kind of result message, and a card that answers the APDUs.
 * <p>
 * The class is declared with {@code endpointInterface}, so the WSDL the client fetches is generated from the
 * interface the client was generated from, and server and client cannot drift apart. Repeating the annotations is
 * not enough: the interface also carries {@code getAdapter} and {@code getIdentifier}, and a WSDL missing those two
 * operations makes the generated client die inside JAX-WS with a {@code NullPointerException} on a binding it
 * cannot find.
 */
@WebService(serviceName = "PersoSimRemoteControlService", portName = "PersoSimRemoteControlPort",
		targetNamespace = "http://service.soap.control.simulator.persosim.de/",
		endpointInterface = "de.persosim.simulator.control.soap.service.PersoSimRemoteControl")
public class ControllerTestService implements PersoSimRemoteControl {

	/** The card. One instance, as a running PersoSim has one. */
	private final PersoSim persoSim = new PersoSim();

	/**
	 * Where the shipped profiles are, for the same resolution the real service does. The configured root is static,
	 * shared state that a test must not set, so it is handed over here.
	 */
	private final Path profilesRoot;

	/**
	 * @param profilesRoot the directory holding the {@code .perso} files, for resolving a name that is
	 *                     no path
	 */
	public ControllerTestService(Path profilesRoot)
	{
		this.profilesRoot = profilesRoot;
	}

	/** The arguments of the controller's last call, so a test can see both ends of the call. */
	private volatile String lastLoadedPath;
	private volatile String lastApdu;
	private volatile int resets;

	@Override
	public PersoSimRemoteControlResult loadPerso(String filePath)
	{
		lastLoadedPath = filePath;
		if (filePath == null || filePath.isBlank()) {
			return result(1, "NOT OK. No perso file given.");
		}
		// The same first step the real service takes: a name that is no path may mean one of the shipped
		// profiles, and it is resolved before the file is looked for. Without this the id, the file name
		// and the profile number would arrive here and be reported as missing, which would make the
		// documented short forms of loadperso useless.
		Path shippedProfile = ProfileHelper.resolveShippedProfile(filePath, profilesRoot);
		if (shippedProfile != null) {
			filePath = shippedProfile.toString();
		}
		Path path = Path.of(filePath);
		if (!Files.exists(path) || Files.isDirectory(path)) {
			// The code the real service answers with for a file that is not there (RESULT_NO_SUCH_FILE).
			return result(PersoSimController.RESULT_NO_SUCH_FILE,
					"NOT OK. Perso '" + filePath + "' could not be loaded. File does not exist.");
		}
		try {
			Personalization perso = CommandParser.getPerso(path.toAbsolutePath().toString(), false);
			if (!persoSim.loadPersonalization(perso)) {
				return result(1, "NOT OK. Perso '" + filePath + "' could not be loaded.");
			}
			persoSim.cardPowerUp();
			return result(0, "OK. Perso '" + filePath + "' loaded without overlay.");
		}
		catch (RuntimeException e) {
			return result(1, "NOT OK. Perso '" + filePath + "' could not be loaded. " + e.getMessage());
		}
	}

	@Override
	public PersoSimRemoteControlResult sendApdu(String apduAsHexString)
	{
		lastApdu = apduAsHexString;
		if (!persoSim.isRunning()) {
			return result(1, "NOT OK. SendApdu Result: 'no card'");
		}
		byte[] response;
		try {
			response = persoSim.processCommand(HexString.toByteArray(apduAsHexString));
		}
		catch (RuntimeException e) {
			return result(1, "NOT OK. SendApdu Result: '" + e.getMessage() + "'");
		}
		String hex = HexString.encode(response);
		PersoSimRemoteControlResult result = result(0, "OK. SendApdu Result: '" + hex + "'");
		result.setResultAsHex(hex);
		return result;
	}

	@Override
	public PersoSimRemoteControlResult reset()
	{
		resets++;
		if (!persoSim.isRunning()) {
			return result(0, "OK. PersoSim is not running. Nothing to reset.");
		}
		String atr = HexString.encode(persoSim.cardReset());
		PersoSimRemoteControlResult result = result(0, "OK. Card reset done (ATR: '" + atr + "').");
		result.setResultAsHex(atr);
		return result;
	}

	@Override
	public String getIdentifier()
	{
		return "PersoSimRemoteControl";
	}

	@Override
	public Object getAdapter(String clazz)
	{
		return null;
	}

	// ------------------------------------------------------- what a test wants to know

	String lastLoadedPath()
	{
		return lastLoadedPath;
	}

	String lastApdu()
	{
		return lastApdu;
	}

	int resets()
	{
		return resets;
	}

	boolean cardIsUp()
	{
		return persoSim.isRunning();
	}

	/** Answers an APDU without SOAP, as the reference for the card's actual answer. */
	String processDirectly(String apduAsHexString)
	{
		return HexString.encode(persoSim.processCommand(HexString.toByteArray(apduAsHexString)));
	}

	void shutDown()
	{
		persoSim.stopSimulator();
	}

	private static PersoSimRemoteControlResult result(int code, String message)
	{
		PersoSimRemoteControlResult result = new PersoSimRemoteControlResult();
		result.setResultCode(code);
		result.setResultMessage(message);
		return result;
	}
}
