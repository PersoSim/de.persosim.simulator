package de.persosim.simulator.controller;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.LogListener;
import org.globaltester.logging.Message;

/**
 * Collects the controller's log output, its only output: {@link PersoSimController} has no return values and no
 * state a caller can read. Every decision it takes ends in a {@link BasicLogger} message. So a test observes the
 * log, as the user does.
 */
class LogCapture implements LogListener {

	private final List<String> lines = Collections.synchronizedList(new ArrayList<>());

	/** Registers a fresh capture with the {@link BasicLogger}. */
	static LogCapture install() {
		LogCapture capture = new LogCapture();
		BasicLogger.addLogListener(capture);
		return capture;
	}

	void uninstall() {
		BasicLogger.removeLogListener(this);
	}

	@Override
	public void log(Message message) {
		if (message != null && message.getMessageContent() != null) {
			lines.add(message.getMessageContent());
		}
	}

	/** Forgets everything logged so far, so one test method can look at several calls separately. */
	void clear() {
		lines.clear();
	}

	List<String> lines() {
		synchronized (lines) {
			return new ArrayList<>(lines);
		}
	}

	/** @return whether any logged line contains the given text */
	boolean logged(String text) {
		return lines().stream().anyMatch(line -> line.contains(text));
	}

	/** @return the logged lines containing the given text */
	List<String> linesWith(String text) {
		return lines().stream().filter(line -> line.contains(text)).toList();
	}

	/** @return everything logged, one line per entry, for a failure message that shows what happened */
	String all() {
		return String.join("\n  ", lines());
	}
}
