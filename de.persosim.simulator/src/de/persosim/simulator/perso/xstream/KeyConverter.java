package de.persosim.simulator.perso.xstream;

import static org.globaltester.logging.BasicLogger.log;

import java.security.Key;
import java.security.KeyFactory;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;

import org.globaltester.cryptoprovider.Crypto;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import com.thoughtworks.xstream.XStreamException;
import com.thoughtworks.xstream.converters.Converter;
import com.thoughtworks.xstream.converters.MarshallingContext;
import com.thoughtworks.xstream.converters.UnmarshallingContext;
import com.thoughtworks.xstream.io.HierarchicalStreamReader;
import com.thoughtworks.xstream.io.HierarchicalStreamWriter;

import de.persosim.simulator.crypto.certificates.CvKey;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.utils.HexString;

/**
 * This class is a converter which is responsible for for serializing/deserializing all kind of key objects.
 *
 * @author jgoeke
 *
 */
public class KeyConverter implements Converter
{
	String keyType = "";
	String algorithmValue = "";
	String byteValue = "";


	@Override
	public boolean canConvert(@SuppressWarnings("rawtypes") Class type)
	{
		if (CvKey.class.isAssignableFrom(type)) {
			return false;
		}

		return (Key.class.isAssignableFrom(type));
	}

	@Override
	public void marshal(Object value, HierarchicalStreamWriter writer, MarshallingContext context)
	{
		Key key = (Key) value;

		writer.startNode("algorithm");
		writer.setValue(key.getAlgorithm());
		writer.endNode();
		writer.startNode("value");
		writer.setValue(HexString.encode(key.getEncoded()));
		writer.endNode();
	}

	public void getValuesFromXML(HierarchicalStreamReader reader, UnmarshallingContext context)
	{
		while (reader.hasMoreChildren()) {
			keyType = reader.getNodeName().toLowerCase();
			reader.moveDown();
			String nodeName = reader.getNodeName();
			switch (nodeName) {
				case "algorithm":
					algorithmValue = reader.getValue().replace("\n", "").replace(" ", "");
					break;
				case "value":
					byteValue = reader.getValue().replace("\n", "").replace(" ", "");
					break;
				default:
					// ignore tag?
					break;
			}

			if (reader.hasMoreChildren()) {
				getValuesFromXML(reader, context);
			}
			reader.moveUp();
		}
	}

	@Override
	public Object unmarshal(HierarchicalStreamReader reader, UnmarshallingContext context)
	{

		PrivateKey sk = null;
		PublicKey pk = null;

		getValuesFromXML(reader, context);

		if (byteValue == null || algorithmValue == null || algorithmValue.equals("") || byteValue.equals("")) {
			log("can not create " + keyType + " object, unmarshal failed", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
			throw new XStreamException("can not create " + keyType + " object, unmarshal failed!");
		}

		PKCS8EncodedKeySpec keySpecPriv = new PKCS8EncodedKeySpec(HexString.toByteArray(byteValue));
		X509EncodedKeySpec keySpecPub = new X509EncodedKeySpec(HexString.toByteArray(byteValue));

		try {
			pk = KeyFactory.getInstance(algorithmValue, Crypto.getCryptoProvider()).generatePublic(keySpecPub);
		}
		catch (InvalidKeySpecException | NoSuchAlgorithmException e1) {
			log("this is not a valid public key", LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));

			try {
				sk = KeyFactory.getInstance(algorithmValue, Crypto.getCryptoProvider()).generatePrivate(keySpecPriv);
			}
			catch (InvalidKeySpecException | NoSuchAlgorithmException e2) {
				log("this is also not a valid private key", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
				e2.addSuppressed(e1);
				throw new XStreamException("Neither a valid public nor private key could be extracted", e2);
			}
		}

		if (pk != null) {
			return pk;
		}
		else {
			return sk;
		}
	}
}
