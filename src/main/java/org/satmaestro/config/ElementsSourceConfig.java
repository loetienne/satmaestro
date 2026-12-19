package org.satmaestro.config;

import org.satmaestro.ingestion.CelesTrakClient;
import org.satmaestro.ingestion.SatnogsDbClient;
import org.satmaestro.orbit.OrbitalElementsSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Chooses the catalogue of orbital elements from {@code satmaestro.source}. There is no automatic
 * fallback from one catalogue to the other (ADR 0006); CelesTrak is used only when chosen: as the
 * source, or by asking for a group.
 */
@Configuration(proxyBeanMethods = false)
public class ElementsSourceConfig {

    /** Always there, because groups are served by CelesTrak whatever the source. */
    @Bean
    public CelesTrakClient celesTrakClient(SatMaestroProperties properties) {
        return new CelesTrakClient(properties);
    }

    /** The source used for the default list and for satellites by id. */
    @Bean
    @Primary
    public OrbitalElementsSource orbitalElementsSource(SatMaestroProperties properties, CelesTrakClient celesTrak) {
        return switch (properties.source()) {
            case SATNOGS_DB -> new SatnogsDbClient(properties);
            case CELESTRAK -> celesTrak;
        };
    }
}
