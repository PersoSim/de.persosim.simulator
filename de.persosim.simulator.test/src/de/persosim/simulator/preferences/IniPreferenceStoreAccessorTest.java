package de.persosim.simulator.preferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class IniPreferenceStoreAccessorTest {

	@Rule
	public TemporaryFolder temporaryFolder = new TemporaryFolder();

	@Test
	public void testStoreAndLoad() throws IOException {
		Path file = temporaryFolder.getRoot().toPath().resolve("persosim.ini");
		new IniPreferenceStoreAccessor(file).set("key", "value");

		assertEquals("value", new IniPreferenceStoreAccessor(file).get("key"));
	}

	/** A file that cannot be read or written is logged, the values stay in memory. */
	@Test
	public void testUnusableFile() throws IOException {
		Path directory = temporaryFolder.newFolder("not a file").toPath();
		IniPreferenceStoreAccessor accessor = new IniPreferenceStoreAccessor(directory);
		assertNull(accessor.get("key"));

		accessor.set("key", "value");

		assertEquals("value", accessor.get("key"));
		assertEquals(true, Files.isDirectory(directory));
	}
}
