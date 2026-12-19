package org.satmaestro.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.satmaestro.ingestion.CelesTrakClient;
import org.satmaestro.ingestion.SatnogsDbClient;
import org.satmaestro.orbit.OrbitalElementsSource;
import org.satmaestro.orbit.SatelliteGroups;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/** {@code satmaestro.source} chooses the catalogue; nothing here calls the network or reads the disk. */
class ElementsSourceConfigTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(Properties.class, ElementsSourceConfig.class)
            .withPropertyValues("satmaestro.satnogs-db.storage-dir=");

    @Test
    void satnogsDbByDefaultWithCelesTrakKeptForGroups() {
        context.run(app -> {
            assertThat(app.getBean(OrbitalElementsSource.class)).isInstanceOf(SatnogsDbClient.class);
            assertThat(app.getBean(SatelliteGroups.class)).isInstanceOf(CelesTrakClient.class);
        });
    }

    @Test
    void celesTrakAloneOnRequest() {
        context.withPropertyValues("satmaestro.source=celestrak")
                .run(app -> assertThat(app.getBean(OrbitalElementsSource.class))
                        .isSameAs(app.getBean(CelesTrakClient.class)));
    }

    @Test
    void unknownSourceStopsTheStartup() {
        context.withPropertyValues("satmaestro.source=space-track")
                .run(app -> assertThat(app).hasFailed());
    }

    @Test
    void aMaximumAgeShorterThanTheCacheDurationStopsTheStartup() {
        context.withPropertyValues("satmaestro.satnogs-db.max-age=1h")
                .run(app -> assertThat(app).hasFailed());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(SatMaestroProperties.class)
    static class Properties {}
}
