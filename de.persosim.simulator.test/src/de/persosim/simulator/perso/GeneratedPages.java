package de.persosim.simulator.perso;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.regex.Pattern;

/**
 * Rules a generated page must follow to be shown with its stylesheet where it is published. Jenkins serves archived
 * artifacts under the Content Security Policy
 * {@code sandbox; default-src 'none'; img-src 'self'; style-src 'self';}: a stylesheet is applied only when it is a
 * file of the same origin, while an inline {@code <style>} block, every {@code style} attribute and every
 * stylesheet or font from another host are dropped, and the page shows up unstyled. A page that links its
 * stylesheet as a file next to it looks the same there and when opened locally.
 */
final class GeneratedPages {

	private static final Pattern STYLE_ATTRIBUTE = Pattern.compile("<[^>]*\\sstyle\\s*=", Pattern.CASE_INSENSITIVE);
	/** A resource the page loads from another host: a stylesheet or font link, an image, a script. */
	private static final Pattern FOREIGN_RESOURCE = Pattern.compile(
			"<link[^>]*\\shref\\s*=\\s*\"(?:https?:)?//|\\ssrc\\s*=\\s*\"(?:https?:)?//", Pattern.CASE_INSENSITIVE);

	private GeneratedPages() {
	}

	/**
	 * Asserts that a page survives the policy above.
	 *
	 * @param page           the page as written
	 * @param stylesheetFile the stylesheet the page has to link, written next to it
	 */
	static void assertServableUnderContentSecurityPolicy(String page, String stylesheetFile) {
		assertTrue("the page does not link its stylesheet " + stylesheetFile,
				page.contains("<link rel=\"stylesheet\" href=\"" + stylesheetFile + "\">"));
		assertFalse("the page carries an inline <style> block, which the policy drops",
				page.toLowerCase().contains("<style"));
		assertFalse("the page carries a style attribute, which the policy drops",
				STYLE_ATTRIBUTE.matcher(page).find());
		assertFalse("the page loads something from another host, which the policy drops",
				FOREIGN_RESOURCE.matcher(page).find());
	}
}
