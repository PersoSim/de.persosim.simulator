package de.persosim.simulator.perso.mapper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Before;
import org.junit.Test;

public class CommunityIdMapperTest {

	private static final Path MAPPINGS = Path.of("../de.persosim.simulator/personalization/mappings");

	private static final String COUNTRIES = """
			{"countries": [
			  {"name": "Germany", "icaoCode": "D", "dg18CountryCode": "0276"},
			  {"name": "France", "icaoCode": "fra", "dg18CountryCode": "0250"},
			  {"name": "Too long", "icaoCode": "XXL", "dg18CountryCode": "0123456789012345"},
			  {"name": "No code", "icaoCode": null, "dg18CountryCode": "0999"},
			  {"name": "No number", "icaoCode": "NON"}
			]}""";

	private static final String ZIPS = """
			[
			  {"plz": "74921", "ags": "08226106"},
			  {"plz": "74921", "ags": "09999999"},
			  {"plz": " 10115 ", "ags": " 11000000 "},
			  {"plz": "12345", "ags": "123"},
			  {"plz": "54321", "ags": "1234567A"},
			  {"plz": "99999"}
			]""";

	private CommunityIdMapper mapper;

	@Before
	public void setUp() throws IOException {
		mapper = new CommunityIdMapper(stream(COUNTRIES), stream(ZIPS));
	}

	private static InputStream stream(String json) {
		return new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8));
	}

	@Test
	public void testGermanZipGivesTheCommunity() {
		assertEquals("02760802260106", mapper.computeDg18Value("D", "74921"));
	}

	@Test
	public void testFirstEntryOfAZipWins() {
		assertEquals("02760802260106", mapper.computeDg18Value(" d ", " 74921 "));
	}

	@Test
	public void testZipAndAgsAreTrimmed() {
		assertEquals("02761100000000", mapper.computeDg18Value("D", "10115"));
	}

	@Test
	public void testGermanyWithoutUsableZipGivesTheCountryOnly() {
		assertEquals("02760000000000", mapper.computeDg18Value("D", null));
		assertEquals("02760000000000", mapper.computeDg18Value("D", " "));
		assertEquals("02760000000000", mapper.computeDg18Value("D", "00000"));
		assertEquals("02760000000000", mapper.computeDg18Value("D", "12345"));
		assertEquals("02760000000000", mapper.computeDg18Value("D", "54321"));
		assertEquals("02760000000000", mapper.computeDg18Value("D", "99999"));
	}

	@Test
	public void testOtherCountryIgnoresTheZip() {
		assertEquals("02500000000000", mapper.computeDg18Value("FRA", "74921"));
	}

	@Test
	public void testLongCountryCodeIsTruncated() {
		assertEquals("01234567890123", mapper.computeDg18Value("XXL", null));
	}

	@Test
	public void testUnknownOrMissingCountryGivesNull() {
		assertNull(mapper.computeDg18Value(null, "74921"));
		assertNull(mapper.computeDg18Value(" ", "74921"));
		assertNull(mapper.computeDg18Value("NON", null));
		assertNull(mapper.computeDg18Value("ZZZ", null));
	}

	@Test
	public void testWithoutMappingsNothingIsKnown() throws IOException {
		CommunityIdMapper empty = new CommunityIdMapper(null, null);
		assertNull(empty.computeDg18Value("D", "74921"));
	}

	@Test
	public void testUnexpectedJsonStructureIsIgnored() throws IOException {
		CommunityIdMapper other = new CommunityIdMapper(stream("{\"countries\": {}}"), stream("{}"));
		assertNull(other.computeDg18Value("D", "74921"));
		other = new CommunityIdMapper(stream("{}"), null);
		assertNull(other.computeDg18Value("D", "74921"));
	}

	@Test
	public void testShippedMappings() throws IOException {
		try (InputStream countries = Files.newInputStream(MAPPINGS.resolve("iso3166-1.json"));
				InputStream zips = Files.newInputStream(MAPPINGS.resolve("plz_ort_ags_mapping.json"))) {
			CommunityIdMapper shipped = new CommunityIdMapper(countries, zips);
			assertEquals("02760802260106", shipped.computeDg18Value("D", "74921"));
			assertEquals("02500000000000", shipped.computeDg18Value("FRA", null));
		}
	}
}
