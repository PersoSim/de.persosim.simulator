package de.persosim.simulator.perso;

import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Ignore;
import org.junit.Test;

import de.persosim.simulator.cardobjects.CardObjectUtils;
import de.persosim.simulator.cardobjects.ElementaryFile;
import de.persosim.simulator.cardobjects.FileIdentifier;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.test.PersoSimTestCase;
import de.persosim.simulator.utils.HexString;

/**
 * Writes signed files from the issuer back into the profile classes. The three security EFs live in two places, as a
 * hex literal in the personalization class and, marshalled, in the shipped {@code .perso} artifact, and both must be
 * identical. Every {@code ArtifactPersonalizationTest} compares them. When signed files come back from the issuer, only
 * the artifacts change. The classes still carry the old bytes, and the artifact tests fail with "Found difference at
 * byte …".
 * <p>
 * {@link #writeBackSignedFilesIntoTheProfileClasses()} closes that gap: it reads the three EFs out of every shipped
 * artifact and replaces the corresponding {@code setEfCardAccess} / {@code setEfCardSecurity} /
 * {@code setEfChipSecurity} literal in the class that holds it. It is {@code @Ignore}d and run by hand, like
 * {@code ArtifactPersonalizationTest.updateArtifact}, because it edits sources, which no build may do by itself.
 * <p>
 * The test that does run checks the invariant: class and artifact agree. It distinguishes a half-finished write-back
 * from a finished one and names the profiles, so a failure is not buried in a byte comparison.
 */
public class SignedFilesWriteBackTest extends PersoSimTestCase {

	/** The shipped profiles, relative to this bundle (the working directory of a test run). */
	private static final Path PROFILES = Path.of("../de.persosim.simulator/personalization/profiles");
	/** Where the personalization classes are, for the write-back. */
	private static final Path SOURCES = Path.of("../de.persosim.simulator/src/de/persosim/simulator/perso");

	/** The setter of each security EF, in the order the classes call them. */
	private static final Map<String, Integer> SETTERS = new LinkedHashMap<>(Map.of(
			"setEfCardAccess", Integer.valueOf(0x011C),
			"setEfCardSecurity", Integer.valueOf(0x011D),
			"setEfChipSecurity", Integer.valueOf(0x011B)));

	/**
	 * Where a literal may sit if it is not in the profile's own class: the five eAT profiles share
	 * EF.CardAccess and EF.CardSecurity through their base class, and DefaultPersoGt inherits everything
	 * from ProfileNPA01.
	 */
	private static final List<String> BASE_CLASSES = List.of("AbstractProfileEAT", "ProfileNPA01");

	/**
	 * Class and artifact carry the same security EFs. A failure here after a delivery means the artifacts were replaced
	 * and the classes were not. Then run {@link #writeBackSignedFilesIntoTheProfileClasses()}.
	 */
	@Test
	public void testTheClassesCarryWhatTheArtifactsCarry() throws IOException {
		List<String> differing = new ArrayList<>();
		for (ProfileId profile : shipped()) {
			for (Map.Entry<String, Integer> setter : SETTERS.entrySet()) {
				String stored = storedContent(profile, setter.getValue().intValue());
				Literal literal = literalOf(profile, setter.getKey());
				if (!stored.equals(literal.value())) {
					differing.add(profile.id() + " " + setter.getKey() + " (" + literal.source() + ")");
				}
			}
		}

		assertEquals("a personalization class carries other security EFs than its artifact. If signed files"
				+ " came back, write them into the classes with writeBackSignedFilesIntoTheProfileClasses()",
				List.of(), differing);
	}

	/** Every profile has all three literals reachable. Otherwise the check above proves nothing. */
	@Test
	public void testEveryProfileHasItsThreeLiterals() throws IOException {
		for (ProfileId profile : shipped()) {
			for (String setter : SETTERS.keySet()) {
				Literal literal = literalOf(profile, setter);
				assertFalse(profile.id() + ": no " + setter + " found in " + profile.clazz().getSimpleName()
						+ " or its base classes", literal.value().isEmpty());
				assertTrue(profile.id() + ": " + setter + " is not hex", literal.value().matches("[0-9A-F]+"));
			}
		}
	}

