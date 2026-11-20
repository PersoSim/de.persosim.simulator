package de.persosim.simulator.cardobjects;

import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.seccondition.OrSecCondition;
import de.persosim.simulator.seccondition.SecCondition;

/**
 * This class extends a {@link PasswordAuthObject} by functionality which makes
 * it possible to change the PIN after creation.
 *
 * @author slutters
 *
 */
public class ChangeablePasswordAuthObject extends PasswordAuthObject {
	private static final String BYTES_LONG = " bytes long";


	protected int minLengthOfPasswordInBytes;
	protected int maxLengthOfPasswordInBytes;

	private SecCondition pinManagementCondition;
	protected SecCondition changePinCondition;

	protected boolean resetRetryCounterAvailable = true;
	protected int resetRetryCounterCurrentValue;

	public ChangeablePasswordAuthObject(AuthObjectIdentifier identifier, byte[] password, String passwordName,
			int minLengthOfPasswordInBytes, int maxLengthOfPasswordInBytes, SecCondition pinManagementCondition,
			SecCondition changePinCondition) {
		this(identifier, password, passwordName, minLengthOfPasswordInBytes, maxLengthOfPasswordInBytes,
				pinManagementCondition, changePinCondition, -1);
	}

	public ChangeablePasswordAuthObject(AuthObjectIdentifier identifier, byte[] password, String passwordName,
			int minLengthOfPasswordInBytes, int maxLengthOfPasswordInBytes, SecCondition pinManagementCondition,
			SecCondition changePinCondition, int maxResetRetryCounterValue) {

		super(identifier, password, passwordName);

		if (minLengthOfPasswordInBytes < 0) {
			throw new IllegalArgumentException(
					"minimum required length for " + passwordName + " in bytes must be >= 0");
		}
		if (maxLengthOfPasswordInBytes < minLengthOfPasswordInBytes) {
			throw new IllegalArgumentException(
					"maximum required length for " + passwordName + " in bytes must be >= minimum required length");
		}

		if (password.length < minLengthOfPasswordInBytes) {
			throw new IllegalArgumentException(passwordName + " must be at least " + minLengthOfPasswordInBytes
					+ " bytes long but is only " + password.length + BYTES_LONG);
		}
		if (password.length > maxLengthOfPasswordInBytes) {
			throw new IllegalArgumentException(passwordName + " must be at most " + maxLengthOfPasswordInBytes
					+ " bytes long but is " + password.length + BYTES_LONG);
		}

		this.minLengthOfPasswordInBytes = minLengthOfPasswordInBytes;
		this.maxLengthOfPasswordInBytes = maxLengthOfPasswordInBytes;

		this.pinManagementCondition = pinManagementCondition;
		this.changePinCondition = changePinCondition;

		if (maxResetRetryCounterValue <= -1) {
			resetRetryCounterAvailable = false;
		}
		resetRetryCounterCurrentValue = maxResetRetryCounterValue;
	}

	public void setPassword(byte[] newPassword) throws AccessDeniedException {
		if (newPassword == null) {
			throw new IllegalArgumentException("new " + passwordName + " must not be null");
		}
		if (!getLifeCycleState().equals(Iso7816LifeCycleState.OPERATIONAL_ACTIVATED)
				&& !getLifeCycleState().isPersonalizationPhase()) {
			throw new IllegalStateException(passwordName + " must be in state operational activated");
		}

		if (!getLifeCycleState().isPersonalizationPhase()) {
			if (newPassword.length < minLengthOfPasswordInBytes) {
				throw new IllegalArgumentException("new " + passwordName + " must be at least "
						+ minLengthOfPasswordInBytes + " bytes long but is only " + newPassword.length + BYTES_LONG);
			}
			if (newPassword.length > maxLengthOfPasswordInBytes) {
				throw new IllegalArgumentException("new " + passwordName + " must be at most "
						+ maxLengthOfPasswordInBytes + " bytes long but is " + newPassword.length + BYTES_LONG);
			}

		}

		if (securityStatus == null || securityStatus.checkAccessConditions(getLifeCycleState(),
				new OrSecCondition(changePinCondition, getPinManagementCondition()))) {
			this.password = newPassword;
		} else {
			throw new AccessDeniedException("Access conditions to change " + passwordName + " not met");
		}
	}

	@Override
	public void updateLifeCycleState(Iso7816LifeCycleState state) throws AccessDeniedException {
		if (securityStatus == null || !state.isOperational()
				|| securityStatus.checkAccessConditions(getLifeCycleState(), getPinManagementCondition())) {
			super.updateLifeCycleState(state);
		} else {
			throw new AccessDeniedException("Access conditions to change life cycle state not matched");
		}
	}

	public SecCondition getPinManagementCondition() {
		return pinManagementCondition;
	}

	public int getMaxLength() {
		return maxLengthOfPasswordInBytes;
	}

	public int getMinLength() {
		return minLengthOfPasswordInBytes;
	}

	/**
	 * Sets the allowed password length range (in bytes). Intended for profile authoring, e.g. to
	 * allow both a 5-digit transport PIN and a 6-digit PIN.
	 *
	 * @param minLength the minimum length (&gt;= 0)
	 * @param maxLength the maximum length (&gt;= minLength)
	 */
	public void setPasswordLength(int minLength, int maxLength) {
		if (minLength < 0) {
			throw new IllegalArgumentException("minimum password length must be >= 0");
		}
		if (maxLength < minLength) {
			throw new IllegalArgumentException("maximum password length must be >= minimum length");
		}
		this.minLengthOfPasswordInBytes = minLength;
		this.maxLengthOfPasswordInBytes = maxLength;
	}

	public void decrementResetRetryCounter() {
		if (resetRetryCounterCurrentValue == 0) {
			throw new IllegalStateException(
					passwordName + " reset retry counter is not allowed to be decremented below 0");
		} else {
			resetRetryCounterCurrentValue--;
		}
	}

	public boolean isResetRetryCounterAvailable() {
		return resetRetryCounterAvailable;
	}

	public int getResetRetryCounterCurrentValue() {
		return resetRetryCounterCurrentValue;
	}

	/**
	 * Sets the reset retry counter value and makes the reset retry counter available. For profile authoring this is
	 * the initial (default) value a pristine card starts with. Setting it enables the reset retry counter if it was
	 * not present.
	 *
	 * @param value the new reset retry counter value (must be &gt;= 0)
	 */
	public void setResetRetryCounterCurrentValue(int value) {
		if (value < 0) {
			throw new IllegalArgumentException("reset retry counter must be >= 0");
		}
		resetRetryCounterAvailable = true;
		resetRetryCounterCurrentValue = value;
	}

}
