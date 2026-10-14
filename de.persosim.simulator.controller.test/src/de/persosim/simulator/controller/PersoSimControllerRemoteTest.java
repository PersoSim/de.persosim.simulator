package de.persosim.simulator.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.xml.ws.Endpoint;

import org.globaltester.cryptoprovider.Crypto;
import org.globaltester.cryptoprovider.bc.ProviderBc;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import de.persosim.simulator.perso.ProfileId;

/**
 * The controller together with a PersoSim: {@code loadperso}, {@code sendapdu} and {@code reset} over
 * the real transport: the controller's own generated SOAP client, HTTP on the real port, and a card
 * that answers the APDUs ({@link ControllerTestService}).
 * <p>
 * The endpoint is published where a running PersoSim publishes it:
 * {@code http://localhost:8890/persosim/PersoSimRemoteControl}. {@code SoapControlEndpointManager}
 * builds {@code http://<host>:<port>/persosim/<handler identifier>}, and the handler's identifier is
 * {@code PersoSimRemoteControl}.
 * <p>
 * The generated client fetches its WSDL from {@code …/persosim/PersoSimRemoteControlResult?wsdl}, a path
 * nothing is published under. This is not a defect: {@code com.sun.net.httpserver} picks the context with
 * the longest matching prefix, so the request lands on the endpoint above and gets its WSDL.
 * <p>
 * Each test gets a freshly published service with a fresh card, so no test depends on what another one
 * loaded. The class skips itself when port 8890 is taken (by a running PersoSim or a
 * second test run), since the test would then talk to that instance and not to its own.
 */
public class PersoSimControllerRemoteTest {

	private static final int SOAP_PORT = 8890;
	private static final String ENDPOINT = "http://localhost:" + SOAP_PORT + "/persosim/PersoSimRemoteControl";

	/** SELECT MF: an APDU every profile answers with 9000. */
	private static final String SELECT_MF = "00A4000C023F00";
	/** SELECT of a file no profile has, which the card answers with an error status word. */
	private static final String SELECT_MISSING_FILE = "00A4020C020815";
	private static final String SW_NO_ERROR = "9000";

	/** A shipped profile, relative to this fragment (the working directory of a test run). */
	private static final Path PROFILE = Path
			.of("../de.persosim.simulator/personalization/profiles/" + ProfileId.NPA_01.fileName());

	private Endpoint endpoint;
	private ControllerTestService service;
	private LogCapture log;

	@BeforeClass
	public static void checkTheEnvironment() {
		Assume.assumeFalse("port " + SOAP_PORT + " is taken, maybe by a running PersoSim",
				PersoSimControllerTest.somethingListensOnSoapPort());
		Assume.assumeTrue("the shipped profile is missing: " + PROFILE.toAbsolutePath(), Files.exists(PROFILE));

		// The card deserializes its key material, so the provider has to be there before the first load.
		Crypto.setCryptoProvider(ProviderBc.getInstance().getCryptoProviderObject());
	}

	@Before
	public void publishTheService() {
		service = new ControllerTestService(PROFILE.getParent());
		try {
			endpoint = Endpoint.publish(ENDPOINT, service);
		}
		catch (RuntimeException e) {
			// No JAX-WS runtime able to publish here: nothing to measure, and nothing broken either.
			Assume.assumeNoException("the SOAP endpoint could not be published", e);
		}
		assertTrue("the endpoint is not published", endpoint.isPublished());
		log = LogCapture.install();
	}

	@After
	public void stopTheService() {
		if (log != null) {
			log.uninstall();
		}
		if (endpoint != null) {
			endpoint.stop();
			endpoint = null;
		}
		if (service != null) {
			service.shutDown();
			service = null;
		}
	}

	/**
	 * {@code loadperso <path>} reaches the simulator: the service is given the path the controller was
	 * called with, the card is up afterwards, and the controller logs the service's answer.
	 */
	@Test
	public void testLoadPersoReachesTheSimulator() {
		String path = profilePath();

		assertTrue("a profile that loads must be reported as a success",
				new PersoSimController().doWork(new String[] { "loadperso", path }));

		assertEquals("the service was given another path than the controller was called with", path,
				service.lastLoadedPath());
		assertTrue("the card is not running after loading the profile", service.cardIsUp());
		assertTrue("the controller did not log the service's answer: " + log.all(),
				log.logged("Response: 'OK. Perso '" + path + "' loaded without overlay.'"));
	}

	/**
	 * A profile can be named the short way: by its id, by its file name or by its profile number. These are
	 * the forms the usage information advertises and {@code PersoSimRemoteControlImpl} resolves through
	 * {@link ProfileId}. The test drives them through the whole chain: controller, SOAP, resolution, card.
	 */
	@Test
	public void testAProfileCanBeNamedTheShortWay() {
		for (String identifier : List.of(ProfileId.NPA_01.id(), ProfileId.NPA_01.fileName(), "1")) {
			assertTrue("'" + identifier + "' was not loaded",
					new PersoSimController().doWork(new String[] { "loadperso", identifier }));

			assertEquals("the identifier did not reach the service unchanged", identifier,
					service.lastLoadedPath());
			assertTrue("no card after loading '" + identifier + "'", service.cardIsUp());
			assertTrue("the resolved file is not in the answer: " + log.all(),
					log.logged("Response: 'OK. Perso '" + profilePath() + "' loaded without overlay.'"));
			log.clear();
		}
	}

