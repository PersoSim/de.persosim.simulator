package de.persosim.simulator.preferences;

import org.globaltester.base.PreferenceHelper;

import de.persosim.simulator.utils.PreferenceAccessor;

public class EclipsePreferenceAccessor implements PreferenceAccessor {
	private static final String PREFERENCE_NODE = "de.persosim.simulator";


	@Override
	public void set(String key, String value) {
		PreferenceHelper.setPreferenceValue(PREFERENCE_NODE, key, value);
		PreferenceHelper.flush(PREFERENCE_NODE);
	}

	@Override
	public String get(String key) {
		return PreferenceHelper.getPreferenceValue(PREFERENCE_NODE, key);
	}

}
