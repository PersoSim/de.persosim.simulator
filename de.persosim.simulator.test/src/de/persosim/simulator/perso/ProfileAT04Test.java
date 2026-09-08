package de.persosim.simulator.perso;

import org.junit.Before;

import de.persosim.simulator.exception.AccessDeniedException;

public class ProfileAT04Test extends ArtifactPersonalizationTest {

	Personalization perso;

	@Before
	public void setUp() {
		perso = null;
	}

	@Override
	public Personalization getPerso() throws AccessDeniedException {

		if (perso == null) {
			perso = new ProfileAT04();
		}

		return perso;
	}


	/**
	 * The shipped file is named after the document and its holder, not after the class. The class name is
	 * only the root element inside it. The test therefore names the file it is about.
	 */
	@Override
	protected String getArtifactName() {
		return "eAT_04_A-MACDIARMID.perso";
	}
}
