package de.persosim.simulator.perso;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import de.persosim.simulator.perso.export.ProfileHelper;

/**
 * Files that cannot be written or read are logged, the callers keep running.
 */
public class PersonalizationFactoryErrorTest {

	@Rule
	public TemporaryFolder temporaryFolder = new TemporaryFolder();

	@Test
	public void testMarshalToDirectory() throws IOException {
		File directory = temporaryFolder.newFolder("target");

		PersonalizationFactory.marshal("text", directory.getAbsolutePath());

		assertTrue(directory.isDirectory());
	}

	@Test
	public void testMarshalToClosedWriter() throws IOException {
		File file = temporaryFolder.newFile("closed.xml");
		FileWriter writer = new FileWriter(file);
		writer.close();

		PersonalizationFactory.marshal("text", writer);

		assertTrue(file.length() == 0);
	}

	@Test
	public void testUnreadableOverlayProfile() throws IOException {
		File directory = temporaryFolder.newFolder("overlay");

		assertNull(ProfileHelper.getOverlayProfile(directory.getAbsolutePath()));
	}
}
