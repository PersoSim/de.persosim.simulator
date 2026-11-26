package de.persosim.simulator.tlv;

/**
 * This interface defines static final variables to be used in the context of
 * validity checks.
 * 
 * @author slutters
 * 
 */
@SuppressWarnings("java:S1214") // implemented by the TLV classes
public interface ValidityChecks {
	public static final boolean PERFORM_VALIDITY_CHECKS = true;
	public static final boolean SKIP_VALIDITY_CHECKS = false;
}
