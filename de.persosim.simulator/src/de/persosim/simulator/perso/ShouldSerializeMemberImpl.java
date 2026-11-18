package de.persosim.simulator.perso;

import org.globaltester.lib.xstream.ShouldSerializeMemberInstruction;

import de.persosim.simulator.protocols.ca.CaOid;

public class ShouldSerializeMemberImpl implements ShouldSerializeMemberInstruction {
	
	@Override
	@SuppressWarnings("rawtypes")
	public byte shouldSerializeMember(Class definedIn, String fieldName) {

		//suppress all fields defined in AbstractProfile
		if (definedIn == AbstractProfile.class) {
			return DO_NOT_SERIALIZE;
		}

		//suppress CryptoProviderCache
		if (definedIn == CaOid.class && fieldName.equals("cryptoSupportCache")) {
			return DO_NOT_SERIALIZE;
		}

		return NO_DECISION;
	}
	
}
