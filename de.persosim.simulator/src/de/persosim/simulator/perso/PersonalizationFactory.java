package de.persosim.simulator.perso;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.globaltester.lib.xstream.XstreamFactory;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;
import org.osgi.framework.ServiceReference;
import org.osgi.util.tracker.ServiceTracker;

import com.thoughtworks.xstream.XStream;
import com.thoughtworks.xstream.converters.Converter;
import com.thoughtworks.xstream.core.util.CompositeClassLoader;
import com.thoughtworks.xstream.io.HierarchicalStreamWriter;
import com.thoughtworks.xstream.io.xml.DomDriver;
import com.thoughtworks.xstream.security.AnyTypePermission;

import de.persosim.simulator.Activator;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.perso.xstream.CommandProcessorConverter;
import de.persosim.simulator.perso.xstream.ECParameterSpecConverter;
import de.persosim.simulator.perso.xstream.EncodedByteArrayConverter;
import de.persosim.simulator.perso.xstream.KeyConverter;
import de.persosim.simulator.perso.xstream.KeyPairConverter;
import de.persosim.simulator.perso.xstream.ProfileRootWriter;
import de.persosim.simulator.perso.xstream.ProtocolConverter;
import de.persosim.simulator.perso.xstream.TlvConverter;
import jakarta.annotation.Nullable;

/**
 * This class provides methods that serializes/deserializes personalization objects
 *
 * @author jgoeke
 *
 */
public class PersonalizationFactory
{
	/**
	 * The element every personalization is written under. It is the same string for all of them: the
	 * profile is identified by its id in the root's {@code class} attribute, not by the element name, so
	 * the file does not repeat the package and class name.
	 *
	 * @see ProfileId
	 * @see ProfileRootWriter
	 */
	public static final String ROOT_ELEMENT = "Profile";

	/** How far into a file {@link #readRootType(Path)} looks for the root element. */
	private static final int ROOT_ELEMENT_LOOKAHEAD = 4096;

	/**
	 * The first real element of the file. An XML declaration, a comment or a doctype is skipped. Possessive,
	 * since giving back characters of the name or the attributes can never lead to a match.
	 */
	private static final Pattern ROOT_ELEMENT_PATTERN = Pattern.compile("<([A-Za-z_][^\\s/>]*+)([^>]*+)>");

	private static final Pattern ROOT_CLASS_ATTRIBUTE_PATTERN = Pattern.compile("class\\s*=\\s*\"([^\"]*)\"");

	private PersonalizationFactory()
	{
		// hide implicit public constructor
	}

	/**
	 * This method serializes the personalization object and writes it into a given writer
	 *
	 * @param pers
	 *            object which contains the whole personalization
	 * @param writer
	 *            object which will be filled with the serialized personalization
	 */
	public static void marshal(Object pers, StringWriter writer) throws NullPointerException
	{
		if (pers == null) {
			throw new NullPointerException("Personalization object is null!");
		}
		XStream xstream = getXStream();
		xstream.autodetectAnnotations(true);

		StringWriter xmlWriter = new StringWriter();
		marshalTo(xstream, pers, xmlWriter);

		// IMPL find a alternative to suppress the class attribute, created by xStream, if element is a type of Key
		String xmlRepresentation = xmlWriter.toString();
		xmlRepresentation = xmlRepresentation.replaceAll("class=\"org.*[Kk]ey\"", "");
		writer.append(xmlRepresentation);
	}

	/**
	 * Writes the object into the given writer: a personalization this build knows under a
	 * {@linkplain #ROOT_ELEMENT constant root element} carrying its {@linkplain ProfileId id}, and
	 * everything else the way XStream does by itself.
	 * <p>
	 * The second case is the normal path for the other things this factory marshals, above all a
	 * {@code KeyPair}, which is how the profile classes embed their key material. A personalization a user
	 * made by hand has no id either and keeps its class name as the root element, so such a file stays
	 * loadable.
	 */
	private static void marshalTo(XStream xstream, Object pers, StringWriter xmlWriter)
	{
		ProfileId profile = pers instanceof Personalization ? ProfileId.of(pers.getClass()) : null;
		if (profile == null) {
			xstream.toXML(pers, xmlWriter);
			return;
		}
		// The same writer XStream.toXML would create, only wrapped, so the output is identical
		// except for the root element.
		HierarchicalStreamWriter writer = new DomDriver("UTF-8").createWriter(xmlWriter);
		try {
			xstream.marshal(pers, new ProfileRootWriter(writer, ROOT_ELEMENT, profile.id()));
		}
		finally {
			writer.flush();
		}
	}

	public static void marshal(Object pers, String path)
	{
		FileWriter fileWriter;
		try {
			fileWriter = new FileWriter(path);
			marshal(pers, fileWriter);
		}
		catch (IOException e) {
			BasicLogger.logException(PersonalizationFactory.class, e, LogLevel.ERROR);
		}
	}

	public static void marshal(Object pers, FileWriter file) throws NullPointerException
	{
		StringWriter writer = new StringWriter();
		marshal(pers, writer);
		if (file == null) {
			throw new NullPointerException("FileWriter object is null!");
		}
		try {
			file.write(writer.toString());
			file.flush();
			file.close();
		}
		catch (IOException e) {
			BasicLogger.logException(PersonalizationFactory.class, e, LogLevel.ERROR);
		}
	}

	/**
	 * This method deserializes the personalization object
	 *
	 * @param reader
	 *            object which the personalization
	 * @return a object with a deserialized personalization
	 */
	public static Object unmarshal(Reader reader) throws NullPointerException
	{
		if (reader == null) {
			throw new NullPointerException("Reader object is null!");
		}
		XStream xstream = getXStream();
		return xstream.fromXML(reader);
	}

