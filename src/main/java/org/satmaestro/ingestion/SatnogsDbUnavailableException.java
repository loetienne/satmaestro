package org.satmaestro.ingestion;

/** SatNOGS DB could not be reached and no earlier answer is available. */
public class SatnogsDbUnavailableException extends OrbitDataUnavailableException {

    public SatnogsDbUnavailableException(String message) {
        super(message);
    }

    public SatnogsDbUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
