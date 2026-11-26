package de.persosim.simulator.crypto;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import org.junit.Test;

import de.persosim.simulator.utils.HexString;

public class KeyDerivationFunctionTest {
	@Test
	public void testDeriveEnc() {
		KeyDerivationFunction kdf = new KeyDerivationFunction(16);
		byte [] result = kdf.deriveENC(HexString.toByteArray("239AB9CB282DAF66231DC5A4DF6BFBAE"));
		assertArrayEquals(HexString.toByteArray("AB94FCEDF2664EDFB9B291F85D7F77F2"), result);
	}
	@Test
	public void testDeriveMac() {
		KeyDerivationFunction kdf = new KeyDerivationFunction(16);
		byte [] result = kdf.deriveMAC(HexString.toByteArray("239AB9CB282DAF66231DC5A4DF6BFBAE"));
		assertArrayEquals(HexString.toByteArray("7862D9ECE03C1BCD4D77089DCF131442"), result);
	}

	@Test
	public void testNegativeKeyLength() throws NoSuchAlgorithmException {
		MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
		assertThrows(IllegalArgumentException.class, () -> new KeyDerivationFunction(sha1, -1));
		KeyDerivationFunction kdf = new KeyDerivationFunction(sha1, 16);
		assertThrows(IllegalArgumentException.class, () -> kdf.setKeyLengthInBytes(-1));
		assertEquals(16, kdf.getKeyLengthInBytes());
	}
}
