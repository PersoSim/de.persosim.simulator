package de.persosim.simulator.documents;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.util.function.Function;

import org.junit.Test;

public class MrzTest {
	@Test
	public void testGetMrzLinesTd1() {
		String[] lines = { "I<UTOL898902C<3<<<<<<<<<<<<<<<", "6908061F9406236UTO<<<<<<<<<<<1",
				"ERIKSSON<<ANNA<MARIA<<<<<<<<<<" };
		assertMrzLines(lines, MrzTD1::new);
	}

	@Test
	public void testGetMrzLinesTd2() {
		String[] lines = { "I<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<", "L898902C<3UTO6908061F9406236<<<<<<<8" };
		assertMrzLines(lines, MrzTD2::new);
	}

	@Test
	public void testGetMrzLinesTd3() {
		String[] lines = { "P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<",
				"L898902C<3UTO6908061F9406236ZE184226B<<<<<14" };
		assertMrzLines(lines, MrzTD3::new);
	}

	private void assertMrzLines(String[] lines, Function<String, Mrz> constructor) {
		String expected = String.join("", lines);
		Mrz reference = constructor.apply(expected);
		for (String separator : new String[] { "", "\n", "\r", "\r\n" }) {
			Mrz mrz = constructor.apply(String.join(separator, lines) + separator);
			assertEquals(expected, mrz.getMRZ());
			assertEquals(expected, mrz.toString());
			assertEquals(reference.getDocumentNumber(), mrz.getDocumentNumber());
			assertArrayEquals(lines, mrz.getMrzLines());
		}
	}
}
