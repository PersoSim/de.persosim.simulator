package de.persosim.simulator.protocols.ca3;

import static org.junit.Assert.assertEquals;

import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.platform.Iso7816;
import de.persosim.simulator.platform.PlatformUtil;
import de.persosim.simulator.protocols.ca.CaKeySelectionTestBase;

/**
 * Key selection in the first MSE:Set AT of Chip Authentication version 3 (TR-03110-3 B.2).
 * <p>
 * The private key reference is REQUIRED for CAv3. The CA OID in tag 80 must be supported by the
 * referenced key. Commands that do not address a CAv3 key are left to CAv2 (4xxx status words).
 */
public class Ca3KeySelectionTest extends CaKeySelectionTestBase {

	private Ca3Protocol protocol;

	@Before
	public void setUp() throws Exception {
		addCaKey(41);
		addPsaKey(42);
		protocol = new Ca3Protocol();
		protocol.setCardStateAccessor(cardState);
		protocol.init();
	}

	@Test
	public void explicitSelectionOfPsaKey() {
		assertEquals(Iso7816.SW_9000_NO_ERROR, setAt(protocol, OID_CA_ECDH_AES128, "84 01 2A"));
	}

	@Test
	public void missingKeyReferenceIsLeftToCaV2() {
		assertEquals(PlatformUtil.SW_4A80_WRONG_DATA, setAt(protocol, OID_CA_ECDH_AES128, null));
	}

	@Test
	public void referenceToCaV2KeyIsLeftToCaV2() {
		assertEquals(PlatformUtil.SW_4A88_REFERENCE_DATA_NOT_FOUND, setAt(protocol, OID_CA_ECDH_AES128, "84 01 29"));
	}

	@Test
	public void oidNotSupportedByKey() {
		assertEquals(PlatformUtil.SW_4985_CONDITIONS_OF_USE_NOT_SATISFIED, setAt(protocol, OID_CA_ECDH_AES256, "84 01 2A"));
	}

	@Test
	public void dhOidNotSupportedByKey() {
		assertEquals(PlatformUtil.SW_4985_CONDITIONS_OF_USE_NOT_SATISFIED, setAt(protocol, "04 00 7F 00 07 02 02 03 01 02", "84 01 2A"));
	}

	@Test
	public void keyAgreementOidWithoutCipherIsRejected() {
		assertEquals(PlatformUtil.SW_4A80_WRONG_DATA, setAt(protocol, "04 00 7F 00 07 02 02 03 02", "84 01 2A"));
	}

}
