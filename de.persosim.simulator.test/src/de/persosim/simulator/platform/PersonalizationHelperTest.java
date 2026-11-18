package de.persosim.simulator.platform;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.GregorianCalendar;

import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.cardobjects.CardObject;
import de.persosim.simulator.cardobjects.DateAuxObject;
import de.persosim.simulator.cardobjects.DedicatedFile;
import de.persosim.simulator.cardobjects.DedicatedFileIdentifier;
import de.persosim.simulator.cardobjects.ElementaryFile;
import de.persosim.simulator.cardobjects.FileIdentifier;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.cardobjects.OidIdentifier;
import de.persosim.simulator.cardobjects.ShortFileIdentifier;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.perso.DefaultPersoTestPki;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.protocols.Oid;
import de.persosim.simulator.protocols.auxVerification.AuxOid;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.utils.HexString;

public class PersonalizationHelperTest extends PersoSimTestCase {

	Personalization perso;

	FileIdentifier fid1;
	ShortFileIdentifier sfid1;
	byte[] content1;
	FileIdentifier fid2;
	ShortFileIdentifier sfid2;
	byte[] content2;

	DedicatedFileIdentifier df;

	/**
	 * Create the test environment containing the elementary files and content.
	 *
	 * @throws AccessDeniedException
	 */
	@Before
	public void setUp() throws AccessDeniedException {

		perso = new DefaultPersoTestPki() {};

		MasterFile mf = PersonalizationHelper.getUniqueCompatibleLayer(perso.getLayerList(), CommandProcessor.class)
				.getObjectTree();

		fid1 = new FileIdentifier(0x0110);
		sfid1 = new ShortFileIdentifier(0x10);
		content1 = new byte[] { 1, 2, 3 };
		fid2 = new FileIdentifier(0x010F);
		sfid2 = new ShortFileIdentifier(0x0F);
		content2 = new byte[] { 4, 5, 6 };
		ElementaryFile file = new ElementaryFile(fid1, sfid1, content1);
		mf.addChild(file);

		ElementaryFile file2 = new ElementaryFile(fid2, sfid2, content2);
		df = new DedicatedFileIdentifier(HexString.toByteArray("A0 00 00 02 47 10 01"));
		Collection<CardObject> parentCandidates = mf.findChildren(df);
		((DedicatedFile)parentCandidates.iterator().next()).addChild(file2);
	}

	/**
	 * Test if getFileFromPerso returns the correct file content.
	 *
	 * @throws AccessDeniedException
	 */
	@Test
	public void testGetFileFromPerso() throws AccessDeniedException {
		byte[] foundFile = PersonalizationHelper.getElementaryFileContentFromPerso(perso, 272, null);
		assertArrayEquals("Content of found file does not match expected value", foundFile, content1);
	}

	/**
	 * Test if getFileFromPerso returns the correct file content from ePass application.
	 *
	 * @throws AccessDeniedException
	 */
	@Test
	public void testGetFileFromPersoFromEpass() throws AccessDeniedException {
		byte[] foundFile = PersonalizationHelper.getElementaryFileContentFromPerso(perso, 271, df);
		assertArrayEquals("Content of found file does not match expected value", foundFile, content2);
	}

	/**
	 * Use getFileFromPerso with file identifier not existing in given perso.
	 *
	 * @throws AccessDeniedException
	 */
	@Test
	public void testGetFileFromPersoWrongFid() throws AccessDeniedException {
		byte[] foundFile = PersonalizationHelper.getElementaryFileContentFromPerso(perso, 273, null);
		assertEquals(null, foundFile);
	}

	/**
	 * The date of expiry checked by auxiliary data verification follows a changed DG3.
	 *
	 * @throws AccessDeniedException
	 */
	@Test
	public void testUpdateDateAuxObjectFromDg3() throws AccessDeniedException {
		assertTrue(PersonalizationHelper.updateDateAuxObject(perso, AuxOid.id_DateOfExpiry, dateDataGroup(0x63, "20140131")));

		assertEquals(date(2014, Calendar.JANUARY, 31), dateAuxObject(AuxOid.id_DateOfExpiry).getDate());
	}

	/**
	 * The date of birth checked by age verification follows a changed DG8.
	 *
	 * @throws AccessDeniedException
	 */
	@Test
	public void testUpdateDateAuxObjectFromDg8() throws AccessDeniedException {
		assertTrue(PersonalizationHelper.updateDateAuxObject(perso, AuxOid.id_DateOfBirth, dateDataGroup(0x68, "19900215")));

		assertEquals(date(1990, Calendar.FEBRUARY, 15), dateAuxObject(AuxOid.id_DateOfBirth).getDate());
	}

	/**
	 * Only date objects are updated, the community ID is not a date.
	 *
	 * @throws AccessDeniedException
	 */
	@Test
	public void testUpdateDateAuxObjectIgnoresOtherObjects() throws AccessDeniedException {
		assertFalse(PersonalizationHelper.updateDateAuxObject(perso, AuxOid.id_CommunityID, dateDataGroup(0x63, "20140131")));
	}

	private static byte[] dateDataGroup(int tag, String date) {
		return HexString.toByteArray(String.format("%02X0A1208", tag) + HexString.encode(date.getBytes(StandardCharsets.US_ASCII)));
	}

	private DateAuxObject dateAuxObject(Oid oid) {
		MasterFile mf = PersonalizationHelper.getMasterFile(perso);
		return (DateAuxObject) mf.findChildren(new OidIdentifier(oid)).iterator().next();
	}

	private static Date date(int year, int month, int day) {
		return new GregorianCalendar(year, month, day).getTime();
	}

}
