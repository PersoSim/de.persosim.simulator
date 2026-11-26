package de.persosim.simulator.adapter.socket;


import java.io.IOException;
import java.net.BindException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.simulator.CommandParser;
import de.persosim.simulator.adapter.socket.protocol.SocketProtocol;
import de.persosim.simulator.log.PersoSimLogTags;

/**
 * This class provides the socket interface to PersoSim.
 *
 * It instantiates and manages the communication socket as well as PersoSim
 * kernel and mediates commands/responses between those two. It is also in
 * charge of simulating behavior "outside" the card, like power on/off or reset
 * of the card. Therefore it provides it's own APDU handler that handles some
 * special control APDUs
 *
 * @author amay
 *
 */
public class SocketAdapter implements Runnable
{
	private static final long STARTUP_TIMEOUT_MILLIS = 2500;

	private int port;
	private Thread simThread = null;
	private volatile boolean isRunning;
	private CountDownLatch startup;
	private ServerSocket serverSocket;
	private Socket clientSocket;
	private SocketProtocol protocol;

	/**
	 * Create new instance.
	 *
	 * @param simPort
	 *            port the server socket should listen on
	 */
	public SocketAdapter(int simPort, SocketProtocol protocol)
	{
		BasicLogger.log("Initialized Socket Adapter", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
		this.port = simPort;
		this.protocol = protocol;
	}

	/**
	 * Start execution of the simulation (within its own thread).
	 *
	 * If this simulation already owns a (running) Thread this method does
	 * nothing and returns false.
	 *
	 * If the newly created Thread does not start execution within a small
	 * timeout this method also returns false;
	 *
	 * @return true if a new simulation Thread was created and successfully started
	 */
	public synchronized boolean start()
	{
		// check for existing thread
		if (simThread != null) {
			// a previous Thread exists, this needs to be stopped before a new
			// one can be created
			return isRunning();
		}

		// start the simulator within a thread
		CountDownLatch started = new CountDownLatch(1);
		startup = started;
		simThread = new Thread(this);
		simThread.start();

		// wait until the just started Thread begins execution (or fails to)
		try {
			if (!started.await(STARTUP_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)) {
				BasicLogger.log("Socket adapter thread did not start within " + STARTUP_TIMEOUT_MILLIS + " ms", LogLevel.WARN, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
			}
		}
		catch (InterruptedException e) {
			BasicLogger.logException("Interrupted", e, LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
			Thread.currentThread().interrupt();
		}

		return isRunning();
	}

	public boolean isRunning()
	{
		return isRunning;
	}

	public boolean stop()
	{
		isRunning = false;

		// stop listening for new connections
		if (serverSocket != null) {
			BasicLogger.log("Stopping Socket Adapter server socket", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
			try {
				serverSocket.close();
			}
			catch (IOException e) {
				CommandParser.showExceptionToUser(e);
			}
		}

		// terminate existing client connection
		if (clientSocket != null) {
			try {
				clientSocket.close();
			}
			catch (IOException e) {
				CommandParser.showExceptionToUser(e);
			}
		}

		// wait for second thread
		if (simThread != null) {
			try {
				simThread.join();
				simThread = null;
			}
			catch (InterruptedException e) {
				CommandParser.showExceptionToUser(e);
				Thread.currentThread().interrupt();
			}
		}

		return !isRunning();
	}

	@Override
	public void run()
	{
		// open ServerSocket
		try {
			serverSocket = new ServerSocket(port);
		}
		catch (IOException e) {
			// Name the port and, for the usual cause, what occupies it. A bare stack trace on the console says nothing
			// about the problem. The adapter then does not run, but the application does.
			BasicLogger.logException(portUnavailableMessage(e), e, LogLevel.ERROR,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
			signalStartup();
			return; // without an open ServerSocket this method is done
		}

		// handle connections
		isRunning = true;
		signalStartup();
		while (isRunning) {
			handleConnection(serverSocket);
		}

		// close ServerSocket
		if (serverSocket != null) {
			try {
				serverSocket.close();
			}
			catch (IOException e) {
				CommandParser.showExceptionToUser(e);
			}
		}

	}

	/**
	 * Releases {@link #start()}, which waits for the simulation thread to either run or give up.
	 */
	private void signalStartup() {
		CountDownLatch started = startup;
		if (started != null) {
			started.countDown();
		}
	}

	/**
	 * @param cause why the server socket could not be opened
	 * @return the message describing the failure, naming the port and, for an occupied one, the usual cause in practice
	 *         (a second PersoSim instance holding it)
	 */
	private String portUnavailableMessage(IOException cause) {
		if (cause instanceof BindException) {
			return "Localhost port " + port + " is already in use, the socket interface is not available."
					+ " Another PersoSim instance (or another program) is holding that port -"
					+ " close it and start PersoSim again.";
		}
		return "Localhost socket interface on port " + port + " could not be opened.";
	}

	/**
	 * Handles a single connection from ServerSocket.
	 *
	 * @param server
	 */
	private void handleConnection(ServerSocket server)
	{
		if (server == null) {
			BasicLogger.log("No server socket available", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
			// nothing to do without ServerSocket
			return;
		}
		BasicLogger.log("Waiting for a connection to server socket with port: " + server.getLocalPort(), LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));

		clientSocket = null;
		try {
			clientSocket = server.accept();
			BasicLogger.log("Handling connection to server socket with port: " + server.getLocalPort(), LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));

			boolean isHandlingCommands = true;
			do {
				BasicLogger.log("Deferring handling of data to protocol", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
				isHandlingCommands &= protocol.handleConnectionExchange(clientSocket.getInputStream(), clientSocket.getOutputStream());
			} while (isRunning && isHandlingCommands);
		}
		catch (IOException e) {
			// show the exception only if the server is still running, otherwise it is expected behavior
			if (isRunning) {
				CommandParser.showExceptionToUser(e);
			}
		}
		finally {
			if (clientSocket != null) {
				try {
					clientSocket.close();
				}
				catch (IOException e) {
					CommandParser.showExceptionToUser(e);
				}
			}
		}
	}


	public ServerSocket getServerSocket() {
		return serverSocket;
	}
}
