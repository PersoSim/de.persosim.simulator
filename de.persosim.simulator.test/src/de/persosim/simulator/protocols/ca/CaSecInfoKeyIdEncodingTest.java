package de.persosim.simulator.protocols.ca;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.junit.Test;

import de.persosim.simulator.protocols.SecInfoPublicity;
import de.persosim.simulator.protocols.ca3.Ca3Protocol;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;
import de.persosim.simulator.tlv.TlvConstants;
import de.persosim.simulator.tlv.TlvDataObject;
import de.persosim.simulator.utils.HexString;

/**
 * The keyId in ChipAuthenticationInfo, ChipAuthenticationDomainParameterInfo and
 * ChipAuthenticationPublicKeyInfo is an ASN.1 INTEGER and must be DER encoded
 * (two's complement, minimal length), see TR-03110-3 A.1.1.2.
 */
public class CaSecInfoKeyIdEncodingTest extends CaKeySelectionTestBase {

	private static String lastIntegerValue(TlvDataObject secInfo) {
		ConstructedTlvDataObject sequence = (ConstructedTlvDataObject) secInfo;
		TlvDataObject last = null;
		for (TlvDataObject element : sequence.getTlvDataObjectContainer().getTlvObjects()) {
			last = element;
		}
		assertEquals(TlvConstants.TAG_INTEGER, last.getTlvTag());
		return HexString.encode(last.getValueField());
	}

	private static void assertKeyIdEncoding(int keyId, String expectedValue) {
		ConstructedTlvDataObject algorithmIdentifier = new ConstructedTlvDataObject(TlvConstants.TAG_SEQUENCE);
		ConstructedTlvDataObject subjectPublicKeyInfo = new ConstructedTlvDataObject(TlvConstants.TAG_SEQUENCE);

		assertEquals("ChipAuthenticationInfo", expectedValue,
				lastIntegerValue(CaSecInfoHelper.constructChipAuthenticationInfoObject(Ca.id_CA_ECDH_AES_CBC_CMAC_128, (byte) 2, keyId)));
		assertEquals("ChipAuthenticationDomainParameterInfo", expectedValue,
				lastIntegerValue(CaSecInfoHelper.constructChipAuthenticationDomainParameterInfo(Ca.id_CA_ECDH.toByteArray(), algorithmIdentifier, keyId)));
		assertEquals("ChipAuthenticationPublicKeyInfo", expectedValue,
				lastIntegerValue(CaSecInfoHelper.constructChipAuthenticationPublicKeyInfo(subjectPublicKeyInfo, HexString.toByteArray("04007F0007020201 02"), keyId)));
	}

	@Test
	public void keyIdZero() {
		assertKeyIdEncoding(0, "00");
	}

	@Test
	public void keyIdLargestOneByte() {
		assertKeyIdEncoding(127, "7F");
	}

	@Test
	public void keyIdWithHighBitNeedsSignByte() {
		assertKeyIdEncoding(128, "0080");
	}

	@Test
	public void keyId255() {
		assertKeyIdEncoding(255, "00FF");
	}

	@Test
	public void keyIdTwoBytes() {
		assertKeyIdEncoding(256, "0100");
	}

	@Test
	public void caV2SecInfosWithKeyId128() throws Exception {
		addCaKey(128);

		Collection<? extends TlvDataObject> secInfos = newCaProtocol().getSecInfos(SecInfoPublicity.AUTHENTICATED, mf);

		assertKeyIdOfAllSecInfos(secInfos, "0080", 3);
	}

	@Test
	public void caV3SecInfosWithKeyId128() throws Exception {
		addPsaKey(128);
		Ca3Protocol protocol = new Ca3Protocol();
		protocol.setCardStateAccessor(cardState);

		Collection<? extends TlvDataObject> secInfos = protocol.getSecInfos(SecInfoPublicity.PUBLIC, mf);

		assertKeyIdOfAllSecInfos(secInfos, "0080", 2);
	}

	private static void assertKeyIdOfAllSecInfos(Collection<? extends TlvDataObject> secInfos, String expectedValue, int expectedCount) {
		List<String> keyIds = new ArrayList<>();
		for (TlvDataObject secInfo : secInfos) {
			keyIds.add(lastIntegerValue(secInfo));
		}
		assertEquals(expectedCount, keyIds.size());
		for (String keyId : keyIds) {
			assertEquals(expectedValue, keyId);
		}
	}

}