	public static Object unmarshal(InputStream stream)
	{
		return unmarshal(new InputStreamReader(stream));
	}

	public static Object unmarshal(String path) throws FileNotFoundException
	{
		File xmlFile = new File(path);
		if (xmlFile.exists()) {
			BasicLogger.log("File at " + path + " found", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
		}
		else {
			throw new FileNotFoundException("File at " + path + " NOT found");
		}
		return unmarshal(new FileReader(path));
	}

	/**
	 * Reads the profile a {@code .perso} file contains from its root element, without deserializing it:
	 * the profile id in its {@code class} attribute, or, for a file written before ids existed, the
	 * personalization class the element itself names.
	 * <p>
	 * Loading the whole personalization costs about 20 ms per file and throws for a foreign or outdated
	 * one. Naming a profile's overlay only needs the first few hundred bytes.
	 *
	 * @param persoFile the file to look into
	 * @return what its root element names, or {@code null} if the file cannot be read or has no
	 *         element at all
	 */
	@Nullable
	@SuppressWarnings("java:S1166") // a file that cannot be read has no root type, the caller decides
	public static String readRootType(Path persoFile)
	{
		String head;
		try (Reader reader = Files.newBufferedReader(persoFile, StandardCharsets.UTF_8)) {
			char[] buffer = new char[ROOT_ELEMENT_LOOKAHEAD];
			int read = reader.read(buffer);
			if (read <= 0) {
				return null;
			}
			head = new String(buffer, 0, read);
		}
		catch (IOException | RuntimeException e) {
			// Unreadable, not UTF-8, a directory: the caller decides what to do without a name.
			return null;
		}

		Matcher element = ROOT_ELEMENT_PATTERN.matcher(head);
		if (!element.find()) {
			return null;
		}
		Matcher classAttribute = ROOT_CLASS_ATTRIBUTE_PATTERN.matcher(element.group(2));
		if (classAttribute.find()) {
			return classAttribute.group(1);
		}
		return decodeElementName(element.group(1));
	}

	/**
	 * XStream's {@code XmlFriendlyNameCoder} escapes {@code $} as {@code _-} and {@code _} as
	 * {@code __} in an element name. No personalization class of ours contains either character, a
	 * foreign one might.
	 *
	 * @param name an element name as it stands in the file
	 * @return the name it was encoded from
	 */
	private static String decodeElementName(String name)
	{
		StringBuilder decoded = new StringBuilder(name.length());
		int i = 0;
		while (i < name.length()) {
			char current = name.charAt(i);
			char next = i + 1 < name.length() ? name.charAt(i + 1) : 0;
			if (current == '_' && next == '_') {
				decoded.append('_');
				i += 2;
			}
			else if (current == '_' && next == '-') {
				decoded.append('$');
				i += 2;
			}
			else {
				decoded.append(current);
				i++;
			}
		}
		return decoded.toString();
	}

	/**
	 * This method creates a xStream object with all necessary configuration
	 *
	 * @return a xStream object
	 */
	private static XStream getXStream()
	{
		DomDriver domDriver = new DomDriver("UTF-8");
		ShouldSerializeMemberImpl ssm = new ShouldSerializeMemberImpl();
		XStream xstream = XstreamFactory.get(domDriver, ssm, PersonalizationFactory.class.getClassLoader());
		xstream.addPermission(AnyTypePermission.ANY); // allow all; no limitations for deserialization

		xstream.ignoreUnknownElements();

		// Every profile id as an alias. This covers the whole reading direction of the constant root
		// element: the id in the root's class attribute is resolved through this alias map.
		for (ProfileId profile : ProfileId.values()) {
			xstream.alias(profile.id(), profile.clazz());
		}

		xstream.setMode(XStream.XPATH_RELATIVE_REFERENCES);
		xstream.setMode(XStream.ID_REFERENCES);

		xstream.registerConverter(new EncodedByteArrayConverter());
		xstream.registerConverter(new ProtocolConverter());
		xstream.registerConverter(new KeyPairConverter());
		xstream.registerConverter(new ECParameterSpecConverter());
		xstream.registerConverter(new KeyConverter());
		xstream.registerConverter(new TlvConverter());
		xstream.registerConverter(new CommandProcessorConverter());

		// get converters as services
		if (Activator.getContext() != null) {
			ServiceTracker<Converter, Converter> serviceTracker = new ServiceTracker<>(Activator.getContext(), Converter.class.getName(), null);
			serviceTracker.open();
			ServiceReference<Converter>[] allServiceReferences = serviceTracker.getServiceReferences();
			StringBuilder availableConverters = new StringBuilder();
			availableConverters.append("Available xstream converter services:");
			if (allServiceReferences != null) {
				for (ServiceReference<Converter> serviceReference : allServiceReferences) {
					Converter service = serviceTracker.getService(serviceReference);
					availableConverters.append("\n ").append(service.getClass()).append(" from bundle: ").append(serviceReference.getBundle().getSymbolicName());
					((CompositeClassLoader) xstream.getClassLoader()).add(service.getClass().getClassLoader());
					xstream.registerConverter(service, 10);
				}
			}
			else {
				availableConverters.append(" none");
			}
			serviceTracker.close();

			BasicLogger.log(availableConverters.toString(), LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
		}
		else {
			BasicLogger.log("Could not get the bundle context, no Converter services added to XStream", LogLevel.ERROR, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
		}

		return xstream;
	}
}
