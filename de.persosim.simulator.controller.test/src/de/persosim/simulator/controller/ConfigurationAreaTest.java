package de.persosim.simulator.controller;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Test;

/**
 * The controller is installed next to PersoSim, in the same directory. Both are Equinox products with a bundle set
 * of their own ({@code bundles.info} and {@code bundles_controller.info}), so they must not share one configuration
 * area: that area holds the OSGi bundle cache, and every alternation between the two rewrites it. The framework
 * then refreshes its system module, which sets {@code osgi.forcedRestart} and makes Equinox exit with 23. The
 * native launcher relaunches itself, so a PersoSim started by the controller comes up twice and shows its splash
 * twice.
 * <p>
 * It has to be the property {@code osgi.configuration.area}, not the launcher argument
 * {@code -configuration}: p2's {@code ConfigCUsAction} carries a fixed {@code PROGRAM_ARGS_TO_SKIP} of
 * {@code --launcher.library}, {@code -startup} and {@code -configuration} and drops each of them together with its
 * value, so a {@code -configuration} in {@code <programArgs>} never reaches the generated {@code .ini}.
 * <p>
 * The setting lives in a product file, which the IDE rewrites whenever somebody opens and saves it, so a test
 * guards it.
 */
public class ConfigurationAreaTest {

	private static final Path PRODUCT_DIR = Path.of("..", "..", "de.persosim.rcp", "de.persosim.rcp.product");
	private static final Path CONTROLLER_PRODUCT = PRODUCT_DIR.resolve("de.persosim.simulator.controller.product");
	private static final Path PERSOSIM_PRODUCT = PRODUCT_DIR.resolve("de.persosim.rcp.product");

	private static String launcherArgsOf(Path product, String element) throws IOException {
		String content = Files.readString(product, StandardCharsets.UTF_8);
		int start = content.indexOf("<" + element + ">");
		int end = content.indexOf("</" + element + ">", start);
		assertTrue("the product " + product.getFileName() + " has to declare " + element, start >= 0 && end > start);
		return content.substring(start + element.length() + 2, end);
	}

	@Test
	public void testTheControllerHasAConfigurationAreaOfItsOwn() throws IOException {
		String vmArgs = launcherArgsOf(CONTROLLER_PRODUCT, "vmArgs");
		assertTrue("the controller must not share PersoSim's configuration area, see the class comment",
				vmArgs.contains("-Dosgi.configuration.area="));
		assertTrue("the area has to be below the user's home, so no installation shares it",
				vmArgs.contains("-Dosgi.configuration.area=@user.home/"));
	}

	/** What p2 throws away, so that nobody puts it back into the program arguments. */
	@Test
	public void testTheAreaIsNotAskedForWithTheLauncherArgument() throws IOException {
		assertFalse("p2 drops -configuration together with its value, see the class comment",
				launcherArgsOf(CONTROLLER_PRODUCT, "programArgs").contains("-configuration"));
	}

	@Test
	public void testPersoSimKeepsTheConfigurationAreaOfItsInstallation() throws IOException {
		assertFalse("only the controller is moved out of the way; PersoSim keeps the default area",
				launcherArgsOf(PERSOSIM_PRODUCT, "vmArgs").contains("osgi.configuration.area"));
		assertFalse(launcherArgsOf(PERSOSIM_PRODUCT, "programArgs").contains("-configuration"));
	}

	@Test
	public void testTheTwoProductsReallyUseDifferentBundleSets() throws IOException {
		String controller = Files.readString(CONTROLLER_PRODUCT, StandardCharsets.UTF_8);
		assertTrue("that different bundle set is what makes a shared bundle cache a problem",
				controller.contains("bundles_controller.info"));
		assertFalse("PersoSim stays on the configurator's default bundles.info",
				Files.readString(PERSOSIM_PRODUCT, StandardCharsets.UTF_8).contains("bundles_controller.info"));
	}
}
