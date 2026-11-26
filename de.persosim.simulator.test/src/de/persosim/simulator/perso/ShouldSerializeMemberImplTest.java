package de.persosim.simulator.perso;

import static org.globaltester.lib.xstream.ShouldSerializeMemberInstruction.DO_NOT_SERIALIZE;
import static org.globaltester.lib.xstream.ShouldSerializeMemberInstruction.NO_DECISION;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import de.persosim.simulator.protocols.ca.CaOid;

public class ShouldSerializeMemberImplTest {

	private final ShouldSerializeMemberImpl instruction = new ShouldSerializeMemberImpl();

	@Test
	public void testFieldsOfAbstractProfileAreNotSerialized() {
		assertEquals(DO_NOT_SERIALIZE, instruction.shouldSerializeMember(AbstractProfile.class, "persoDataContainer"));
	}

	@Test
	public void testFieldsOfProfilesExtendingAbstractProfileAreLeftOpen() {
		assertEquals(NO_DECISION, instruction.shouldSerializeMember(ProfileNPA01.class, "persoDataContainer"));
	}

	@Test
	public void testCryptoSupportCacheOfCaOidIsNotSerialized() {
		assertEquals(DO_NOT_SERIALIZE, instruction.shouldSerializeMember(CaOid.class, "cryptoSupportCache"));
	}

	@Test
	public void testOtherFieldsOfCaOidAreLeftOpen() {
		assertEquals(NO_DECISION, instruction.shouldSerializeMember(CaOid.class, "oidByteArray"));
	}

}
