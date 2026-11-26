package de.persosim.simulator.cardobjects;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;
import org.junit.function.ThrowingRunnable;

import de.persosim.simulator.exception.ISO7816Exception;
import de.persosim.simulator.platform.Iso7816;

/**
 * A wrapper without a wrapped file answers every access with "reference data not found".
 */
public class ElementaryFileReadWriteCounterWrapperTest {

	private final ElementaryFileReadWriteCounterWrapper wrapper = new ElementaryFileReadWriteCounterWrapper();

	private static void assertNotInitialized(ThrowingRunnable access) {
		ISO7816Exception e = assertThrows(ISO7816Exception.class, access);
		assertEquals(Iso7816.SW_6A88_REFERENCE_DATA_NOT_FOUND, e.getStatusWord());
	}

	@Test
	public void testContentAccessWithoutWrappedFile() {
		assertNotInitialized(wrapper::getContent);
		assertNotInitialized(() -> wrapper.update(0, new byte[1]));
		assertNotInitialized(() -> wrapper.setContent(new byte[1]));
		assertNotInitialized(() -> wrapper.replace(new byte[1]));
		assertNotInitialized(() -> wrapper.erase(0, 1));
		assertNotInitialized(wrapper::erase);
		assertNotInitialized(() -> wrapper.erase(0));
		assertNotInitialized(wrapper::delete);
	}

	@Test
	public void testConditionsWithoutWrappedFile() {
		assertNotInitialized(() -> wrapper.setReadingConditions(null));
		assertNotInitialized(() -> wrapper.setWritingConditions(null));
		assertNotInitialized(() -> wrapper.setErasingConditions(null));
		assertNotInitialized(() -> wrapper.setDeletionConditions(null));
		assertNotInitialized(() -> wrapper.setShortFileIdentifier(null));
		assertNotInitialized(() -> wrapper.setSecStatus(null));
		assertNotInitialized(() -> wrapper.updateLifeCycleState(null));
	}

	@Test
	public void testStructureWithoutWrappedFile() {
		assertNotInitialized(wrapper::getChildren);
		assertNotInitialized(() -> wrapper.addChild(null));
		assertNotInitialized(wrapper::getFileControlParameterDataObject);
		assertNotInitialized(wrapper::getFileManagementDataObject);
		assertNotInitialized(wrapper::getAllIdentifiers);
		assertNotInitialized(wrapper::findChildren);
	}
}
