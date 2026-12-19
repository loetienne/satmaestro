package org.satmaestro.ingestion;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The fields SatMaestro reads from one entry of SatNOGS DB's {@code /api/transmitters/} list.
 *
 * @param status     {@code active}, {@code inactive} or {@code invalid}; only active transmitters can be observed
 * @param noradCatId catalogue number of the satellite carrying the transmitter
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SatnogsDbTransmitter(
        @JsonProperty("uuid") String uuid,
        @JsonProperty("status") String status,
        @JsonProperty("norad_cat_id") Integer noradCatId) {

    public boolean isActive() {
        return "active".equals(status);
    }
}
