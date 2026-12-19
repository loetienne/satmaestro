package org.satmaestro.config;

import java.nio.file.Path;
import org.satmaestro.orbit.ElementsFreshness;
import org.satmaestro.orbit.OrbitCheck;
import org.satmaestro.orbit.OrbitalElementsSource;
import org.satmaestro.orbit.OrekitData;
import org.satmaestro.orbit.PassCalculator;
import org.satmaestro.orbit.SatelliteGroups;
import org.satmaestro.passes.PassService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the Orekit core, which stays free of Spring, into the application. */
@Configuration(proxyBeanMethods = false)
public class AppConfig {

    @Bean
    public PassCalculator passCalculator(SatMaestroProperties properties) {
        // Fails at startup, with a clear message, if the Orekit data is missing.
        OrekitData.load(Path.of(properties.orekit().dataPath()));
        return new PassCalculator();
    }

    @Bean
    public PassService passService(
            OrbitalElementsSource elements,
            SatelliteGroups groups,
            PassCalculator calculator,
            SatMaestroProperties properties) {
        // The calculator bean has loaded the Orekit data, which OrbitCheck needs too.
        SatMaestroProperties.Passes passes = properties.passes();
        OrbitCheck orbitCheck = new OrbitCheck(passes.minAltitudeKm());
        ElementsFreshness freshness = new ElementsFreshness(
                passes.staleAfterLowOrbit(), passes.staleAfterOtherOrbits(), passes.lowOrbitMinRevsPerDay());
        return new PassService(elements, groups, calculator, orbitCheck, freshness, passes.maxSatelliteHours());
    }
}
