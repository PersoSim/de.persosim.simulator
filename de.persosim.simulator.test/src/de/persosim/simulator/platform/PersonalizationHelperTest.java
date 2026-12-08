package de.persosim.simulator.platform;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.GregorianCalendar;

import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.cardobjects.AuthObjectIdentifier;
import de.persosim.simulator.cardobjects.CardObject;
import de.persosim.simulator.cardobjects.ChangeablePasswordAuthObject;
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
import de.persosim.simulator.protocols.Tr03110;
import de.persosim.simulator.protocols.auxVerification.AuxOid;
import de.persosim.simulator.protocols.ta.TerminalType;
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

	@Test
	public void testWithoutPersonalizationNothingIsFoundOrWritten() throws AccessDeniedException {
		assertNull(PersonalizationHelper.getMasterFile(null));
		assertNull(PersonalizationHelper.getElementaryFileFromPerso(null, 0x0110, null));
		assertFalse(PersonalizationHelper.updateDateAuxObject(null, AuxOid.id_DateOfExpiry, dateDataGroup(0x63, "20140131")));
		assertNull(PersonalizationHelper.getPasswordFromMasterFile(null, Tr03110.ID_PIN));
		assertFalse(PersonalizationHelper.setPasswordInMasterFile(null, Tr03110.ID_PIN, new byte[6]));
		assertFalse(PersonalizationHelper.setPasswordLengthInMasterFile(null, Tr03110.ID_PIN, 5, 6));
		assertNull(PersonalizationHelper.getRetryCounterFromMasterFile(null, Tr03110.ID_PIN));
		assertNull(PersonalizationHelper.getDefaultRetryCounterFromMasterFile(null, Tr03110.ID_PIN));
		assertFalse(PersonalizationHelper.setRetryCounterInMasterFile(null, Tr03110.ID_PIN, 1));
		assertFalse(PersonalizationHelper.setDefaultRetryCounterInMasterFile(null, Tr03110.ID_PIN, 1));
		assertNull(PersonalizationHelper.getTrustPoint(null, TerminalType.AT));
	}

	@Test
	public void testPasswordLength() {
		assertTrue(PersonalizationHelper.setPasswordLengthInMasterFile(perso, Tr03110.ID_PIN, 5, 6));
		ChangeablePasswordAuthObject pin = (ChangeablePasswordAuthObject) PersonalizationHelper.getMasterFile(perso)
				.findChildren(new AuthObjectIdentifier(Tr03110.ID_PIN)).iterator().next();
		assertEquals(5, pin.getMinLength());
		assertEquals(6, pin.getMaxLength());

		assertFalse(PersonalizationHelper.setPasswordLengthInMasterFile(perso, Tr03110.ID_MRZ, 5, 6));
	}

	@Test
	public void testPinRetryCounter() {
		assertEquals(Integer.valueOf(3), PersonalizationHelper.getDefaultRetryCounterFromMasterFile(perso, Tr03110.ID_PIN));

		assertTrue(PersonalizationHelper.setRetryCounterInMasterFile(perso, Tr03110.ID_PIN, 1));
		assertEquals(Integer.valueOf(1), PersonalizationHelper.getRetryCounterFromMasterFile(perso, Tr03110.ID_PIN));
		assertEquals(Integer.valueOf(3), PersonalizationHelper.getDefaultRetryCounterFromMasterFile(perso, Tr03110.ID_PIN));

		assertTrue(PersonalizationHelper.setDefaultRetryCounterInMasterFile(perso, Tr03110.ID_PIN, 2));
		assertEquals(Integer.valueOf(2), PersonalizationHelper.getRetryCounterFromMasterFile(perso, Tr03110.ID_PIN));
		assertEquals(Integer.valueOf(2), PersonalizationHelper.getDefaultRetryCounterFromMasterFile(perso, Tr03110.ID_PIN));
	}

	@Test
	public void testResetRetryCounter() {
		assertNull(PersonalizationHelper.getRetryCounterFromMasterFile(perso, Tr03110.ID_PUK));

		assertTrue(PersonalizationHelper.setRetryCounterInMasterFile(perso, Tr03110.ID_PUK, 10));
		assertEquals(Integer.valueOf(10), PersonalizationHelper.getRetryCounterFromMasterFile(perso, Tr03110.ID_PUK));

		assertTrue(PersonalizationHelper.setDefaultRetryCounterInMasterFile(perso, Tr03110.ID_CAN, 4));
		assertEquals(Integer.valueOf(4), PersonalizationHelper.getDefaultRetryCounterFromMasterFile(perso, Tr03110.ID_CAN));
	}

	@Test
	public void testRetryCounterOfOtherPasswordIsNotSupported() {
		assertNull(PersonalizationHelper.getRetryCounterFromMasterFile(perso, Tr03110.ID_MRZ));
		assertNull(PersonalizationHelper.getDefaultRetryCounterFromMasterFile(perso, Tr03110.ID_MRZ));
		assertFalse(PersonalizationHelper.setRetryCounterInMasterFile(perso, Tr03110.ID_MRZ, 1));
		assertFalse(PersonalizationHelper.setDefaultRetryCounterInMasterFile(perso, Tr03110.ID_MRZ, 1));
	}

	@Test
	public void testTrustPoints() throws IOException {
		byte[] cvca = Files.readAllBytes(Path.of("../de.persosim.simulator/personalization/gtCertificates/DETESTeID00005.cvcert"));
		assertEquals("[DE|TESTeID|00005]", PersonalizationHelper.getTrustPointHolderReference(perso, TerminalType.AT));
		assertNull(PersonalizationHelper.getTrustPointHolderReference(perso, TerminalType.ST));

		assertTrue(PersonalizationHelper.setTrustPointCertificate(perso, TerminalType.ST, cvca));
		assertEquals("[DE|TESTeID|00005]", PersonalizationHelper.getTrustPointHolderReference(perso, TerminalType.ST));
		assertTrue(PersonalizationHelper.setTrustPointCertificate(perso, TerminalType.AT, cvca));

		assertFalse(PersonalizationHelper.setTrustPointCertificate(perso, TerminalType.IS, new byte[] { 0x7F, 0x21, 0x00 }));
		assertNull(PersonalizationHelper.getTrustPoint(perso, TerminalType.IS));
		assertFalse(PersonalizationHelper.setTrustPointCertificate(null, TerminalType.IS, cvca));
	}

	@Test(expected = IllegalArgumentException.class)
	public void testResidencePermitContentOfOtherDataGroup() {
		PersonalizationHelper.residencePermitContent(18, "text");
	}

	@Test
	public void testResidencePermitContentWithoutText() {
		assertArrayEquals(HexString.toByteArray("7304A1020C00"), PersonalizationHelper.residencePermitContent(19, null));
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
