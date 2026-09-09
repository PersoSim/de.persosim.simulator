package de.persosim.simulator.perso;

import org.junit.Before;

import de.persosim.simulator.exception.AccessDeniedException;

public class ProfileEAT02Test extends ArtifactPersonalizationTest {

	Personalization perso;

	@Before
	public void setUp() {
		perso = null;
	}

	@Override
	public Personalization getPerso() throws AccessDeniedException {

		if (perso == null) {
			perso = new ProfileEAT02();
		}

		return perso;
	}
}
