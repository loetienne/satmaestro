package org.satmaestro.ingestion;

/** CelesTrak could not be reached and no earlier answer is available. */
public class CelesTrakUnavailableException extends OrbitDataUnavailableException {

    public CelesTrakUnavailableException(String message) {
        super(message);
    }

    public CelesTrakUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
