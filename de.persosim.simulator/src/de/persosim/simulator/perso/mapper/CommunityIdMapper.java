package de.persosim.simulator.perso.mapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Derives the DG18 (Wohnort-ID / CommunityID) value from a DG17 address, using the mapping resources
 * {@code personalization/mappings/iso3166-1.json} and {@code personalization/mappings/plz_ort_ags_mapping.json}.
 * <p>
 * The coding follows BSI TR-03127, DG18: a sequence of 14 decimal digits (BCD, i.e. the digit string
 * is already the OCTET-STRING hex content):
 * <ol>
 * <li>country code = ISO 3166-1 numeric with a leading "0" (e.g. {@code 0276} for Germany), taken from
 * the country whose ICAO Doc 9303 code matches the DG17 country;</li>
 * <li>for Germany ({@code icaoCode == "D"}) with a known ZIP, the remaining ten digits come from the
 * amtlicher Gemeindeschlüssel (AGS) of that ZIP: Bundesland (2), Regierungsbezirk (1, leading "0"),
 * Kreis (2), Gemeinde (3, leading "0");</li>
 * <li>otherwise the country code is padded with "0" up to 14 digits.</li>
 * </ol>
 */
public class CommunityIdMapper {

	/** ICAO Doc 9303 country code (upper-case) to 4-digit DG18 country code (e.g. "D" to "0276"). */
	private final Map<String, String> icaoToDg18Prefix = new HashMap<>();
	/** German ZIP (PLZ) to 8-digit AGS (first match wins). */
	private final Map<String, String> plzToAgs = new HashMap<>();

	private static final int DG18_DIGITS = 14;

	/**
	 * Builds the mapper from the two mapping JSON resources. Either stream may be {@code null} (the
	 * corresponding lookups then simply yield no result).
	 *
	 * @param iso3166Json      content of {@code iso3166-1.json}
	 * @param plzOrtAgsJson    content of {@code plz_ort_ags_mapping.json}
	 * @throws IOException if a stream cannot be parsed as JSON
	 */
	public CommunityIdMapper(InputStream iso3166Json, InputStream plzOrtAgsJson) throws IOException {
		ObjectMapper objectMapper = new ObjectMapper();
		if (iso3166Json != null) {
			JsonNode countries = objectMapper.readTree(iso3166Json).get("countries");
			if (countries != null && countries.isArray()) {
				for (JsonNode country : countries) {
					String icao = text(country, "icaoCode");
					String dg18 = text(country, "dg18CountryCode");
					if (icao != null && dg18 != null) {
						icaoToDg18Prefix.putIfAbsent(icao.toUpperCase(), dg18);
					}
				}
			}
		}
		if (plzOrtAgsJson != null) {
			JsonNode entries = objectMapper.readTree(plzOrtAgsJson);
			if (entries.isArray()) {
				for (JsonNode entry : entries) {
					String plz = text(entry, "plz");
					String ags = text(entry, "ags");
					if (plz != null && ags != null) {
						plzToAgs.putIfAbsent(plz.trim(), ags.trim());
					}
				}
			}
		}
	}

	private static String text(JsonNode node, String field) {
		JsonNode value = node.get(field);
		return value == null || value.isNull() ? null : value.asText();
	}

	/**
	 * Computes the 14-digit DG18 value (OCTET-STRING hex content) for the given DG17 country code and
	 * ZIP per TR-03127.
	 *
	 * @param icaoCountryCode the DG17 country code (ICAO Doc 9303, e.g. "D", "FRA")
	 * @param zip             the DG17 ZIP code (may be {@code null}/empty)
	 * @return the 14-digit DG18 value, or {@code null} if the country code is unknown
	 */
	public String computeDg18Value(String icaoCountryCode, String zip) {
		if (icaoCountryCode == null) {
			return null;
		}
		String icao = icaoCountryCode.trim().toUpperCase();
		if (icao.isEmpty()) {
			return null;
		}
		String prefix = icaoToDg18Prefix.get(icao);
		if (prefix == null) {
			return null; // unknown country code: leave the field untouched
		}
		if ("D".equals(icao) && zip != null && !zip.trim().isEmpty()) {
			String ags = plzToAgs.get(zip.trim());
			if (isEightDigits(ags)) {
				String bundesland = ags.substring(0, 2);
				String regierungsbezirk = "0" + ags.substring(2, 3);
				String kreis = ags.substring(3, 5);
				String gemeinde = "0" + ags.substring(5, 8);
				return prefix + bundesland + regierungsbezirk + kreis + gemeinde; // 4 + 2 + 2 + 2 + 4 = 14
			}
		}
		return padWithZeros(prefix);
	}

	private static boolean isEightDigits(String s) {
		if (s == null || s.length() != 8) {
			return false;
		}
		for (int i = 0; i < s.length(); i++) {
			if (!Character.isDigit(s.charAt(i))) {
				return false;
			}
		}
		return true;
	}

	/** Pads (or truncates) the country code with trailing "0" to exactly {@link #DG18_DIGITS} digits. */
	private static String padWithZeros(String prefix) {
		StringBuilder sb = new StringBuilder(prefix);
		while (sb.length() < DG18_DIGITS) {
			sb.append('0');
		}
		return sb.length() > DG18_DIGITS ? sb.substring(0, DG18_DIGITS) : sb.toString();
	}
}
