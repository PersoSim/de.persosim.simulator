package de.persosim.simulator.platform;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import de.persosim.simulator.cardobjects.DedicatedFileIdentifier;
import de.persosim.simulator.cardobjects.ElementaryFile;
import de.persosim.simulator.cardobjects.FileIdentifier;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.perso.DefaultPersoTestPki;
import de.persosim.simulator.perso.DefaultPersonalization;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.PersonalizationDataContainer;
import de.persosim.simulator.perso.ProfileNPA01;
import de.persosim.simulator.perso.ProfileEAT01;
import de.persosim.simulator.perso.ProfileEAT02;
import de.persosim.simulator.perso.ProfileEAT03;
import de.persosim.simulator.perso.ProfileEAT04;
import de.persosim.simulator.perso.ProfileEAT05;
import de.persosim.simulator.perso.export.OrderedFileList;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.tlv.TlvDataObject;
import de.persosim.simulator.tlv.TlvDataObjectFactory;
import de.persosim.simulator.utils.HexString;

/**
 * Tests the two data groups only a residence permit carries, DG19 "Nebenbestimmungen I" and DG20 "Nebenbestimmungen II"
 * (BSI TR-03127), and the three states a terminal has to handle: present with text, present but empty, and not present
 * at all.
 */
public class ResidencePermitDataGroupTest extends PersoSimTestCase {

	private static final String DG19_TEXT = "ERWERBSTAETIGKEIT GESTATTET";
	private static final String DG20_TEXT = "SIEHE ZUSATZBLATT";

	/** An eAT profile has both data groups, but an nPA profile has neither. */
	@Test
	public void testWhoCarriesThem() {
		Personalization eat = new ProfileEAT01();
		assertTrue("the eAT has no DG19", PersonalizationHelper.hasResidencePermitDataGroup(eat, 19));
		assertTrue("the eAT has no DG20", PersonalizationHelper.hasResidencePermitDataGroup(eat, 20));

		Personalization npa = new ProfileNPA01();
		assertFalse("the nPA carries DG19", PersonalizationHelper.hasResidencePermitDataGroup(npa, 19));
		assertFalse("the nPA carries DG20", PersonalizationHelper.hasResidencePermitDataGroup(npa, 20));
	}

	/**
	 * Neither does the generic base every other card is built on: {@link DefaultPersonalization} must not create the
	 * two data groups. Creating them with a fixed content gives a plain nPA-like card two data groups that do not
	 * belong to the document (and DG20 carried the text of DG19).
	 */
	@Test
	public void testTheGenericBaseCarriesNeither() {
		Personalization base = new DefaultPersoTestPki() {
		};

		assertFalse("the base carries DG19", PersonalizationHelper.hasResidencePermitDataGroup(base, 19));
		assertFalse("the base carries DG20", PersonalizationHelper.hasResidencePermitDataGroup(base, 20));
	}

	/**
	 * The default container carries no text for them either: an eAT profile sets its own, and a default would be what a
	 * profile silently falls back to when it does not.
	 */
	@Test
	public void testTheDefaultContainerCarriesNoText() {
		PersonalizationDataContainer container = PersonalizationDataContainer.getDefaultContainer();

		assertNull("the container carries a DG19 text", container.getDg19PlainData());
		assertNull("the container carries a DG20 text", container.getDg20PlainData());
	}

	/**
	 * Each eAT profile carries what its class says, and together the five produce all three states a terminal has to
	 * distinguish: present with a text, present but empty, and not present at all. The state depends on the container
	 * value alone: a text creates the file, an empty string creates it empty, and an unset value creates nothing.
	 */
	@Test
	public void testEachEatProfileCarriesItsOwnState() throws Exception {
		assertEquals("Lorem ipsum", textOf(new ProfileEAT01(), 19));
		assertEquals("dolor sit amet", textOf(new ProfileEAT01(), 20));
		assertEquals("Lorem ipsum", textOf(new ProfileEAT02(), 19));
		assertEquals("dolor sit amet", textOf(new ProfileEAT02(), 20));

		// AT03: both there, both empty.
		Personalization empty = new ProfileEAT03();
		assertTrue("AT03 has no DG19", PersonalizationHelper.hasResidencePermitDataGroup(empty, 19));
		assertTrue("AT03 has no DG20", PersonalizationHelper.hasResidencePermitDataGroup(empty, 20));
		assertEquals("", textOf(empty, 19));
		assertEquals("", textOf(empty, 20));

		// AT04: DG19 with a text, no DG20 at all.
		Personalization one = new ProfileEAT04();
		assertEquals("Lorem ipsum", textOf(one, 19));
		assertFalse("AT04 carries a DG20", PersonalizationHelper.hasResidencePermitDataGroup(one, 20));

		// AT05: neither of the two.
		Personalization none = new ProfileEAT05();
		assertFalse("AT05 carries a DG19", PersonalizationHelper.hasResidencePermitDataGroup(none, 19));
		assertFalse("AT05 carries a DG20", PersonalizationHelper.hasResidencePermitDataGroup(none, 20));
	}

