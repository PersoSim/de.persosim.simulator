package de.persosim.simulator.protocols.ca;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import de.persosim.simulator.platform.Iso7816;
import de.persosim.simulator.platform.PlatformUtil;

/**
 * Key selection in MSE:Set AT for Chip Authentication (TR-03110-3 B.14.1, ICAO 9303-11 6.2.4.2).
 * <p>
 * Tag 84 is only required if the CA private key is ambiguous. Keys of other protocols (RI, PSA)
 * must neither make the selection ambiguous nor collide with a CA key reference.
 */
public class CaKeySelectionTest extends CaKeySelectionTestBase {

	@Test
	public void implicitSelectionIgnoresRiKeys() throws Exception {
		addCaKey(41);
		addRiKey(1);
		addRiKey(2);

		assertEquals(Iso7816.SW_9000_NO_ERROR, setAt(newCaProtocol(), OID_CA_ECDH_AES128, null));
	}

	@Test
	public void implicitSelectionIgnoresPsaKeys() throws Exception {
		addCaKey(41);
		addPsaKey(42);

		assertEquals(Iso7816.SW_9000_NO_ERROR, setAt(newCaProtocol(), OID_CA_ECDH_AES128, null));
	}

	@Test
	public void implicitSelectionWithTwoCaKeysIsAmbiguous() throws Exception {
		addCaKey(41);
		addCaKey(45);

		assertEquals(PlatformUtil.SW_4A88_REFERENCE_DATA_NOT_FOUND, setAt(newCaProtocol(), OID_CA_ECDH_AES128, null));
	}

	@Test
	public void explicitSelectionOfCaKeyWithSameIdAsRiKey() throws Exception {
		addCaKey(1);
		addRiKey(1);

		assertEquals(Iso7816.SW_9000_NO_ERROR, setAt(newCaProtocol(), OID_CA_ECDH_AES128, "84 01 01"));
	}

	@Test
	public void explicitSelectionOfRiKeyIsRejected() throws Exception {
		addCaKey(41);
		addRiKey(1);

		assertEquals(PlatformUtil.SW_4A88_REFERENCE_DATA_NOT_FOUND, setAt(newCaProtocol(), OID_CA_ECDH_AES128, "84 01 01"));
	}

	@Test
	public void explicitSelectionOfPsaKeyIsRejected() throws Exception {
		addCaKey(41);
		addPsaKey(42);

		assertEquals(PlatformUtil.SW_4A88_REFERENCE_DATA_NOT_FOUND, setAt(newCaProtocol(), OID_CA_ECDH_AES128, "84 01 2A"));
	}

	@Test
	public void explicitSelectionOfSecondCaKey() throws Exception {
		addCaKey(41);
		addCaKey(45);

		assertEquals(Iso7816.SW_9000_NO_ERROR, setAt(newCaProtocol(), OID_CA_ECDH_AES128, "84 01 2D"));
	}

	@Test
	public void explicitSelectionWithOidNotSupportedByKey() throws Exception {
		addCaKey(41);

		assertEquals(PlatformUtil.SW_4985_CONDITIONS_OF_USE_NOT_SATISFIED, setAt(newCaProtocol(), OID_CA_ECDH_AES256, "84 01 29"));
	}

	@Test
	public void implicitSelectionWithOidNotSupportedByKey() throws Exception {
		addCaKey(41);

		assertEquals(PlatformUtil.SW_4985_CONDITIONS_OF_USE_NOT_SATISFIED, setAt(newCaProtocol(), OID_CA_ECDH_AES256, null));
	}

}
