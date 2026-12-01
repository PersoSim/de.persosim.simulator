package de.persosim.simulator.protocols.ca;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;

import de.persosim.simulator.platform.Iso7816;
import de.persosim.simulator.platform.PlatformUtil;
import de.persosim.simulator.protocols.Oid;
import de.persosim.simulator.protocols.RoleOid;
import de.persosim.simulator.protocols.ta.Authorization;
import de.persosim.simulator.protocols.ta.TerminalAuthenticationMechanism;
import de.persosim.simulator.protocols.ta.TerminalType;
import de.persosim.simulator.secstatus.AuthorizationStore;
import de.persosim.simulator.secstatus.EffectiveAuthorizationMechanism;
import de.persosim.simulator.utils.BitField;

/**
 * Chip-individual CA keys are restricted to privileged terminals (TR-03110-2 2.1.4):
 * Inspection Systems and Authentication Terminals with the effective authorization
 * "Privileged Terminal" (TR-03110-4 C.4.2.2, bit 3). Signature Terminals are never privileged.
 */
public class CaPrivilegedKeyTest extends CaKeySelectionTestBase {

	private static final String KEY_REF_PRIVILEGED = "84 01 2D";
	private static final String KEY_REF_UNPRIVILEGED = "84 01 29";
	private static final int BIT_PRIVILEGED_TERMINAL = 3;

	@Before
	public void setUpKeys() throws Exception {
		addCaKey(41, false, Ca.OID_IDENTIFIER_id_CA_ECDH_AES_CBC_CMAC_128);
		addCaKey(45, true, Ca.OID_IDENTIFIER_id_CA_ECDH_AES_CBC_CMAC_128);
	}

	private void givenTerminal(TerminalType type, Oid role, BitField authorization) {
		cardState.putSecMechanism(TerminalAuthenticationMechanism.class,
				new TerminalAuthenticationMechanism(new byte[] {}, type, new ArrayList<>(), null, null, null, new ArrayList<>()));
		Map<Oid, Authorization> byRole = new HashMap<>();
		byRole.put(role, new Authorization(authorization));
		cardState.putSecMechanism(EffectiveAuthorizationMechanism.class, new EffectiveAuthorizationMechanism(new AuthorizationStore(byRole)));
	}

	@Test
	public void privilegedKeyWithoutTerminalAuthentication() {
		assertEquals(PlatformUtil.SW_4982_SECURITY_STATUS_NOT_SATISFIED, setAt(newCaProtocol(), OID_CA_ECDH_AES128, KEY_REF_PRIVILEGED));
	}

	@Test
	public void privilegedKeyForInspectionSystem() {
		givenTerminal(TerminalType.IS, RoleOid.id_IS, new BitField(6));

		assertEquals(Iso7816.SW_9000_NO_ERROR, setAt(newCaProtocol(), OID_CA_ECDH_AES128, KEY_REF_PRIVILEGED));
	}

	@Test
	public void privilegedKeyForPrivilegedAuthenticationTerminal() {
		givenTerminal(TerminalType.AT, RoleOid.id_AT, new BitField(38).flipBit(BIT_PRIVILEGED_TERMINAL));

		assertEquals(Iso7816.SW_9000_NO_ERROR, setAt(newCaProtocol(), OID_CA_ECDH_AES128, KEY_REF_PRIVILEGED));
	}

	@Test
	public void privilegedKeyForUnprivilegedAuthenticationTerminal() {
		givenTerminal(TerminalType.AT, RoleOid.id_AT, new BitField(38).flipBit(2));

		assertEquals(PlatformUtil.SW_4982_SECURITY_STATUS_NOT_SATISFIED, setAt(newCaProtocol(), OID_CA_ECDH_AES128, KEY_REF_PRIVILEGED));
	}

	@Test
	public void privilegedKeyForSignatureTerminal() {
		givenTerminal(TerminalType.ST, RoleOid.id_ST, new BitField(6).flipBit(0).flipBit(1));

		assertEquals(PlatformUtil.SW_4982_SECURITY_STATUS_NOT_SATISFIED, setAt(newCaProtocol(), OID_CA_ECDH_AES128, KEY_REF_PRIVILEGED));
	}

	@Test
	public void unprivilegedKeyWithoutTerminalAuthentication() {
		assertEquals(Iso7816.SW_9000_NO_ERROR, setAt(newCaProtocol(), OID_CA_ECDH_AES128, KEY_REF_UNPRIVILEGED));
	}

	@Test
	public void unprivilegedKeyForUnprivilegedAuthenticationTerminal() {
		givenTerminal(TerminalType.AT, RoleOid.id_AT, new BitField(38));

		assertEquals(Iso7816.SW_9000_NO_ERROR, setAt(newCaProtocol(), OID_CA_ECDH_AES128, KEY_REF_UNPRIVILEGED));
	}

}
