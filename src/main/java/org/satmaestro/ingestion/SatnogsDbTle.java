package org.satmaestro.ingestion;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One entry of SatNOGS DB's {@code /api/tle/} list (field names as published).
 *
 * @param tle0       line zero: {@code "0 "} followed by the object name
 * @param tle1       first line of the element set
 * @param tle2       second line of the element set
 * @param tleSource  who produced the element set, for example {@code Space-Track.org}
 * @param satId      SatNOGS DB identifier of the satellite, for example {@code XSKZ-5603-1870-9019-3066}
 * @param noradCatId catalogue number of the satellite in SatNOGS DB (may be a temporary 98xxx/99xxx one)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SatnogsDbTle(
        @JsonProperty("tle0") String tle0,
        @JsonProperty("tle1") String tle1,
        @JsonProperty("tle2") String tle2,
        @JsonProperty("tle_source") String tleSource,
        @JsonProperty("sat_id") String satId,
        @JsonProperty("norad_cat_id") Integer noradCatId) {}
