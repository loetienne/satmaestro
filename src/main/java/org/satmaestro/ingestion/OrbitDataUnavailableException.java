package org.satmaestro.ingestion;

/** A catalogue of orbital elements could not be reached and no earlier answer is available. */
public class OrbitDataUnavailableException extends RuntimeException {

    public OrbitDataUnavailableException(String message) {
        super(message);
    }

    public OrbitDataUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
