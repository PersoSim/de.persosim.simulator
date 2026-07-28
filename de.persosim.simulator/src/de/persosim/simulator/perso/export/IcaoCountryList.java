package de.persosim.simulator.perso.export;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The country codes of {@code personalization/mappings/iso3166-1.json}, keyed by their ICAO Doc 9303
 * code ({@code icaoCode}, i.e. the ISO 3166-1 alpha-3 code with the documented exception
 * {@code DEU -> "D"}). Used to offer suggestions for the ICAO-coded eID data groups (e.g. Nationality
 * [DG10]) together with the country name as description.
 */
public class IcaoCountryList {

	/** ICAO codes in ascending order. */
	private final List<String> icaoCodes = new ArrayList<>();
	/** ICAO code to country name. */
	private final Map<String, String> nameByIcaoCode = new HashMap<>();

	/**
	 * Builds the list from the {@code iso3166-1.json} resource.
	 *
	 * @param iso3166Json content of {@code iso3166-1.json}, may be {@code null} (list stays empty)
	 * @throws IOException if the stream cannot be parsed as JSON
	 */
	public IcaoCountryList(InputStream iso3166Json) throws IOException {
		if (iso3166Json == null) {
			return;
		}
		JsonNode countries = new ObjectMapper().readTree(iso3166Json).get("countries");
		if (countries == null || !countries.isArray()) {
			return;
		}
		for (JsonNode country : countries) {
			JsonNode codeNode = country.get("icaoCode");
			JsonNode nameNode = country.get("name");
			if (codeNode == null || codeNode.isNull()) {
				continue;
			}
			String code = codeNode.asText().trim().toUpperCase();
			if (code.isEmpty() || nameByIcaoCode.containsKey(code)) {
				continue;
			}
			nameByIcaoCode.put(code, nameNode == null || nameNode.isNull() ? "" : nameNode.asText());
			icaoCodes.add(code);
		}
		Collections.sort(icaoCodes);
	}

	/** @return all known ICAO codes, ascending (unmodifiable). */
	public List<String> getIcaoCodes() {
		return Collections.unmodifiableList(icaoCodes);
	}

	/**
	 * @param icaoCode the ICAO code (case-insensitive)
	 * @return the country name, or {@code null} if the code is unknown
	 */
	public String getName(String icaoCode) {
		return icaoCode == null ? null : nameByIcaoCode.get(icaoCode.trim().toUpperCase());
	}
}
