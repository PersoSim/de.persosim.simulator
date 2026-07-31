package de.persosim.simulator.checkers;


/**
 * Validates a value entered by the user, e.g. into an input field. GUI-free (it takes the plain {@link String}), so
 * headless bundles can use this package as well. The UI layer adds a thin adapter that reads the widget's text and
 * renders {@link FieldCheckResult} as a highlight.
 */
public interface ValueChecker {

	FieldCheckResult check(String value);

}
