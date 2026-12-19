package org.satmaestro.ingestion;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import org.satmaestro.orbit.OmmElements;

/** One entry of CelesTrak's GP data in JSON form (field names as published by CelesTrak). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CelesTrakOmm(
        @JsonProperty("OBJECT_NAME") String objectName,
        @JsonProperty("OBJECT_ID") String objectId,
        @JsonProperty("EPOCH") String epoch,
        @JsonProperty("MEAN_MOTION") double meanMotion,
        @JsonProperty("ECCENTRICITY") double eccentricity,
        @JsonProperty("INCLINATION") double inclination,
        @JsonProperty("RA_OF_ASC_NODE") double raOfAscNode,
        @JsonProperty("ARG_OF_PERICENTER") double argOfPericenter,
        @JsonProperty("MEAN_ANOMALY") double meanAnomaly,
        @JsonProperty("EPHEMERIS_TYPE") int ephemerisType,
        @JsonProperty("CLASSIFICATION_TYPE") String classificationType,
        @JsonProperty("NORAD_CAT_ID") int noradCatId,
        @JsonProperty("ELEMENT_SET_NO") int elementSetNo,
        @JsonProperty("REV_AT_EPOCH") int revAtEpoch,
        @JsonProperty("BSTAR") double bstar,
        @JsonProperty("MEAN_MOTION_DOT") double meanMotionDot,
        @JsonProperty("MEAN_MOTION_DDOT") double meanMotionDdot) {

    /** Value of {@link OmmElements#source()} for elements read from CelesTrak. */
    public static final String SOURCE = "CelesTrak";

    /** @param retrievedAt when the answer was downloaded */
    public OmmElements toElements(Instant retrievedAt) {
        char classification =
                classificationType == null || classificationType.isBlank() ? 'U' : classificationType.charAt(0);
        return new OmmElements(
                noradCatId,
                objectName,
                objectId,
                epoch,
                meanMotion,
                eccentricity,
                inclination,
                raOfAscNode,
                argOfPericenter,
                meanAnomaly,
                bstar,
                meanMotionDot,
                meanMotionDdot,
                classification,
                ephemerisType,
                elementSetNo,
                revAtEpoch,
                SOURCE,
                retrievedAt);
    }
}
