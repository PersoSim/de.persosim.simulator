package de.persosim.simulator.ui.utils;

import java.io.File;
import java.io.Serializable;
import java.util.Comparator;

/**
 * This Comparator compares objects of type {@link File}.
 * If one of the provided parameter objects is a file while the other is a folder, folders will be treated as being
 * "smaller" than files, sorting them in front of files.
 * If both provided parameter objects are files or folders they are ordered by name, ignoring case.
 * <p>
 * {@link File#compareTo(File)} is not used: it compares case-sensitively on Linux and macOS and case-insensitively
 * on Windows, so the same profiles would sort as SP, UB, eAT, nPA on Linux and as eAT, nPA, SP, UB on Windows.
 * Ignoring case gives every system the Windows order.
 *
 * @author slutters
 *
 */
public class FileComparator implements Comparator<File>, Serializable {

	private static final long serialVersionUID = 1L;

	/** By path ignoring case, and by the exact path where two differ only in case, so the order is total. */
	private static final Comparator<File> BY_NAME = Comparator
			.comparing((File file) -> file.getPath(), String.CASE_INSENSITIVE_ORDER)
			.thenComparing(File::getPath);

	@Override
	public int compare(File o1, File o2) {
		if(o1.isDirectory()) {
			if(o2.isDirectory()) {
				return BY_NAME.compare(o1, o2);
			} else {
				return -1;
			}
		} else {
			if(o2.isDirectory()) {
				return 1;
			} else {
				return BY_NAME.compare(o1, o2);
			}
		}
	}

}
