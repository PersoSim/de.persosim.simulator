package de.persosim.simulator.perso;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.FileInputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.LinkedList;

import org.globaltester.base.utils.Utils;
import org.junit.Ignore;
import org.junit.Test;

import de.persosim.simulator.exception.AccessDeniedException;

/**
 * This test compares the {@link Personalization} under test with its artifact
 * included in some other place.
 * 
 * @author mboonk
 *
 */
public abstract class ArtifactPersonalizationTest extends PersonalizationTest {

	/**
	 * This test can be enabled to update artifacts when the underlying classes have been
	 * changed. Use this with caution and check the changes manually before committing.
	 * @throws Exception
	 */
	@Test
	@Ignore
	public void updateArtifact() throws Exception {
		String xmlFile = getXmlFilename();
		super.marshalFile(xmlFile);
		
		// compare the result with the previous personalization file
		File currentlyMarshalledFile = new File(xmlFile);
		File previousFile = new File(getArtifactXmlFilename());
		
		Files.delete(previousFile.toPath());
		Files.copy(currentlyMarshalledFile.toPath(), previousFile.toPath());

		assertArrayEquals(Files.readAllBytes(currentlyMarshalledFile.toPath()), Files.readAllBytes(previousFile.toPath()));
	}
	
	@Override
	protected void marshalFile(String xmlFile) throws Exception {
		super.marshalFile(xmlFile);

		int contextSize = 128;
		
		// compare the result with the previous personalization file
		File currentlyMarshalledFile = new File(xmlFile);
		File previousFile = new File(getArtifactXmlFilename());

		LinkedList<Byte> currentContext = new LinkedList<Byte>();
		LinkedList<Byte> previousContext = new LinkedList<Byte>();
		
		assertTrue("File for comparison does not exist: " + previousFile.getAbsolutePath(), previousFile.exists());
		long positionInFile = Utils.checkFilesForDifferences(new FileInputStream(previousFile), new FileInputStream(currentlyMarshalledFile), contextSize, previousContext, currentContext);

		assertEquals("Found difference at byte " + positionInFile + ", " + contextSize + " bytes context provided.", Utils.toString(previousContext), Utils.toString(currentContext));
	}

	/**
	 * @return the file name of the artifact to compare to
	 * @throws AccessDeniedException
	 */
	protected String getArtifactXmlFilename() throws AccessDeniedException {
		return Paths.get("../" + getArtifactFolder() + getArtifactName()).toAbsolutePath().normalize().toString();
	}

	/**
	 * The artifact of a profile is the file {@link ProfileId} names for it, the single place where profile class
	 * and file name are linked. A personalization the table does not know (one created by a test) falls back to its
	 * class name.
	 *
	 * @return the name of the artifact file
	 * @throws AccessDeniedException
	 */
	protected String getArtifactName() throws AccessDeniedException {
		Class<?> persoClass = getPerso().getClass();
		ProfileId profile = ProfileId.of(persoClass);
		return profile != null ? profile.fileName() : persoClass.getSimpleName() + ".perso";
	}

	/**
	 * @return The folder relative to the de.persosim.simulator.test folder
	 *         ending with a {@link File#separator}
	 */
	protected String getArtifactFolder() {
		return de.persosim.simulator.Activator.class.getPackage().getName() + File.separator + "personalization"
				+ File.separator + "profiles" + File.separator;
	}
}