	/** Writing the text of an existing data group. The content is the free-text structure of the profiles. */
	@Test
	public void testTextOfAnExistingDataGroup() throws Exception {
		Personalization eat = new ProfileEAT01();

		assertTrue(PersonalizationHelper.setResidencePermitDataGroup(eat, 19, DG19_TEXT));
		assertTrue(PersonalizationHelper.setResidencePermitDataGroup(eat, 20, DG20_TEXT));

		assertEquals(DG19_TEXT, textOf(eat, 19));
		assertEquals(DG20_TEXT, textOf(eat, 20));
	}

	/** A profile of another type gets the files created, which turns it into a residence permit. */
	@Test
	public void testCreatingThemOnAProfileThatHasNone() throws Exception {
		Personalization npa = new ProfileNPA01();

		assertTrue(PersonalizationHelper.setResidencePermitDataGroup(npa, 19, DG19_TEXT));
		assertTrue(PersonalizationHelper.setResidencePermitDataGroup(npa, 20, ""));

		assertTrue(PersonalizationHelper.hasResidencePermitDataGroup(npa, 19));
		assertEquals(DG19_TEXT, textOf(npa, 19));
		// Present but empty: a terminal reads content of length zero, not "file not found".
		assertTrue(PersonalizationHelper.hasResidencePermitDataGroup(npa, 20));
		assertEquals("", textOf(npa, 20));
	}

	/** Removing them again leaves no file behind, so a SELECT reports "not found" as before. */
	@Test
	public void testRemovingThem() {
		Personalization eat = new ProfileEAT01();

		assertTrue(PersonalizationHelper.removeResidencePermitDataGroup(eat, 19));
		assertTrue(PersonalizationHelper.removeResidencePermitDataGroup(eat, 20));

		assertFalse(PersonalizationHelper.hasResidencePermitDataGroup(eat, 19));
		assertFalse(PersonalizationHelper.hasResidencePermitDataGroup(eat, 20));
		assertNull(fileOf(eat, 19));
	}

	/** Removing a data group that is not there is not a failure: the caller wants it gone, and it is. */
	@Test
	public void testRemovingWhatIsNotThere() {
		Personalization npa = new ProfileNPA01();

		assertTrue(PersonalizationHelper.removeResidencePermitDataGroup(npa, 19));
		assertFalse(PersonalizationHelper.hasResidencePermitDataGroup(npa, 19));
	}

	/** Only those two data groups are accepted. Anything else is refused, not guessed. */
	@Test
	public void testOnlyDg19AndDg20() {
		assertTrue(PersonalizationHelper.isResidencePermitDataGroup(19));
		assertTrue(PersonalizationHelper.isResidencePermitDataGroup(20));
		assertFalse(PersonalizationHelper.isResidencePermitDataGroup(18));
		assertFalse(PersonalizationHelper.isResidencePermitDataGroup(21));

		Personalization eat = new ProfileEAT01();
		assertFalse(PersonalizationHelper.setResidencePermitDataGroup(eat, 21, "x"));
		assertFalse(PersonalizationHelper.removeResidencePermitDataGroup(eat, 18));
	}

	/** The content is the structure the profiles write: the application tag, a free-text choice, the text. */
	@Test
	public void testTheEncodedContent() {
		byte[] content = PersonalizationHelper.residencePermitContent(19, DG19_TEXT);

		String hex = HexString.encode(content);
		assertTrue("the application tag of DG19 is missing: " + hex, hex.startsWith("73"));
		assertTrue("the free-text choice is missing: " + hex, hex.contains("A1"));
		assertTrue("the text is missing: " + hex,
				hex.contains(HexString.encode(DG19_TEXT.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
	}

	/** @return the text the data group carries */
	private static String textOf(Personalization perso, int dgNumber) throws AccessDeniedException {
		ElementaryFile file = fileOf(perso, dgNumber);
		TlvDataObject content = TlvDataObjectFactory.createTLVDataObject(file.getContent());
		StringBuilder text = new StringBuilder();
		collect(content, text);
		return text.toString();
	}

	private static void collect(TlvDataObject object, StringBuilder text) {
		if (object instanceof de.persosim.simulator.tlv.ConstructedTlvDataObject constructed) {
			for (TlvDataObject child : constructed.getTlvDataObjectContainer()) {
				collect(child, text);
			}
		} else {
			text.append(new String(object.getValueField(), java.nio.charset.StandardCharsets.UTF_8));
		}
	}

	private static ElementaryFile fileOf(Personalization perso, int dgNumber) {
		String fid = dgNumber == 19 ? OrderedFileList.FID_DG19 : OrderedFileList.FID_DG20;
		return PersonalizationHelper.getElementaryFileFromPerso(perso,
				new FileIdentifier(HexString.toByteArray(fid)).getFileIdentifier(),
				new DedicatedFileIdentifier(HexString.toByteArray(DefaultPersonalization.AID_EID)));
	}
}
