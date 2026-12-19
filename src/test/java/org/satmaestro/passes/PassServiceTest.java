package org.satmaestro.passes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.satmaestro.orbit.ElementsFreshness;
import org.satmaestro.orbit.FakeElementsSource;
import org.satmaestro.orbit.GroundStation;
import org.satmaestro.orbit.OmmElements;
import org.satmaestro.orbit.OrbitCheck;
import org.satmaestro.orbit.OrbitalElementsSource;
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
        FakeElementsSource fake = new FakeElementsSource();
        service = new PassService(
                fake,
                fake,
                new PassCalculator(),
                new OrbitCheck(120),
                new ElementsFreshness(Duration.ofDays(30), Duration.ofDays(90), 11),
                40_000);
    }

    @Test
    void findsTheFivePassesOfTheIssInADay() {
        PassSearchResult result = service.findPasses(LIEGE, List.of(25544), null, TLE_EPOCH, Duration.ofHours(24));

        assertEquals(5, result.passes().size());
        assertEquals("ISS (ZARYA)", result.passes().getFirst().satelliteName());
        assertEquals(TLE_EPOCH.plus(Duration.ofHours(24)), result.to());
    }

    @Test
    void groupResultsAreMergedAndSortedByStartTime() {
        List<SatellitePass> passes = service.findPasses(LIEGE, null, "stations", TLE_EPOCH, Duration.ofHours(24))
                .passes();

        assertEquals(10, passes.size(), "five passes for each of the two satellites");
        for (int i = 1; i < passes.size(); i++) {
            assertFalse(passes.get(i).aos().isBefore(passes.get(i - 1).aos()), "sorted by AOS");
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
    void aSatelliteWhoseOrbitIsInvalidIsDiscardedAndCounted() {
        // The real case: AENEAS, with elements of 2023, next to a satellite with fresh elements.
        OmmElements aeneas = OrekitTestData.brokenOrbit(38760);
        OmmElements fresh = OrekitTestData.issWithEpoch("2026-12-17T22:00:00.000000");
        OrbitalElementsSource source = new OrbitalElementsSource() {
            @Override
            public List<OmmElements> defaultSatellites() {
                return List.of(aeneas, fresh);
            }

            @Override
            public Optional<OmmElements> satellite(int noradId) {
                return Optional.empty();
            }
        };
        PassService mixed = new PassService(
                source,
                new FakeElementsSource(),
                new PassCalculator(),
                new OrbitCheck(120),
                new ElementsFreshness(Duration.ofDays(30), Duration.ofDays(90), 11),
                40_000);

        PassSearchResult result =
                mixed.findPasses(LIEGE, null, null, Instant.parse("2026-12-17T23:00:00Z"), Duration.ofHours(24));

        assertEquals(2, result.satellitesRequested());
        assertEquals(1, result.satellitesComputed());
        assertEquals(1, result.satellitesInvalidOrbit());
        assertFalse(result.passes().isEmpty(), "the other satellite is still computed");
        assertTrue(result.passes().stream().allMatch(pass -> pass.noradId() == fresh.noradId()));
    }

    @Test
    void passesAreFlaggedOnceTheElementsAreTooOldAndNoneIsRemoved() {
        // The window starts 29.5 days after the epoch: the elements turn stale half a day later.
        Instant from = TLE_EPOCH.plus(Duration.ofHours(29 * 24 + 12));
        ElementsFreshness never = new ElementsFreshness(Duration.ofDays(9999), Duration.ofDays(9999), 11);
        FakeElementsSource fake = new FakeElementsSource();
        PassService unflagged = new PassService(fake, fake, new PassCalculator(), new OrbitCheck(120), never, 40_000);

        PassSearchResult result = service.findPasses(LIEGE, List.of(25544), null, from, Duration.ofHours(24));

        Instant limit = OrekitTestData.ISS_OMM.epochInstant().orElseThrow().plus(Duration.ofDays(30));
        for (SatellitePass pass : result.passes()) {
            assertEquals(pass.aos().isAfter(limit), result.hasStaleElements(pass), "pass at " + pass.aos());
        }
        int flagged = result.passesWithStaleElements().size();
        assertTrue(flagged > 0 && flagged < result.passes().size(), "some passes on each side of the limit");
        assertEquals(
                unflagged
                        .findPasses(LIEGE, List.of(25544), null, from, Duration.ofHours(24))
                        .passes(),
                result.passes());
    }

    @Test
    void moreThanThirtyPassesADayIsSuspicious() {
        assertFalse(PassService.tooManyPasses(30, Duration.ofHours(24)));
        assertTrue(PassService.tooManyPasses(31, Duration.ofHours(24)));
        assertFalse(PassService.tooManyPasses(90, Duration.ofHours(72)));
        assertTrue(PassService.tooManyPasses(91, Duration.ofHours(72)));
        assertFalse(PassService.tooManyPasses(2, Duration.ofHours(1)), "a short window is judged as a day");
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

    @Test
    void theAnswerGivesWhenTheElementsWereDownloaded() {
        PassSearchResult result = service.findPasses(LIEGE, List.of(25544), null, TLE_EPOCH, Duration.ofHours(1));

        assertEquals(OrekitTestData.RETRIEVED_AT, result.elementsDownloadedAt());
    }

    @Test
    void requestsBeyondTheSatelliteHoursBudgetAreRefusedWithAdvice() {
        FakeElementsSource fake = new FakeElementsSource();
        PassService tight = new PassService(
                fake,
                fake,
                new PassCalculator(),
                new OrbitCheck(120),
                new ElementsFreshness(Duration.ofDays(30), Duration.ofDays(90), 11),
                47);

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> tight.findPasses(LIEGE, null, null, TLE_EPOCH, Duration.ofHours(24)));

        assertEquals(
                "this request would compute 2 satellites over 24 hours (48 satellite-hours), more than the budget"
                        + " of 47 satellite-hours: shorten the window ('hours' at most 23 for these satellites)"
                        + " or choose fewer satellites with 'norad' or 'group'",
                error.getMessage());
        PassSearchResult withinBudget = tight.findPasses(LIEGE, null, null, TLE_EPOCH, Duration.ofHours(23));
        assertEquals(2, withinBudget.satellitesComputed(), "2 x 23 = 46 satellite-hours fits");
    }

    @Test
    void satellitesThatCanNeverBeSeenDoNotCountInTheBudget() {
        FakeElementsSource fake = new FakeElementsSource();
        PassService tight = new PassService(
                fake,
                fake,
                new PassCalculator(),
                new OrbitCheck(120),
                new ElementsFreshness(Duration.ofDays(30), Duration.ofDays(90), 11),
                1);

        PassSearchResult result = tight.findPasses(SVALBARD, null, null, TLE_EPOCH, Duration.ofHours(72));

        assertEquals(0, result.satellitesComputed());
    }
}
