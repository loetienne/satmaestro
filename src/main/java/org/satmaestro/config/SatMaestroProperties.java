package org.satmaestro.config;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings under {@code satmaestro.*} in application.properties.
 *
 * @param defaultGroups CelesTrak groups used when a request names no satellite
 */
@ConfigurationProperties("satmaestro")
public record SatMaestroProperties(
        @DefaultValue Orekit orekit,
        @DefaultValue Celestrak celestrak,
        @DefaultValue("satnogs") List<String> defaultGroups) {

    /** @param dataPath folder or zip holding the Orekit reference data */
    public record Orekit(@DefaultValue("orekit-data") String dataPath) {
    }

    /**
     * @param baseUrl   CelesTrak address
     * @param cacheTtl  how long an answer is reused; CelesTrak updates its data every 2 hours
     * @param userAgent sent with every request so CelesTrak can tell who is calling
     */
    public record Celestrak(
            @DefaultValue("https://celestrak.org") String baseUrl,
            @DefaultValue("2h") Duration cacheTtl,
            @DefaultValue("SatMaestro/0.1") String userAgent) {
    }
}
