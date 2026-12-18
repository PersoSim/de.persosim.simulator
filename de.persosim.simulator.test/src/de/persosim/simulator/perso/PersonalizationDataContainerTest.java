package de.persosim.simulator.perso;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import java.security.KeyPair;
import java.util.List;

import org.junit.Test;

public class PersonalizationDataContainerTest {

	/** Replacing an RI key pair swaps only the pair. Its id, its authorization and the other key stay. */
	@Test
	public void testReplaceRiKeyPairKeepsIdAndAuthorization() {
		PersonalizationDataContainer container = new PersonalizationDataContainer();
		KeyPair first = new KeyPair(null, null);
		KeyPair second = new KeyPair(null, null);
		KeyPair replacement = new KeyPair(null, null);
		container.addRiKeyPair(first, 1, false);
		container.addRiKeyPair(second, 2, true);

		container.replaceRiKeyPair(2, replacement);

		assertSame(first, container.getRiKeys().get(0));
		assertSame(replacement, container.getRiKeys().get(1));
		assertEquals(List.of(1, 2), container.getRiKeyIds());
		assertEquals(List.of(false, true), container.getRiKeyAuthorizedOnly());
	}

	@Test
	public void testReplaceRiKeyPairWithUnknownIdFails() {
		PersonalizationDataContainer container = new PersonalizationDataContainer();
		container.addRiKeyPair(new KeyPair(null, null), 1, false);

		KeyPair replacement = new KeyPair(null, null);
		assertThrows(IllegalArgumentException.class, () -> container.replaceRiKeyPair(3, replacement));
	}
}
