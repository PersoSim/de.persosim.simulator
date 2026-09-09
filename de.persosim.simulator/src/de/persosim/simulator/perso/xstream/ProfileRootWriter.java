package de.persosim.simulator.perso.xstream;

import com.thoughtworks.xstream.io.HierarchicalStreamWriter;
import com.thoughtworks.xstream.io.WriterWrapper;

/**
 * Writes a personalization under a constant root element and puts its profile id
 * into the root's {@code class} attribute, so the file does not carry the package and class name
 * as its element name:
 *
 * <pre>
 * &lt;Profile class="nPA_01" id="1"&gt; … &lt;/Profile&gt;
 * </pre>
 *
 * Only the writing direction needs this wrapper. Reading needs no code:
 * {@code HierarchicalStreams.readClassType} looks at {@code resolves-to}, then at {@code class} and
 * only then at the element name, and passes the value it found through {@code Mapper.realClass},
 * so an id registered as an XStream alias resolves like a class name would. XStream itself never
 * writes a {@code class} attribute for the root, because there the declared type is unknown.
 *
 * @see de.persosim.simulator.perso.ProfileId
 */
public class ProfileRootWriter extends WriterWrapper {

	private final String profileId;
	private final String rootElement;
	private int depth = 0;

	/**
	 * @param target      the writer that does the actual work
	 * @param rootElement the element name every personalization is written under
	 * @param profileId   the id of the personalization being written
	 */
	public ProfileRootWriter(HierarchicalStreamWriter target, String rootElement, String profileId) {
		super(target);
		this.rootElement = rootElement;
		this.profileId = profileId;
	}

	@Override
	public void startNode(String name) {
		boolean root = isRoot();
		super.startNode(root ? rootElement : name);
		stampRoot(root);
	}

	@Override
	public void startNode(String name, @SuppressWarnings("rawtypes") Class clazz) {
		boolean root = isRoot();
		super.startNode(root ? rootElement : name, clazz);
		stampRoot(root);
	}

	@Override
	public void endNode() {
		depth--;
		super.endNode();
	}

	private boolean isRoot() {
		return depth++ == 0;
	}

	/**
	 * The id has to be written before anything else of the root, hence right after opening it: a
	 * {@code PrettyPrintWriter} refuses an attribute once the element has content.
	 */
	private void stampRoot(boolean root) {
		if (root) {
			super.addAttribute("class", profileId);
		}
	}
}
