package de.persosim.simulator.cardobjects;

import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.seccondition.OrSecCondition;
import de.persosim.simulator.seccondition.SecCondition;

/**
 * This class represents a {@link PasswordAuthObject} extended to provide a
 * retry counter and a reset retry counter.
 */
public class PasswordAuthObjectWithRetryCounter extends ChangeablePasswordAuthObject {
	protected int retryCounterDefaultValue;
	protected int retryCounterCurrentValue;

	protected SecCondition unblockPinCondition;
	protected SecCondition resetPinCondition;

	public PasswordAuthObjectWithRetryCounter(AuthObjectIdentifier identifier, byte[] password, String passwordName,
			int minLengthOfPasswordInBytes, int maxLengthOfPasswordInBytes, int defaultValueRetryCounter,
			SecCondition pinManagementCondition, SecCondition changePinCondition, SecCondition unblockPinCondition,
			SecCondition resetPinCondition) {

		this(identifier, password, passwordName, minLengthOfPasswordInBytes, maxLengthOfPasswordInBytes,
				defaultValueRetryCounter, pinManagementCondition, changePinCondition, unblockPinCondition,
				resetPinCondition, -1);
	}

	public PasswordAuthObjectWithRetryCounter(AuthObjectIdentifier identifier, byte[] password, String passwordName,
			int minLengthOfPasswordInBytes, int maxLengthOfPasswordInBytes, int defaultValueRetryCounter,
			SecCondition pinManagementCondition, SecCondition changePinCondition, SecCondition unblockPinCondition,
			SecCondition resetPinCondition, int maxResetRetryCounterValue) {

		super(identifier, password, passwordName, minLengthOfPasswordInBytes, maxLengthOfPasswordInBytes,
				pinManagementCondition, changePinCondition, maxResetRetryCounterValue);

		if (defaultValueRetryCounter < 1) {
			throw new IllegalArgumentException("initial value of retry counter must be > 0");
		}

		retryCounterDefaultValue = defaultValueRetryCounter;
		retryCounterCurrentValue = retryCounterDefaultValue;

		this.unblockPinCondition = unblockPinCondition;
		this.resetPinCondition = resetPinCondition;
	}

	@Override
	public void setPassword(byte[] newPassword) throws AccessDeniedException {
		super.setPassword(newPassword);
		resetRetryCounterToDefault();
	}

	public void decrementRetryCounter() {
		if (retryCounterCurrentValue == 0) {
			throw new IllegalStateException(passwordName + " retry counter is not allowed to be decremented below 0");
		} else {
			retryCounterCurrentValue--;
		}
	}

	public void resetRetryCounterToDefault() throws AccessDeniedException {
		if (securityStatus == null
				|| securityStatus.checkAccessConditions(getLifeCycleState(),
						new OrSecCondition(unblockPinCondition, getPinManagementCondition()))
				|| (securityStatus.checkAccessConditions(getLifeCycleState(), resetPinCondition)
						&& retryCounterCurrentValue > 0)
				|| (securityStatus.checkAccessConditions(getLifeCycleState(),
						new OrSecCondition(changePinCondition, getPinManagementCondition()))
						&& retryCounterCurrentValue > 0)) {
			retryCounterCurrentValue = retryCounterDefaultValue;
		} else {
			throw new AccessDeniedException("Access conditions to unblock " + passwordName + " not met");
		}
	}

	public int getRetryCounterDefaultValue() {
		return retryCounterDefaultValue;
	}

	/**
	 * Resets the counter like {@link #resetRetryCounterToDefault()}, to at least {@code fullCount}: an initial
	 * value below it is raised permanently. A profile saved by an older Credentials view, which wrote the tries
	 * left as the initial value, carries 0, 1 or 2 there. Restoring that would leave a blocked PIN blocked after
	 * the PUK, and a terminal would ask for the PUK again and again.
	 *
	 * @param fullCount the least number of tries the counter is reset to
	 * @throws AccessDeniedException as {@link #resetRetryCounterToDefault()}
	 */
	public void resetRetryCounterToAtLeast(int fullCount) throws AccessDeniedException {
		resetRetryCounterToDefault();
		if (retryCounterCurrentValue < fullCount) {
			setRetryCounterCurrentValue(fullCount);
		}
	}

	/**
	 * Resets the counter because the password itself was just entered correctly in PACE: to the initial value, at
	 * least {@code fullCount} (see {@link #resetRetryCounterToAtLeast(int)}). Unlike
	 * {@link #resetRetryCounterToDefault()} it checks no access condition: those guard the command RESET RETRY
	 * COUNTER, while this is the card's own reaction to the correct password (BSI TR-03110-2, 2.2.3: "If the
	 * password is entered correctly: The retry counter RC is reset to the initial value"). PACE through the reader
	 * ({@code PaceBypassProtocol}) checks the password and resets within one command, before the mechanisms those
	 * conditions ask for are in effect.
	 *
	 * @param fullCount the least number of tries the counter is reset to
	 */
	public void resetRetryCounterAfterCorrectPassword(int fullCount) {
		retryCounterCurrentValue = retryCounterDefaultValue;
		if (retryCounterCurrentValue < fullCount) {
			setRetryCounterCurrentValue(fullCount);
		}
	}

	/**
	 * Sets the default (initial) retry counter value and resets the current value to it. Intended for
	 * profile authoring.
	 *
	 * @param newDefaultValue the new default retry counter value (must be &gt; 0)
	 */
	public void setRetryCounterDefaultValue(int newDefaultValue) {
		if (newDefaultValue < 0) {
			throw new IllegalArgumentException("value of retry counter must be >= 0");
		}
		retryCounterDefaultValue = newDefaultValue;
		retryCounterCurrentValue = newDefaultValue;
	}

	/**
	 * Sets how many tries are left, keeping the initial value the PUK restores: a profile that starts with a
	 * blocked PIN (0) is unblocked to its full count, not to 0 again. Only a value above the initial one raises the
	 * initial value as well. Intended for profile authoring, like {@link #setRetryCounterDefaultValue(int)}.
	 *
	 * @param newCurrentValue the tries left, &gt;= 0
	 */
	public void setRetryCounterCurrentValue(int newCurrentValue) {
		if (newCurrentValue < 0) {
			throw new IllegalArgumentException("value of retry counter must be >= 0");
		}
		if (newCurrentValue > retryCounterDefaultValue) {
			retryCounterDefaultValue = newCurrentValue;
		}
		retryCounterCurrentValue = newCurrentValue;
	}

	public int getRetryCounterCurrentValue() {
		return retryCounterCurrentValue;
	}
}
