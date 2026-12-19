package org.satmaestro.api;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.satmaestro.ingestion.SatnogsDbUnavailableException;
import org.satmaestro.orbit.ElementsFreshness;
import org.satmaestro.orbit.FakeElementsSource;
import org.satmaestro.orbit.OmmElements;
import org.satmaestro.orbit.OrbitCheck;
import org.satmaestro.orbit.OrbitalElementsSource;
import org.satmaestro.orbit.OrekitTestData;
import org.satmaestro.orbit.PassCalculator;
import org.satmaestro.passes.PassService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PassControllerTest {

    private static MockMvc mvc;

    @BeforeAll
    static void setUp() {
        OrekitTestData.ensureLoaded();
        mvc = mvcAt(Instant.parse("2008-09-20T12:25:40Z"), 40_000);
    }

    /**
     * As in production: SatNOGS DB for the default list and ids (its elements come from
     * Space-Track.org), CelesTrak for groups.
     */
    private static MockMvc mvcAt(Instant now, long maxSatelliteHours) {
        PassService service = new PassService(
                new FakeElementsSource("Space-Track.org"),
                new FakeElementsSource("CelesTrak"),
                new PassCalculator(),
                new OrbitCheck(120),
                new ElementsFreshness(Duration.ofDays(30), Duration.ofDays(90), 11),
                maxSatelliteHours);
        return MockMvcBuilders.standaloneSetup(new PassController(service, Clock.fixed(now, ZoneOffset.UTC)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void theAnswerGivesTheAgeOfTheElementsAndEachPassTheirEpoch() throws Exception {
        MockMvc threeHoursAfterDownload = mvcAt(Instant.parse("2008-09-20T15:25:40Z"), 40_000);

        threeHoursAfterDownload
                .perform(get("/api/passes")
                        .param("lat", "50.6")
                        .param("lon", "5.6")
                        .param("norad", "25544")
                        .param("from", "2008-09-20T12:25:40Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.elementsDownloadedAt").value("2008-09-20T12:25:40Z"))
                .andExpect(jsonPath("$.elementsAgeHours").value(3.0))
                .andExpect(jsonPath("$.passes[0].elementsEpoch").value("2008-09-20T12:25:40Z"));
    }

    @Test
    void passesFromStaleElementsAreFlaggedAndCounted() throws Exception {
        mvc.perform(get("/api/passes").param("lat", "50.6").param("lon", "5.6").param("norad", "25544"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passes.length()").value(5))
                .andExpect(jsonPath("$.passesWithStaleElements").value(0))
                .andExpect(jsonPath("$.passes[*].staleElements", everyItem(is(false))));
        mvc.perform(get("/api/passes")
                        .param("lat", "50.6")
                        .param("lon", "5.6")
                        .param("norad", "25544")
                        .param("from", "2008-10-25T00:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.satellitesInvalidOrbit").value(0))
                .andExpect(jsonPath("$.passesWithStaleElements").value(greaterThan(0)))
                .andExpect(jsonPath("$.passes[*].staleElements", everyItem(is(true))));
    }

    @Test
    void beyondTheBudgetTheAnswerIsABadRequestThatExplainsWhatToChange() throws Exception {
        mvcAt(Instant.parse("2008-09-20T12:25:40Z"), 100)
                .perform(get("/api/passes")
                        .param("lat", "50.6")
                        .param("lon", "5.6")
                        .param("hours", "72"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail")
                        .value("this request would compute 2 satellites over 72 hours (144 satellite-hours),"
                                + " more than the budget of 100 satellite-hours: shorten the window ('hours' at"
                                + " most 50 for these satellites) or choose fewer satellites with 'norad' or"
                                + " 'group'"));
    }

    @Test
    void eachPassSaysWhichElementsWereUsed() throws Exception {
        mvc.perform(get("/api/passes").param("lat", "50.6").param("lon", "5.6").param("norad", "25544"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passes[0].elementsSource").value("Space-Track.org"));
        mvc.perform(get("/api/passes").param("lat", "50.6").param("lon", "5.6"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passes[*].elementsSource", everyItem(is("Space-Track.org"))));
    }

    @Test
    void groupsAreServedByCelesTrakAndSaySo() throws Exception {
        mvc.perform(get("/api/passes").param("lat", "50.6").param("lon", "5.6").param("group", "stations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passes.length()").value(10))
                .andExpect(jsonPath("$.passes[*].elementsSource", everyItem(is("CelesTrak"))));
    }

    @Test
    void coordinatesAloneGiveThePassesOfTheDefaultList() throws Exception {
        mvc.perform(get("/api/passes").param("lat", "50.6").param("lon", "5.6").param("alt", "180"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2008-09-20T12:25:40Z"))
                .andExpect(jsonPath("$.to").value("2008-09-21T12:25:40Z"))
                .andExpect(jsonPath("$.satellitesRequested").value(2))
                .andExpect(jsonPath("$.satellitesComputed").value(2))
                .andExpect(jsonPath("$.satellitesInvalidOrbit").value(0))
                .andExpect(jsonPath("$.passes.length()").value(10));
    }

    @Test
    void chosenSatelliteGivesItsPasses() throws Exception {
        mvc.perform(get("/api/passes")
                        .param("lat", "50.6")
                        .param("lon", "5.6")
                        .param("alt", "180")
                        .param("norad", "25544"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passes.length()").value(5))
                .andExpect(jsonPath("$.passes[0].satellite").value("ISS (ZARYA)"))
                .andExpect(jsonPath("$.passes[0].aos").value("2008-09-20T18:22:02Z"))
                .andExpect(jsonPath("$.passes[2].maxElevationDeg").value(71.6))
                .andExpect(jsonPath("$.passes[2].durationSeconds").value(352));
    }

    @Test
    void explicitStartTimeIsUsed() throws Exception {
        mvc.perform(get("/api/passes")
                        .param("lat", "50.6")
                        .param("lon", "5.6")
                        .param("alt", "180")
                        .param("norad", "25544")
                        .param("from", "2008-09-20T21:32:00Z")
                        .param("hours", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passes.length()").value(1))
                .andExpect(jsonPath("$.passes[0].startsBeforeWindow").value(true));
    }

    @Test
    void impossibleLatitudeIsABadRequest() throws Exception {
        mvc.perform(get("/api/passes").param("lat", "95").param("lon", "5.6"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("latitude must be between -90 and 90 degrees"));
    }

    @Test
    void idsAndGroupTogetherAreABadRequest() throws Exception {
        mvc.perform(get("/api/passes")
                        .param("lat", "50.6")
                        .param("lon", "5.6")
                        .param("norad", "25544")
                        .param("group", "stations"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void elementsTooOldOrMissingGiveServiceUnavailable() throws Exception {
        OrbitalElementsSource down = new OrbitalElementsSource() {
            @Override
            public List<OmmElements> defaultSatellites() {
                throw new SatnogsDbUnavailableException("the last download is older than the maximum age");
            }

            @Override
            public Optional<OmmElements> satellite(int noradId) {
                throw new SatnogsDbUnavailableException("the last download is older than the maximum age");
            }
        };
        PassService service = new PassService(
                down,
                new FakeElementsSource("CelesTrak"),
                new PassCalculator(),
                new OrbitCheck(120),
                new ElementsFreshness(Duration.ofDays(30), Duration.ofDays(90), 11),
                40_000);
        MockMvc unavailable = MockMvcBuilders.standaloneSetup(new PassController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();

        unavailable
                .perform(get("/api/passes").param("lat", "50.6").param("lon", "5.6"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.title").value("Orbit data unavailable"));
    }
}
