package org.satmaestro.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.satmaestro.orbit.FakeElementsSource;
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
        PassService service = new PassService(new FakeElementsSource(), new PassCalculator(), List.of("stations"));
        Clock atTleEpoch = Clock.fixed(Instant.parse("2008-09-20T12:25:40Z"), ZoneOffset.UTC);
        mvc = MockMvcBuilders.standaloneSetup(new PassController(service, atTleEpoch))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void coordinatesAloneGiveThePassesOfTheDefaultList() throws Exception {
        mvc.perform(get("/api/passes").param("lat", "50.6").param("lon", "5.6").param("alt", "180"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2008-09-20T12:25:40Z"))
                .andExpect(jsonPath("$.to").value("2008-09-21T12:25:40Z"))
                .andExpect(jsonPath("$.satellitesRequested").value(2))
                .andExpect(jsonPath("$.satellitesComputed").value(2))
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
}