	/**
	 * Writes the security EFs of every shipped artifact into the class that declares them. Run by hand after signed
	 * files came back from the issuer, then run the artifact tests.
	 * <p>
	 * It only writes a literal that actually changed and reports every file it touched, so a run without changes says
	 * so and leaves all 26 sources untouched.
	 */
	@Test
	@Ignore("tool, run by hand when signed files come back from the issuer")
	public void writeBackSignedFilesIntoTheProfileClasses() throws IOException {
		Map<Path, String> edited = new LinkedHashMap<>();
		List<String> changes = new ArrayList<>();

		for (ProfileId profile : shipped()) {
			for (Map.Entry<String, Integer> setter : SETTERS.entrySet()) {
				String stored = storedContent(profile, setter.getValue().intValue());
				Literal literal = literalOf(profile, setter.getKey());
				if (stored.equals(literal.value())) {
					continue;
				}
				Path source = SOURCES.resolve(literal.source() + ".java");
				String text = edited.containsKey(source) ? edited.get(source)
						: Files.readString(source, StandardCharsets.UTF_8);
				String replaced = text.replace(literal.occurrence(),
						literal.occurrence().replace(literal.value(), stored));
				assertNotEquals(profile.id() + ": the literal of " + setter.getKey() + " was not found in " + source,
						replaced,
						text);
				edited.put(source, replaced);
				changes.add(profile.id() + " " + setter.getKey() + " -> " + literal.source() + " ("
						+ stored.length() / 2 + " B)");
			}
		}

		for (Map.Entry<Path, String> file : edited.entrySet()) {
			Files.writeString(file.getKey(), file.getValue(), StandardCharsets.UTF_8);
		}
		System.out.println(changes.isEmpty() ? "nothing to write back, classes and artifacts agree"
				: "written back:\n  " + String.join("\n  ", changes) + "\n" + edited.size() + " source files");
	}

	// ---------------------------------------------------------------- reading both sides

	/**
	 * A hex literal, the simple name of the class it was found in, and the exact text it was found as. The literal
	 * appears in two shapes, and the write-back replaces the shape it found.
	 */
	private record Literal(String value, String source, String occurrence) {
	}

	private static List<ProfileId> shipped() {
		List<ProfileId> profiles = new ArrayList<>();
		for (ProfileId profile : ProfileId.values()) {
			if (Files.exists(PROFILES.resolve(profile.fileName()))) {
				profiles.add(profile);
			}
		}
		assertFalse("no shipped profile found below " + PROFILES.toAbsolutePath().normalize(),
				profiles.isEmpty());
		return profiles;
	}

	/** @return the content of that security EF as the shipped artifact stores it */
	private static String storedContent(ProfileId profile, int fileIdentifier) throws IOException {
		try (Reader reader = Files.newBufferedReader(PROFILES.resolve(profile.fileName()),
				StandardCharsets.UTF_8)) {
			Personalization perso = (Personalization) PersonalizationFactory.unmarshal(reader);
			MasterFile mf = PersonalizationHelper.getMasterFile(perso);
			ElementaryFile file = (ElementaryFile) CardObjectUtils.findObject(mf,
					new FileIdentifier(fileIdentifier));
			return HexString.encode(file.getContent());
		} catch (Exception e) {
			throw new IllegalStateException("cannot read " + profile.id(), e);
		}
	}

	/**
	 * @return the literal that setter is called with for this profile, and the class it stands in: the profile's own
	 *         class if it declares it, otherwise the base class that does
	 */
	private static Literal literalOf(ProfileId profile, String setter) throws IOException {
		List<String> candidates = new ArrayList<>();
		candidates.add(profile.clazz().getSimpleName());
		candidates.addAll(BASE_CLASSES);
		// Two shapes: the container is either filled directly or, where the five eAT profiles cannot share the file,
		// through the hook AbstractProfileEAT.getEfChipSecurity().
		List<Pattern> shapes = List.of(
				Pattern.compile(Pattern.quote(setter) + "\\(\"([0-9A-F]+)\"\\)"),
				Pattern.compile(Pattern.quote("g" + setter.substring(1)) + "\\(\\)\\s*\\{\\s*return\\s+\"([0-9A-F]+)\""));
		for (String candidate : candidates) {
			Path source = SOURCES.resolve(candidate + ".java");
			if (!Files.exists(source)) {
				continue;
			}
			String text = Files.readString(source, StandardCharsets.UTF_8);
			for (Pattern shape : shapes) {
				Matcher matcher = shape.matcher(text);
				if (matcher.find()) {
					return new Literal(matcher.group(1), candidate, matcher.group());
				}
			}
		}
		return new Literal("", candidates.get(0), "");
	}
}
