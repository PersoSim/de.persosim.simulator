package de.persosim.simulator.protocols.ca;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import de.persosim.simulator.platform.Iso7816;
import de.persosim.simulator.platform.PlatformUtil;

/**
 * Encoding of the private key reference (tag 84) in MSE:Set AT for Chip Authentication.
 * <p>
 * The value is the keyId of the SecurityInfos as unsigned integer. Malformed values must be
 * rejected as wrong data (TR-03110-3 B.14.1: 6A80) instead of causing an implementation error
 * or matching any key.
 */
public class CaKeyReferenceEncodingTest extends CaKeySelectionTestBase {

	@Test
	public void emptyKeyReferenceIsRejected() throws Exception {
		addCaKey(41);

		assertEquals(PlatformUtil.SW_4A80_WRONG_DATA, setAt(newCaProtocol(), OID_CA_ECDH_AES128, "84 00"));
	}

	@Test
	public void keyReferenceLongerThanFourBytesIsRejected() throws Exception {
		addCaKey(41);

		assertEquals(PlatformUtil.SW_4A80_WRONG_DATA, setAt(newCaProtocol(), OID_CA_ECDH_AES128, "84 05 00 00 00 00 29"));
	}

	@Test
	public void keyReferenceOutOfIntRangeDoesNotSelectAnyKey() throws Exception {
		addCaKey(41);

		assertEquals(PlatformUtil.SW_4A80_WRONG_DATA, setAt(newCaProtocol(), OID_CA_ECDH_AES128, "84 04 80 00 00 00"));
	}

	@Test
	public void keyReferenceZero() throws Exception {
		addCaKey(0);

		assertEquals(Iso7816.SW_9000_NO_ERROR, setAt(newCaProtocol(), OID_CA_ECDH_AES128, "84 01 00"));
	}

	@Test
	public void keyReferenceWithLeadingZero() throws Exception {
		addCaKey(41);

		assertEquals(Iso7816.SW_9000_NO_ERROR, setAt(newCaProtocol(), OID_CA_ECDH_AES128, "84 02 00 29"));
	}

	@Test
	public void keyReferenceWithHighBitSet() throws Exception {
		addCaKey(0x80);

		assertEquals(Iso7816.SW_9000_NO_ERROR, setAt(newCaProtocol(), OID_CA_ECDH_AES128, "84 01 80"));
	}

	@Test
	public void keyReferenceWithHighBitSetAndSignByte() throws Exception {
		addCaKey(0x80);

		assertEquals(Iso7816.SW_9000_NO_ERROR, setAt(newCaProtocol(), OID_CA_ECDH_AES128, "84 02 00 80"));
	}

	@Test
	public void keyReferenceWithTwoBytes() throws Exception {
		addCaKey(0x100);

		assertEquals(Iso7816.SW_9000_NO_ERROR, setAt(newCaProtocol(), OID_CA_ECDH_AES128, "84 02 01 00"));
	}

}
