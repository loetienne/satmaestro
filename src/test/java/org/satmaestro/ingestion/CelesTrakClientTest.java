package org.satmaestro.ingestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.satmaestro.config.SatMaestroProperties;
import org.satmaestro.orbit.OmmElements;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class CelesTrakClientTest {

    private static final String ISS_URL = "https://celestrak.test/NORAD/elements/gp.php?CATNR=25544&FORMAT=json";
    private static final String ISS_JSON = """
            [{"OBJECT_NAME":"ISS (ZARYA)","OBJECT_ID":"1998-067A","EPOCH":"2008-09-20T12:25:40.104192",
              "MEAN_MOTION":15.72125391,"ECCENTRICITY":0.0006703,"INCLINATION":51.6416,
              "RA_OF_ASC_NODE":247.4627,"ARG_OF_PERICENTER":130.536,"MEAN_ANOMALY":325.0288,
              "EPHEMERIS_TYPE":0,"CLASSIFICATION_TYPE":"U","NORAD_CAT_ID":25544,"ELEMENT_SET_NO":292,
              "REV_AT_EPOCH":56353,"BSTAR":-1.1606e-5,"MEAN_MOTION_DOT":-2.182e-5,"MEAN_MOTION_DDOT":0}]
            """;

    private MutableClock clock;
    private MockRestServiceServer server;
    private CelesTrakClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        clock = new MutableClock(Instant.parse("2027-03-01T12:00:00Z"));
        SatMaestroProperties.Celestrak settings = new SatMaestroProperties.Celestrak(
                "https://celestrak.test", Duration.ofHours(2), Duration.ofDays(3), "SatMaestro-test");
        client = new CelesTrakClient(builder, settings, List.of("satnogs"), clock);
    }

    @Test
    void readsOmmJsonAndReusesTheAnswerForTwoHours() {
        server.expect(once(), requestTo(ISS_URL))
                .andExpect(header("User-Agent", "SatMaestro-test"))
                .andRespond(withSuccess(ISS_JSON, MediaType.APPLICATION_JSON));

        OmmElements first = client.satellite(25544).orElseThrow();
        clock.advance(Duration.ofMinutes(90));
        OmmElements second = client.satellite(25544).orElseThrow();

        assertEquals(25544, first.noradId());
        assertEquals("ISS (ZARYA)", first.name());
        assertEquals(15.72125391, first.meanMotionRevPerDay(), 1e-12);
        assertEquals('U', first.classification());
        assertEquals(first, second);
        server.verify();
    }

    @Test
    void asksAgainOnceTheCacheHasExpired() {
        server.expect(times(2), requestTo(ISS_URL)).andRespond(withSuccess(ISS_JSON, MediaType.APPLICATION_JSON));

        client.satellite(25544);
        clock.advance(Duration.ofHours(3));
        client.satellite(25544);

        server.verify();
    }

    @Test
    void plainTextAnswerMeansUnknownSatellite() {
        server.expect(once(), requestTo("https://celestrak.test/NORAD/elements/gp.php?CATNR=99999&FORMAT=json"))
                .andRespond(withSuccess("No GP data found", MediaType.TEXT_PLAIN));

        Optional<OmmElements> result = client.satellite(99999);

        assertTrue(result.isEmpty());
        server.verify();
    }

    @Test
    void afterAnErrorItServesTheLastAnswerAndStopsCalling() {
        server.expect(once(), requestTo(ISS_URL)).andRespond(withSuccess(ISS_JSON, MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(ISS_URL)).andRespond(withServerError());

        client.satellite(25544);
        clock.advance(Duration.ofHours(3));
        Optional<OmmElements> stale = client.satellite(25544);
        clock.advance(Duration.ofMinutes(30));
        Optional<OmmElements> stillStale = client.satellite(25544);

        assertTrue(stale.isPresent());
        assertTrue(stillStale.isPresent());
        server.verify();
    }

    @Test
    void anAnswerOlderThanTheMaximumAgeIsNoLongerServed() {
        server.expect(once(), requestTo(ISS_URL)).andRespond(withSuccess(ISS_JSON, MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(ISS_URL)).andRespond(withServerError());

        OmmElements first = client.satellite(25544).orElseThrow();
        assertEquals(Instant.parse("2027-03-01T12:00:00Z"), first.retrievedAt());
        clock.advance(Duration.ofDays(3).plusMinutes(1));

        assertThrows(CelesTrakUnavailableException.class, () -> client.satellite(25544));
        server.verify();
    }

    @Test
    void errorWithoutAnyEarlierAnswerIsReported() {
        server.expect(once(), requestTo(ISS_URL)).andRespond(withServerError());

        assertThrows(CelesTrakUnavailableException.class, () -> client.satellite(25544));
        // Paused: the second call does not reach CelesTrak at all.
        assertThrows(CelesTrakUnavailableException.class, () -> client.satellite(25544));
        server.verify();
    }

    @Test
    void defaultListMergesTheConfiguredGroupsKeepingEachSatelliteOnce() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer groups = MockRestServiceServer.bindTo(builder).build();
        SatMaestroProperties.Celestrak settings = new SatMaestroProperties.Celestrak(
                "https://celestrak.test", Duration.ofHours(2), Duration.ofDays(3), "SatMaestro-test");
        CelesTrakClient twoGroups = new CelesTrakClient(builder, settings, List.of("satnogs", "stations"), clock);
        groups.expect(once(), requestTo("https://celestrak.test/NORAD/elements/gp.php?GROUP=satnogs&FORMAT=json"))
                .andRespond(withSuccess(ISS_JSON, MediaType.APPLICATION_JSON));
        groups.expect(once(), requestTo("https://celestrak.test/NORAD/elements/gp.php?GROUP=stations&FORMAT=json"))
                .andRespond(withSuccess(ISS_JSON, MediaType.APPLICATION_JSON));

        List<OmmElements> satellites = twoGroups.defaultSatellites();

        assertEquals(1, satellites.size());
        assertEquals("CelesTrak", satellites.get(0).source());
        groups.verify();
    }

    @Test
    void rejectsGroupNamesThatCouldAlterTheQuery() {
        assertThrows(IllegalArgumentException.class, () -> client.group("amateur&FORMAT=tle"));
        assertThrows(IllegalArgumentException.class, () -> client.group(""));
        server.verify();
    }

    /** A clock the test can move forward. */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
