package de.persosim.simulator.perso;

import org.junit.Before;

import de.persosim.simulator.exception.AccessDeniedException;

public class ProfileSpecial01Test extends ArtifactPersonalizationTest {

	Personalization perso;
	
	@Before
	public void setUp() throws Exception {
		perso = null;
	}

	@Override
	public Personalization getPerso() throws AccessDeniedException {
		
		if (perso == null) {
			perso = new ProfileSpecial01();
		}
			
		return perso;
	}


	/**
	 * The shipped file is named after the document and the profile's purpose, not after the class. The class name is
	 * only the root element inside it. The test therefore names the file it is about.
	 */
	@Override
	protected String getArtifactName() {
		return "SP_UNSUPPORTED_CHARACTERS.perso";
	}
}
