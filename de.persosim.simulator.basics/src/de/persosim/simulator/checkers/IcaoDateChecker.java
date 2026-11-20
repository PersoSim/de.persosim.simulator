package de.persosim.simulator.checkers;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedList;


import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Accepts ICAO dates in the format {@code YYYYMMDD}. When {@code allowIncomplete} is set,
 * missing components may be filled with spaces.
 */
public class IcaoDateChecker implements ValueChecker {

	private LinkedList<DateFormat> allowedFormats;

	public IcaoDateChecker(boolean allowIncomplete) {
		allowedFormats = new LinkedList<DateFormat>();
		allowedFormats.add(new SimpleDateFormat("yyyyMMdd"));
		if (allowIncomplete) {
			allowedFormats.add(new SimpleDateFormat("    MMdd"));
			allowedFormats.add(new SimpleDateFormat("yyyy  dd"));
			allowedFormats.add(new SimpleDateFormat("yyyyMM  "));
			allowedFormats.add(new SimpleDateFormat("      dd"));
			allowedFormats.add(new SimpleDateFormat("    MM  "));
			allowedFormats.add(new SimpleDateFormat("yyyy    "));
		}
	}

	@Override
	@SuppressWarnings("java:S1166") // the next allowed format is tried
	public FieldCheckResult check(String value) {
		for (DateFormat format : allowedFormats) {
			try {
				Date date = format.parse(value);
				if (format.format(date).equals(value)) {
					return FieldCheckResult.OK;
				}
			} catch (Exception e) {
				// try the next allowed format
			}
		}

		return new FieldCheckResult(
				"Only valid dates in the format YYYYMMDD with missing fields filled with ' ' are allowed",
				State.WARNING);
	}

}
