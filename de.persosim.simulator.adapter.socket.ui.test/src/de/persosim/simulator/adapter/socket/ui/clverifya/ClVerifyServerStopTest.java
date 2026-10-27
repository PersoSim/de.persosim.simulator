package de.persosim.simulator.adapter.socket.ui.clverifya;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import java.io.IOException;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import org.globaltester.clverify.ClVerifyConnector;
import org.globaltester.clverify.ResponseServer;
import org.globaltester.clverify.TraceServer;
import org.globaltester.clverify.preferences.PreferenceConstants;
import org.junit.Test;

/**
 * The two servers CL Verify A connects to give their port back when they are stopped, also when the stop comes
 * before the server thread has bound its socket, and the trace server reads every line it is sent. No display and
 * no CL Verify needed. The class skips itself where a port is taken (a running PersoSim with CL Verify A holds
 * them).
 */
public class ClVerifyServerStopTest {

	private static final long TIMEOUT_MS = 5000;

	/** The connector of the default configuration, not read from preferences, which a plain test run lacks. */
	private static ClVerifyConnector connectorWithDefaultPorts() {
		return new ClVerifyConnector(PreferenceConstants.CL_VERIFY_ADDRESS_DEFAULT,
				PreferenceConstants.CL_VERIFY_COMMAND_PORT_DEFAULT,
				PreferenceConstants.CL_VERIFY_RESPONSE_SERVER_PORT_DEFAULT);
	}

	/** Binds the port the way the technology check does and releases it at once. */
	private static boolean bindable(int port) {
		try (ServerSocket probe = new ServerSocket()) {
			probe.setReuseAddress(true);
			probe.bind(new InetSocketAddress(port));
			return true;
		} catch (BindException e) {
			return false;
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static boolean listening(int port) {
		try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
			return true;
		} catch (IOException e) {
			return false;
		}
	}

	private static boolean within(long millis, BooleanSupplier condition) throws InterruptedException {
		long end = System.currentTimeMillis() + millis;
		while (System.currentTimeMillis() < end) {
			if (condition.getAsBoolean()) {
				return true;
			}
			Thread.sleep(20);
		}
		return condition.getAsBoolean();
	}

	/**
	 * Connects as CL Verify does, retrying until the server listens. Waiting by binding the port instead
	 * would race with the server's own bind, and a plain connect would use up the one connection it accepts.
	 */
	private static Socket connectWithin(long millis, int port) throws InterruptedException {
		long end = System.currentTimeMillis() + millis;
		while (true) {
			try {
				return new Socket(InetAddress.getLoopbackAddress(), port);
			} catch (IOException e) {
				if (System.currentTimeMillis() > end) {
					throw new AssertionError("the server did not come up on port " + port, e);
				}
				Thread.sleep(20);
			}
		}
	}

	/** Runs the server's loop the way start() does, but on a thread the test can wait for. */
	private static Thread runInBackground(Runnable server) {
		Thread thread = new Thread(server, "server under test");
		thread.setDaemon(true);
		thread.start();
		return thread;
	}

	private static void assertAStopBeforeTheBindHoldsNothing(Runnable server, Runnable stop, int port)
			throws InterruptedException {
		assumeTrue("port " + port + " is taken, CL Verify A probably runs", bindable(port));

		stop.run();
		Thread thread = runInBackground(server);
		thread.join(TIMEOUT_MS);

		assertFalse("the stopped server went on waiting for a connection", thread.isAlive());
		assertTrue("the stopped server kept port " + port, bindable(port));
	}

	@Test
	public void testATraceServerStoppedBeforeItBindsHoldsNothing() throws InterruptedException {
		TraceServer server = new TraceServer();
		assertAStopBeforeTheBindHoldsNothing(server, server::stop, PreferenceConstants.CL_VERIFY_TRACE_SERVER_PORT);
	}

	@Test
	public void testAResponseServerStoppedBeforeItBindsHoldsNothing() throws InterruptedException {
		ClVerifyConnector connector = connectorWithDefaultPorts();
		ResponseServer server = new ResponseServer(connector);
		assertAStopBeforeTheBindHoldsNothing(server, server::stop, connector.getResponseServerPort());
	}

	/** The ordinary sequence: started, CL Verify connected, stopped. The port is free again. */
	@Test
	public void testATraceServerGivesItsPortBackWhenStopped() throws InterruptedException, IOException {
		int port = PreferenceConstants.CL_VERIFY_TRACE_SERVER_PORT;
		assumeTrue("port " + port + " is taken, CL Verify A probably runs", bindable(port));

		TraceServer server = new TraceServer();
		server.start();
		try (Socket peer = connectWithin(TIMEOUT_MS, port)) {
			server.stop();
			assertTrue("the stopped trace server kept its port", within(TIMEOUT_MS, () -> bindable(port)));
			assertFalse("nobody may listen on the port after the stop", listening(port));
		} finally {
			server.stop();
		}
	}

	@Test
	public void testAResponseServerGivesItsPortBackWhenStopped() throws InterruptedException, IOException {
		ClVerifyConnector connector = connectorWithDefaultPorts();
		int port = connector.getResponseServerPort();
		assumeTrue("port " + port + " is taken, CL Verify A probably runs", bindable(port));

		ResponseServer server = new ResponseServer(connector);
		server.start();
		try (Socket peer = connectWithin(TIMEOUT_MS, port)) {
			server.stop();
			assertTrue("the stopped response server kept its port", within(TIMEOUT_MS, () -> bindable(port)));
			assertFalse("nobody may listen on the port after the stop", listening(port));
		} finally {
			server.stop();
		}
	}

	/**
	 * CL Verify sends its trace lines as they come, several of them in one packet. Each of them has to be handled;
	 * a reader created per line would keep only the first one and drop what it had buffered beyond it.
	 */
	@Test
	public void testEveryTraceLineOfOnePacketArrives() throws InterruptedException, IOException {
		int port = PreferenceConstants.CL_VERIFY_TRACE_SERVER_PORT;
		assumeTrue("port " + port + " is taken, CL Verify A probably runs", bindable(port));

		List<String> received = new CopyOnWriteArrayList<>();
		TraceServer server = new TraceServer() {
			@Override
			protected void handleTrace(String line) {
				received.add(line);
			}
		};
		List<String> sent = Arrays.asList("first trace line", "second trace line", "third trace line");
		server.start();
		try (Socket peer = connectWithin(TIMEOUT_MS, port)) {
			peer.getOutputStream().write((String.join("\r\n", sent) + "\r\n").getBytes(StandardCharsets.US_ASCII));
			peer.getOutputStream().flush();
			within(TIMEOUT_MS, () -> received.size() >= sent.size());
			assertEquals("trace lines sent in one packet were lost", sent, received);
		} finally {
			server.stop();
		}
	}
}
