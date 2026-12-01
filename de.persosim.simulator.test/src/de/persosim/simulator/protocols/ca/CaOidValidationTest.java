package de.persosim.simulator.protocols.ca;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import de.persosim.simulator.platform.PlatformUtil;

/**
 * The cryptographic mechanism reference (tag 80) of MSE:Set AT must identify a complete CA
 * protocol OID. Generic OIDs without symmetric cipher are rejected as wrong data
 * (TR-03110-3 B.14.1: 6A80, algorithm not supported).
 */
public class CaOidValidationTest extends CaKeySelectionTestBase {

	@Test
	public void keyAgreementOidWithoutCipherIsRejected() throws Exception {
		addCaKey(41);

		assertEquals(PlatformUtil.SW_4A80_WRONG_DATA, setAt(newCaProtocol(), "04 00 7F 00 07 02 02 03 02", "84 01 29"));
	}

	@Test
	public void caBaseOidIsRejected() throws Exception {
		addCaKey(41);

		assertEquals(PlatformUtil.SW_4A80_WRONG_DATA, setAt(newCaProtocol(), "04 00 7F 00 07 02 02 03", "84 01 29"));
	}

	@Test
	public void unknownCipherIsRejected() throws Exception {
		addCaKey(41, false, new de.persosim.simulator.cardobjects.OidIdentifier(Ca.id_CA_ECDH));

		assertEquals(PlatformUtil.SW_4A80_WRONG_DATA, setAt(newCaProtocol(), "04 00 7F 00 07 02 02 03 02 09", "84 01 29"));
	}

}
