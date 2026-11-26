package de.persosim.simulator.protocols.pace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.security.InvalidParameterException;

import org.junit.Test;

import de.persosim.simulator.protocols.Oid;
import de.persosim.simulator.protocols.ca.Ca;

public class PaceOidTest {

	/**
	 * Negative test: That null is returned for an Oid that is not an PaceOid
	 */
	@Test
	public void testGetStringRepresentation_nonPaceOid() {
		assertNull (PaceOid.id_PACE_ECDH_GM_AES_CBC_CMAC_128.getStringRepresentation(Ca.id_CA_DH_AES_CBC_CMAC_128.toByteArray()));
	}

	@Test
	public void testGenericMappingWithEcdh() {
		PaceOid oid = new PaceOid(Pace.id_PACE_ECDH_GM_AES_CBC_CMAC_128.toByteArray());
		assertEquals("ECDH", oid.getKeyAgreementName());
		assertEquals("GM", oid.getMappingName());
		assertTrue(oid.getMapping() instanceof GenericMappingEcdh);
	}

	/** Only ECDH with Generic Mapping is supported. */
	@Test
	public void testOtherMapping() {
		byte[] encoded = Pace.id_PACE_ECDH_GM_AES_CBC_CMAC_128.toByteArray();
		encoded[encoded.length - 2] = 0x01;
		PaceOid oid = new PaceOid(encoded);
		assertThrows(InvalidParameterException.class, oid::getKeyAgreementName);
		assertThrows(InvalidParameterException.class, oid::getMappingName);
		assertThrows(InvalidParameterException.class, oid::getMapping);
	}

	@Test
	public void testAesCiphers() {
		Oid[] oids = { Pace.id_PACE_ECDH_GM_AES_CBC_CMAC_128, Pace.id_PACE_ECDH_GM_AES_CBC_CMAC_192,
				Pace.id_PACE_ECDH_GM_AES_CBC_CMAC_256 };
		int[] keyLengths = { 16, 24, 32 };
		for (int i = 0; i < oids.length; i++) {
			PaceOid oid = new PaceOid(oids[i].toByteArray());
			assertEquals("AES/CBC/NoPadding", oid.getSymmetricCipherAlgorithmNameModePadding());
			assertEquals("aescmac", oid.getMacName());
			assertEquals(keyLengths[i], oid.getSymmetricCipherKeyLengthInBytes());
		}
	}

	@Test
	public void testUnknownCipher() {
		byte[] encoded = Pace.id_PACE_ECDH_GM_AES_CBC_CMAC_128.toByteArray();
		encoded[encoded.length - 1] = 0x01;
		PaceOid oid = new PaceOid(encoded);
		assertThrows(InvalidParameterException.class, oid::getSymmetricCipherAlgorithmNameModePadding);
		assertThrows(InvalidParameterException.class, oid::getSymmetricCipherKeyLengthInBytes);
		assertThrows(InvalidParameterException.class, oid::getMacName);
	}

}
