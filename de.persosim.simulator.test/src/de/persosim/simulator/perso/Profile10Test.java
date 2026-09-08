package de.persosim.simulator.perso;

import org.junit.Before;

import de.persosim.simulator.exception.AccessDeniedException;

public class Profile10Test extends ArtifactPersonalizationTest {

	Personalization perso;

	@Before
	public void setUp() {
		perso = null;
	}

	@Override
	public Personalization getPerso() throws AccessDeniedException {

		if (perso == null) {
			perso = new Profile10();
		}

		return perso;
	}


	/**
	 * The shipped file is named after the document and what the profile is for, not after the class. The
	 * class name is only the root element inside it. The test therefore names the file it is about.
	 */
	@Override
	protected String getArtifactName() {
		return "nPA_10_LONG-FIELDS.perso";
	}
}
