package de.persosim.simulator.perso.mapper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.Test;

public class IcaoCountryListTest {

	private static final Path MAPPINGS = Path.of("../de.persosim.simulator/personalization/mappings");

	private static InputStream stream(String json) {
		return new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8));
	}

	@Test
	public void testCodesAreSortedAndNamed() throws IOException {
		IcaoCountryList list = new IcaoCountryList(stream("""
				{"countries": [
				  {"name": "France", "icaoCode": "fra "},
				  {"name": "Germany", "icaoCode": "D"},
				  {"name": "Duplicate", "icaoCode": "FRA"},
				  {"name": "No code", "icaoCode": null},
				  {"name": "Empty code", "icaoCode": " "},
				  {"name": "Missing code"},
				  {"icaoCode": "UNN"},
				  {"name": null, "icaoCode": "NUL"}
				]}"""));

		assertEquals(List.of("D", "FRA", "NUL", "UNN"), list.getIcaoCodes());
		assertEquals("France", list.getName("fra"));
		assertEquals("Germany", list.getName(" d "));
		assertEquals("", list.getName("UNN"));
		assertEquals("", list.getName("NUL"));
		assertNull(list.getName("ZZZ"));
		assertNull(list.getName(null));
	}

	@Test(expected = UnsupportedOperationException.class)
	public void testCodesCanNotBeChanged() throws IOException {
		new IcaoCountryList(null).getIcaoCodes().add("D");
	}

	@Test
	public void testMissingOrUnexpectedInputGivesAnEmptyList() throws IOException {
		assertTrue(new IcaoCountryList(null).getIcaoCodes().isEmpty());
		assertTrue(new IcaoCountryList(stream("{}")).getIcaoCodes().isEmpty());
		assertTrue(new IcaoCountryList(stream("{\"countries\": {}}")).getIcaoCodes().isEmpty());
	}

	@Test
	public void testShippedMapping() throws IOException {
		try (InputStream countries = Files.newInputStream(MAPPINGS.resolve("iso3166-1.json"))) {
			IcaoCountryList list = new IcaoCountryList(countries);
			assertEquals("Germany", list.getName("D"));
			assertTrue(list.getIcaoCodes().size() > 200);
		}
	}
}
