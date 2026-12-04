package de.persosim.simulator.protocols.ca;

import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;

import org.junit.Before;

import de.persosim.simulator.apdu.CommandApduFactory;
import de.persosim.simulator.cardobjects.KeyIdentifier;
import de.persosim.simulator.cardobjects.KeyPairObject;
import de.persosim.simulator.cardobjects.OidIdentifier;
import de.persosim.simulator.crypto.DomainParameterSetEcdh;
import de.persosim.simulator.crypto.StandardizedDomainParameters;
import de.persosim.simulator.processing.ProcessingData;
import de.persosim.simulator.protocols.Protocol;
import de.persosim.simulator.protocols.ca3.KeyObjectIcc;
import de.persosim.simulator.protocols.ca3.Psa;
import de.persosim.simulator.protocols.pace.TestCardStateAccessor;
import de.persosim.simulator.protocols.pace.TestMasterFile;
import de.persosim.simulator.protocols.ri.Ri;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.utils.HexString;

/**
 * Common fixture for tests of the key selection in MSE:Set AT for Chip Authentication.
 */
public abstract class CaKeySelectionTestBase extends PersoSimTestCase {

	/** OID id-CA-ECDH-AES-CBC-CMAC-128 as used in tag 80 */
	protected static final String OID_CA_ECDH_AES128 = "04 00 7F 00 07 02 02 03 02 02";
	/** OID id-CA-ECDH-AES-CBC-CMAC-256 as used in tag 80 */
	protected static final String OID_CA_ECDH_AES256 = "04 00 7F 00 07 02 02 03 02 04";

	protected TestMasterFile mf;
	protected TestCardStateAccessor cardState;
	protected DomainParameterSetEcdh domainParameters13;
	protected KeyPair keyPair;

	@Before
	public void setUpKeySelectionFixture() {
		mf = new TestMasterFile();
		cardState = new TestCardStateAccessor(mf);
		domainParameters13 = (DomainParameterSetEcdh) StandardizedDomainParameters.getDomainParameterSetById(13);
		PublicKey publicKey = domainParameters13.reconstructPublicKey(HexString.toByteArray(
				"04A44EBE5451DF7AADB01E459B8C928A87746A57927C8C28A6775C97A7E1FE8D9A46FF4A1CC7E4D1389AEA19758E4F75C28C598FD734AEBEB135337CF95BE12E94"));
		PrivateKey privateKey = domainParameters13.reconstructPrivateKey(HexString.toByteArray(
				"7984674CF3B3A524BF929CE8A67FCF22173DA0BAD595EED6DEB72D22C542FA9D"));
		keyPair = new KeyPair(publicKey, privateKey);
	}

	protected KeyPairObject addCaKey(int keyId, boolean privilegedOnly, OidIdentifier... oids) throws Exception {
		KeyPairObject key = new KeyPairObject(keyPair, new KeyIdentifier(keyId), privilegedOnly);
		for (OidIdentifier oid : oids) {
			key.addOidIdentifier(oid);
		}
		mf.addChild(key);
		return key;
	}

	protected KeyPairObject addCaKey(int keyId) throws Exception {
		return addCaKey(keyId, false, Ca.OID_IDENTIFIER_id_CA_ECDH_AES_CBC_CMAC_128);
	}

	protected KeyPairObject addRiKey(int keyId) throws Exception {
		KeyPairObject key = new KeyPairObject(keyPair, new KeyIdentifier(keyId), false);
		key.addOidIdentifier(new OidIdentifier(Ri.id_RI_ECDH_SHA_256));
		mf.addChild(key);
		return key;
	}

	/** Adds a CAv3/PSA key, labelled with the PSA OID and id-CA-ECDH-AES-CBC-CMAC-128 like the default personalization. */
	protected KeyObjectIcc addPsaKey(int keyId) throws Exception {
		KeyObjectIcc key = new KeyObjectIcc(keyPair.getPrivate(), keyPair.getPrivate(), keyPair.getPublic(), keyPair.getPublic(),
				domainParameters13, new KeyIdentifier(keyId));
		key.addOidIdentifier(Psa.OID_IDENTIFIER_id_PSA_ECDH_ECSchnorr_SHA_256);
		key.addOidIdentifier(Ca.OID_IDENTIFIER_id_CA_ECDH_AES_CBC_CMAC_128);
		mf.addChild(key);
		return key;
	}

	/**
	 * Sends MSE:Set AT for internal authentication with the given data objects.
	 *
	 * @param protocol the protocol under test (card state already set)
	 * @param oid value of tag 80 as hex string
	 * @param keyRefTlv complete tag 84 data object as hex string or null to omit it
	 * @return the status word
	 */
	protected short setAt(Protocol protocol, String oid, String keyRefTlv) {
		byte[] oidBytes = HexString.toByteArray(oid);
		String data = "80" + HexString.hexifyByte(oidBytes.length) + HexString.encode(oidBytes) + (keyRefTlv == null ? "" : keyRefTlv.replace(" ", ""));
		byte[] dataBytes = HexString.toByteArray(data);
		String apdu = "002241A4" + HexString.hexifyByte(dataBytes.length) + data;
		ProcessingData processingData = new ProcessingData();
		processingData.updateCommandApdu(this, "MSE:Set AT", CommandApduFactory.createCommandApdu(HexString.toByteArray(apdu)));
		protocol.process(processingData);
		return processingData.getResponseApdu().getStatusWord();
	}

	protected CaProtocol newCaProtocol() {
		CaProtocol protocol = new CaProtocol();
		protocol.setCardStateAccessor(cardState);
		protocol.init();
		return protocol;
	}

}
