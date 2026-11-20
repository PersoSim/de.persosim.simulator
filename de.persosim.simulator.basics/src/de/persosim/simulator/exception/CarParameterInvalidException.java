package de.persosim.simulator.exception;

public class CarParameterInvalidException extends Exception {

	private static final long serialVersionUID = 1L;

	public CarParameterInvalidException(String arg0) {
		super(arg0);
	}

	public CarParameterInvalidException(String message, Throwable cause) {
		super(message, cause);
	}

}