	/**
	 * A profile file that does not exist is reported by the service and passed on by the controller as a
	 * wrong argument, not as a failure: the exit code stays 0, so the launcher reports nothing.
	 */
	@Test
	public void testLoadingAMissingProfileIsReported() {
		String missing = PROFILE.toAbsolutePath().getParent().resolve("does-not-exist.perso").toString();

		assertTrue("a file that is not there is a wrong argument, not a failure",
				new PersoSimController().doWork(new String[] { "loadperso", missing }));

		assertTrue("the failure was not passed on: " + log.all(), log.logged("Response: 'NOT OK."));
		assertTrue("the reason was not passed on: " + log.all(), log.logged("File does not exist."));
		assertFalse("no card may be up after a failed load", service.cardIsUp());
	}

	/**
	 * A profile file that exists but cannot be loaded is a failure: the service's result code 1 reaches
	 * the caller over SOAP and makes the command fail, unlike a file that does not exist.
	 */
	@Test
	public void testAProfileThatCannotBeLoadedIsAFailure() throws Exception {
		Path broken = Files.createTempFile("broken-profile", ".perso");
		try {
			Files.writeString(broken, "this is no personalization");

			assertFalse("the service's result code 1 has to reach the caller",
					new PersoSimController().doWork(new String[] { "loadperso", broken.toString() }));

			assertTrue("the failure was not passed on: " + log.all(), log.logged("Response: 'NOT OK."));
			assertFalse("no card may be up after a failed load", service.cardIsUp());
		} finally {
			Files.deleteIfExists(broken);
		}
	}

	/** {@code sendapdu} is answered by the card, the same card a direct call sees. */
	@Test
	public void testAnApduIsAnsweredByTheCard() {
		loadTheProfile();

		assertTrue("an APDU the card answers is a success",
				new PersoSimController().doWork(new String[] { "sendapdu", SELECT_MF }));

		assertEquals("the service was given another APDU", SELECT_MF, service.lastApdu());
		assertTrue("SELECT MF was not answered with " + SW_NO_ERROR + ": " + log.all(),
				log.logged("Response: 'OK. SendApdu Result: '" + SW_NO_ERROR + "''"));
		assertEquals("the card answers a direct call differently than the one through SOAP", SW_NO_ERROR,
				service.processDirectly(SELECT_MF));
	}

	/**
	 * An APDU the card rejects comes back as the card's status word, not as a transport failure. The
	 * controller reports what the card said.
	 */
	@Test
	public void testAnApduTheCardRejectsIsAnsweredToo() {
		loadTheProfile();
		String expected = service.processDirectly(SELECT_MISSING_FILE);
		assertEquals("this APDU is meant to be rejected, and a status word is 2 bytes", 4, expected.length());
		assertNotEquals("this APDU is meant to be rejected", SW_NO_ERROR, expected);

		assertTrue("a status word other than 9000 is still the card's answer, not a failure of the call",
				new PersoSimController().doWork(new String[] { "sendapdu", SELECT_MISSING_FILE }));

		assertTrue("the card's answer " + expected + " did not reach the controller: " + log.all(),
				log.logged("Response: 'OK. SendApdu Result: '" + expected + "''"));
	}

	/** Something that is no APDU at all is answered as a failure instead of throwing. */
	@Test
	public void testSomethingThatIsNoApduIsAnsweredAsAFailure() {
		loadTheProfile();

		assertFalse("something that is no APDU must not be reported as a success",
				new PersoSimController().doWork(new String[] { "sendapdu", "no_apdu" }));

		assertTrue("the controller logged no answer at all: " + log.all(), log.logged("Response: "));
		assertTrue("the failure was not reported: " + log.all(), log.logged("NOT OK. SendApdu Result:"));
	}

	/** {@code reset} reaches the card and brings back its ATR. */
	@Test
	public void testResetAnswersWithTheAtr() {
		loadTheProfile();
		int before = service.resets();

		assertTrue("a reset the card answers is a success",
				new PersoSimController().doWork(new String[] { "reset" }));

		assertEquals("the service saw no reset", before + 1, service.resets());
		assertTrue("the ATR did not reach the controller: " + log.all(),
				log.logged("Response: 'OK. Card reset done (ATR: '"));
		assertTrue("the card answers no APDU after the reset",
				service.processDirectly(SELECT_MF).endsWith(SW_NO_ERROR));
	}

	/** Before a profile is loaded there is nothing to reset. This is answered, not reported as a failure. */
	@Test
	public void testResetWithoutACardIsAnAnswerAsWell() {
		assertFalse("this test needs a service without a card", service.cardIsUp());

		assertTrue("nothing to reset is an answer, not a failure",
				new PersoSimController().doWork(new String[] { "reset" }));

		assertEquals("the service saw no reset", 1, service.resets());
		assertTrue("the answer did not reach the controller: " + log.all(),
				log.logged("Response: 'OK. PersoSim is not running. Nothing to reset.'"));
	}

	/** An APDU without a card is answered as well. The controller has nothing to decide here. */
	@Test
	public void testAnApduWithoutACardIsAnsweredAsWell() {
		assertFalse("this test needs a service without a card", service.cardIsUp());

		assertFalse("without a card the call did not do what was asked",
				new PersoSimController().doWork(new String[] { "sendapdu", SELECT_MF }));

		assertTrue("the answer did not reach the controller: " + log.all(),
				log.logged("Response: 'NOT OK. SendApdu Result: 'no card''"));
	}

	/** Loads the profile through the controller, which is the way the other tests get a card. */
	private void loadTheProfile() {
		new PersoSimController().doWork(new String[] { "loadperso", profilePath() });
		assertTrue("the card is not up, so this test cannot measure anything", service.cardIsUp());
		log.clear();
	}

	private static String profilePath() {
		return PROFILE.toAbsolutePath().normalize().toString();
	}
}
