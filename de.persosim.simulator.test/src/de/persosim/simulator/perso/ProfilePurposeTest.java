package de.persosim.simulator.perso;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.Map;

import org.junit.Test;

import de.persosim.simulator.perso.export.ProfileHelper;

/**
 * What every shipped profile is for: the text the application shows as a tooltip and the
 * generated profile overview prints under the profile's name. Display-free: it is a table, not a widget.
 */
public class ProfilePurposeTest {

	/** Every profile the application offers says what it is for. */
	@Test
	public void testEveryOfferedProfileHasAPurpose() {
		for (ProfileId profile : ProfileId.values()) {
			if (!ProfileHelper.isProfileShown(profile.fileName())) {
				continue; // the reference card is offered nowhere, so it needs no explanation either
			}
			String purpose = ProfilePurpose.of(profile);
			assertNotNull(profile.id() + " has no purpose text", purpose);
			assertFalse(profile.id() + " has an empty purpose text", purpose.isBlank());
		}
	}

	/** The file name is the key, and every key really names a shipped profile. */
	@Test
	public void testEveryKeyNamesAShippedProfile() {
		for (String fileName : ProfilePurpose.all().keySet()) {
			assertNotNull(fileName + " is no shipped profile", ProfileId.of(fileName));
		}
	}

	/**
	 * The texts are plain: a tooltip shows no markup, and the document escapes what it prints, so an
	 * {@code &mdash;} or an {@code <em>} left in a text would appear literally in both places.
	 */
	@Test
	public void testTheTextsArePlain() {
		for (Map.Entry<String, String> entry : ProfilePurpose.all().entrySet()) {
			String text = entry.getValue();
			assertFalse(entry.getKey() + " carries markup: " + text, text.contains("<") || text.contains(">"));
			assertFalse(entry.getKey() + " carries an HTML entity: " + text, text.matches(".*&[#a-zA-Z0-9]+;.*"));
		}
	}

	/** A profile this build does not know has no purpose, and asking for it is no error. */
	@Test
	public void testAnUnknownProfile() {
		assertNotNull(ProfilePurpose.of("nPA_01_E-MUSTERMANN.perso"));
		assertTrue(ProfilePurpose.of("something-else.perso") == null);
		assertTrue(ProfilePurpose.of((String) null) == null);
		assertTrue(ProfilePurpose.of((ProfileId) null) == null);
	}
}
