package de.persosim.simulator.preferences;

public class PreferenceConstants
{
	public static final String PREF_LAST_COMM_TYPE = "LAST_COMM_TYPE";
	public static final String PREF_COMM_TYPE_VIRTUAL = "VIRTUAL";
	public static final String PREF_COMM_TYPE_WEBSOCKET = "WEBSOCKET"; // Remote IFD
	public static final String PREF_COMM_TYPE_VSMARTCARD = "VSMARTCARD";
	public static final String PREF_COMM_TYPE_CLVERIFYA = "CLVERIFYA";

	public static final String PREF_LAST_READER_TYPE = "LAST_READER_TYPE";
	public enum ReaderType {
		STANDARD, BASIC, NONE, EXTERNAL;
	}
	public static final ReaderType PREF_READER_TYPE_DEFAULT = ReaderType.STANDARD;

	public static final String PREF_LOG_LEVELS = "LOG_LEVELS";
	public static final String PREF_LOG_TAGS = "LOG_TAGS";
	public static final String PREF_DELIMITER = ":";

	private PreferenceConstants()
	{
		// Hide implicit public constructor
	}
}
