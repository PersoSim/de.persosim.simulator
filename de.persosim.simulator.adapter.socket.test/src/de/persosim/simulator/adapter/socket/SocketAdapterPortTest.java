package de.persosim.simulator.adapter.socket;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.adapter.socket.protocol.SocketProtocol;

/**
 * Tests what happens when the socket interface's port is already taken. This causes the {@code BindException} on the
 * console at application startup whenever a second PersoSim instance is started. The adapter must report it and stay
 * stopped without taking anything else down.
 */
public class SocketAdapterPortTest {

	/** Holds the port while the adapter tries to open it. */
	private ServerSocket occupier;
	private int port;

	@Before
	public void setUp() throws IOException {
		// A free port the OS hands out, so the test does not depend on 9876 being available.
		occupier = new ServerSocket();
		occupier.bind(new InetSocketAddress(0));
		port = occupier.getLocalPort();
	}

	@After
	public void tearDown() throws IOException {
		if (occupier != null && !occupier.isClosed()) {
			occupier.close();
		}
	}

	/** An occupied port leaves the adapter stopped, and {@code run()} returns without throwing. */
	@Test
	public void testAnOccupiedPortLeavesTheAdapterStopped() {
		SocketAdapter adapter = new SocketAdapter(port, protocolStub());

		adapter.run();

		assertFalse("the adapter reports itself as running", adapter.isRunning());
	}

	/** {@code start()} reports the failure as well, so a caller can react. */
	@Test
	public void testStartFailsOnAnOccupiedPort() {
		SocketAdapter adapter = new SocketAdapter(port, protocolStub());

		assertFalse("start claimed success", adapter.start());
		assertFalse(adapter.isRunning());
		adapter.stop();
	}

	/** With the port free again the adapter starts and can be stopped, so the occupied port was the cause. */
	@Test
	public void testTheSamePortWorksOnceItIsFree() throws IOException {
		occupier.close();
		SocketAdapter adapter = new SocketAdapter(port, protocolStub());

		assertTrue("the adapter did not start on the free port", adapter.start());

		assertTrue("the adapter could not be stopped", adapter.stop());
		assertFalse(adapter.isRunning());
	}

	/** @return a protocol that is never asked anything: no connection is made in these tests */
	private static SocketProtocol protocolStub() {
		return new SocketProtocol() {

			@Override
			public boolean handleConnectionExchange(java.io.InputStream in, java.io.OutputStream out) {
				return false;
			}
		};
	}
}
