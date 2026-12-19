package org.satmaestro.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings under {@code satmaestro.*} in application.properties.
 *
 * @param source        catalogue of satellites and orbital elements: {@code satnogs-db} (default)
 *                      or {@code celestrak}; groups are always read from CelesTrak
 * @param defaultGroups CelesTrak groups forming the default list when the source is CelesTrak
 */
@ConfigurationProperties("satmaestro")
public record SatMaestroProperties(
        @DefaultValue Orekit orekit,
        @DefaultValue("satnogs-db") Source source,
        @DefaultValue SatnogsDb satnogsDb,
        @DefaultValue Celestrak celestrak,
        @DefaultValue("satnogs") List<String> defaultGroups,
        @DefaultValue Passes passes) {

    /** Where satellites and orbital elements come from. */
    public enum Source {
        SATNOGS_DB,
        CELESTRAK
    }

    /** @param dataPath folder or zip holding the Orekit reference data */
    public record Orekit(@DefaultValue("orekit-data") String dataPath) {}

    /**
     * @param baseUrl    SatNOGS DB address
     * @param cacheTtl   how often a new download is tried
     * @param maxAge     beyond this age the last download is no longer served (HTTP 503)
     * @param storageDir folder where the last successful download is kept, to survive restarts
     * @param userAgent  sent with every request so SatNOGS DB can tell who is calling
     */
    public record SatnogsDb(
            @DefaultValue("https://db.satnogs.org") String baseUrl,
            @DefaultValue("4h") Duration cacheTtl,
            @DefaultValue("3d") Duration maxAge,
            @DefaultValue("data/satnogs-db") String storageDir,
            @DefaultValue("SatMaestro/0.1") String userAgent) {}

    /**
     * @param baseUrl   CelesTrak address
     * @param cacheTtl  how long an answer is reused; CelesTrak updates its data every 2 hours
     * @param maxAge    beyond this age an answer is no longer served (HTTP 503)
     * @param userAgent sent with every request so CelesTrak can tell who is calling
     */
    public record Celestrak(
            @DefaultValue("https://celestrak.org") String baseUrl,
            @DefaultValue("2h") Duration cacheTtl,
            @DefaultValue("3d") Duration maxAge,
            @DefaultValue("SatMaestro/0.1") String userAgent) {}

    /**
     * @param maxSatelliteHours provisional budget of one pass request: satellites computed (after the
     *                          prefilter) times hours of window; to be revisited with the v0.2 batch
     * @param minAltitudeKm     a satellite that SGP4 puts under this altitude at the start or at the end
     *                          of the window is discarded: it has re-entered, or its elements are too old
     * @param staleAfterLowOrbit    age of the elements, at the start of a pass, beyond which the pass of a
     *                              satellite in low orbit is flagged {@code staleElements}
     * @param staleAfterOtherOrbits same limit for every other orbit
     * @param lowOrbitMinRevsPerDay an orbit is low if it makes more revolutions per day than this
     */
    public record Passes(
            @DefaultValue("40000") long maxSatelliteHours,
            @DefaultValue("120") double minAltitudeKm,
            @DefaultValue("30d") Duration staleAfterLowOrbit,
            @DefaultValue("90d") Duration staleAfterOtherOrbits,
            @DefaultValue("11") double lowOrbitMinRevsPerDay) {}
}
