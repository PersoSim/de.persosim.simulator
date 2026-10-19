package de.persosim.simulator.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

/**
 * The icons PersoSim's launchers are branded with, read from the product file.
 * <p>
 * Two things decide whether they arrive, and neither makes the build fail when it is wrong (the launchers then keep
 * the Eclipse icon):
 * <ul>
 * <li>p2 resolves an icon path as a file of its own and otherwise against the directory of the product file. A
 * workspace path such as {@code /de.persosim.rcp/icons/persosim16.bmp} therefore points at nothing.</li>
 * <li>The Windows branding (p2's {@code IconExe}) reads only uncompressed bitmaps ({@code BI_RGB}). A 32 bit bitmap
 * with {@code BI_BITFIELDS} or an RLE-compressed 8 bit one is skipped with a message in the log. It replaces an
 * icon of the launcher only where size and colour depth match exactly: 16, 32 and 48 pixels in 8 and 32 bit, and
 * 256 pixels in 32 bit.</li>
 * </ul>
 * The product file is rewritten whenever the IDE opens and saves it, so a test guards these settings.
 */
public class LauncherIconsTest {

	private static final Path PRODUCT_DIR = Path.of("..", "..", "de.persosim.rcp", "de.persosim.rcp.product");
	private static final Path PERSOSIM_PRODUCT = PRODUCT_DIR.resolve("de.persosim.rcp.product");

	private static final int BI_RGB = 0;

	/** The Windows bitmap attributes with the size and colour depth the launcher's icon has there. */
	private static final Map<String, int[]> WINDOWS_BITMAPS = new LinkedHashMap<>();
	static {
		WINDOWS_BITMAPS.put("winSmallHigh", new int[] { 16, 32 });
		WINDOWS_BITMAPS.put("winSmallLow", new int[] { 16, 8 });
		WINDOWS_BITMAPS.put("winMediumHigh", new int[] { 32, 32 });
		WINDOWS_BITMAPS.put("winMediumLow", new int[] { 32, 8 });
		WINDOWS_BITMAPS.put("winLargeHigh", new int[] { 48, 32 });
		WINDOWS_BITMAPS.put("winLargeLow", new int[] { 48, 8 });
		WINDOWS_BITMAPS.put("winExtraLargeHigh", new int[] { 256, 32 });
	}

	/**
	 * @return the attributes of the launcher section of the PersoSim product, by name, with the {@code icon} of
	 *         {@code <linux>} and {@code <macosx>} under the name of its element
	 */
	private static Map<String, String> launcherIcons() throws IOException {
		String content = Files.readString(PERSOSIM_PRODUCT, StandardCharsets.UTF_8);
		int start = content.indexOf("<launcher ");
		int end = content.indexOf("</launcher>", start);
		assertTrue("the PersoSim product has to declare its launcher", start >= 0 && end > start);
		Map<String, String> attributes = new LinkedHashMap<>();
		Matcher element = Pattern.compile("<(\\w+)([^>]*)>").matcher(content.substring(start, end));
		while (element.find()) {
			Matcher attribute = Pattern.compile("(\\w+)=\"([^\"]*)\"").matcher(element.group(2));
			while (attribute.find()) {
				String name = "icon".equals(attribute.group(1)) ? element.group(1) : attribute.group(1);
				attributes.put(name, attribute.group(2));
			}
		}
		return attributes;
	}

	/** @return the file p2 takes for an icon path: the path itself, otherwise relative to the product file */
	private static Path resolve(String iconPath) {
		Path asGiven = Path.of(iconPath);
		return Files.isRegularFile(asGiven) ? asGiven : Path.of(PRODUCT_DIR.toString(), iconPath);
	}

	@Test
	public void testEveryLauncherIconExists() throws IOException {
		Map<String, String> icons = launcherIcons();
		icons.remove("name");
		icons.remove("useIco");
		assertTrue("the Linux icon is not declared", icons.containsKey("linux"));
		assertTrue("the macOS icon is not declared", icons.containsKey("macosx"));
		assertTrue("Linux, macOS and the seven Windows bitmaps, found: " + icons.keySet(), icons.size() >= 9);
		for (Map.Entry<String, String> icon : icons.entrySet()) {
			assertFalse(icon.getKey() + " is a workspace path, which p2 does not resolve: " + icon.getValue(),
					icon.getValue().startsWith("/"));
			assertTrue(icon.getKey() + " does not exist relative to the product file: " + icon.getValue(),
					Files.isRegularFile(resolve(icon.getValue())));
		}
	}

	@Test
	public void testTheWindowsBitmapsHaveTheFormatTheBrandingReads() throws IOException {
		Map<String, String> icons = launcherIcons();
		assertEquals("the bitmaps are used, not an .ico file", "false", icons.get("useIco"));
		for (Map.Entry<String, int[]> expected : WINDOWS_BITMAPS.entrySet()) {
			String attribute = expected.getKey();
			assertTrue(attribute + " is not declared", icons.containsKey(attribute));
			ByteBuffer bitmap = ByteBuffer.wrap(Files.readAllBytes(resolve(icons.get(attribute))))
					.order(ByteOrder.LITTLE_ENDIAN);
			assertEquals(attribute + " is no bitmap", 'B', bitmap.get(0));
			assertEquals(attribute + " is no bitmap", 'M', bitmap.get(1));
			assertEquals(attribute + ": width", expected.getValue()[0], bitmap.getInt(18));
			assertEquals(attribute + ": height", expected.getValue()[0], Math.abs(bitmap.getInt(22)));
			assertEquals(attribute + ": bits per pixel", expected.getValue()[1], bitmap.getShort(28));
			assertEquals(attribute + " is compressed, which the branding skips", BI_RGB, bitmap.getInt(30));
		}
	}

	@Test
	public void testTheMacIconIsAnIconFamily() throws IOException {
		byte[] icns = Files.readAllBytes(resolve(launcherIcons().get("macosx")));
		ByteBuffer buffer = ByteBuffer.wrap(icns);
		assertEquals("the macOS icon is no icns file", "icns", new String(icns, 0, 4, StandardCharsets.US_ASCII));
		assertEquals("the icns length field does not match the file", icns.length, buffer.getInt(4));
	}
}
