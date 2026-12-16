package org.satmaestro.passes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.satmaestro.orbit.FakeElementsSource;
import org.satmaestro.orbit.GroundStation;
import org.satmaestro.orbit.OrekitTestData;
import org.satmaestro.orbit.PassCalculator;
import org.satmaestro.orbit.SatellitePass;

class PassServiceTest {

    private static final GroundStation LIEGE = new GroundStation("Liege", 50.6, 5.6, 180.0, 10.0);
    private static final GroundStation SVALBARD = new GroundStation("Svalbard", 78.2, 15.4, 500.0, 10.0);
    private static final Instant TLE_EPOCH = Instant.parse("2008-09-20T12:25:40Z");

    private static PassService service;

    @BeforeAll
    static void setUp() {
        OrekitTestData.ensureLoaded();
        service = new PassService(new FakeElementsSource(), new PassCalculator(), List.of("stations"));
    }

    @Test
    void findsTheFivePassesOfTheIssInADay() {
        PassSearchResult result = service.findPasses(LIEGE, List.of(25544), null, TLE_EPOCH, Duration.ofHours(24));

        assertEquals(5, result.passes().size());
        assertEquals("ISS (ZARYA)", result.passes().get(0).satelliteName());
        assertEquals(TLE_EPOCH.plus(Duration.ofHours(24)), result.to());
    }

    @Test
    void groupResultsAreMergedAndSortedByStartTime() {
        List<SatellitePass> passes = service.findPasses(LIEGE, null, "stations", TLE_EPOCH, Duration.ofHours(24))
                .passes();

        assertEquals(10, passes.size(), "five passes for each of the two satellites");
        for (int i = 1; i < passes.size(); i++) {
            assertTrue(!passes.get(i).aos().isBefore(passes.get(i - 1).aos()), "sorted by AOS");
        }
    }

    @Test
    void withoutSelectionTheDefaultListIsUsed() {
        PassSearchResult result = service.findPasses(LIEGE, null, null, TLE_EPOCH, Duration.ofHours(24));

        assertEquals(2, result.satellitesRequested());
        assertEquals(2, result.satellitesComputed());
        assertEquals(10, result.passes().size());
    }

    @Test
    void satellitesThatCanNeverBeSeenAreNotComputed() {
        PassSearchResult result = service.findPasses(SVALBARD, null, null, TLE_EPOCH, Duration.ofHours(24));

        assertEquals(2, result.satellitesRequested());
        assertEquals(0, result.satellitesComputed(), "the ISS never climbs high enough above Svalbard");
        assertTrue(result.passes().isEmpty());
    }

    @Test
    void rejectsIdsAndGroupTogether() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.findPasses(LIEGE, List.of(25544), "stations", TLE_EPOCH, Duration.ofHours(1)));
    }

    @Test
    void rejectsUnknownSatelliteAndTooLongWindow() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.findPasses(LIEGE, List.of(99999), null, TLE_EPOCH, Duration.ofHours(1)));
        assertThrows(
                IllegalArgumentException.class,
                () -> service.findPasses(LIEGE, List.of(25544), null, TLE_EPOCH, Duration.ofHours(73)));
    }
}
