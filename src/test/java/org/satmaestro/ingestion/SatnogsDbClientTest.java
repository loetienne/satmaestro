package org.satmaestro.ingestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.satmaestro.config.SatMaestroProperties;
import org.satmaestro.orbit.OmmElements;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * Runs against a fake SatNOGS DB serving reduced copies of the real lists (taken on 2026-12-17):
 * the ISS, a satellite with a temporary number (98194), one with a 6-digit number (101126), and
 * one without any transmitter (58753). The storage folder is a temporary one.
 */
class SatnogsDbClientTest {

    private static final String TLE_URL = "https://satnogs.test/api/tle/?format=json";
    private static final String TRANSMITTERS_URL = "https://satnogs.test/api/transmitters/?format=json";
    private static final String TLE_JSON = fixture("tle.json");
    private static final String TRANSMITTERS_JSON = fixture("transmitters.json");
    private static final Instant START = Instant.parse("2026-12-17T18:00:00Z");

    @TempDir
    Path storage;

    private MutableClock clock;
    private MockRestServiceServer server;
    private SatnogsDbClient client;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(START);
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = newClient(builder);
    }

    @Test
    void defaultListHoldsTheSatellitesWithAnActiveTransmitter() {
        server.expect(once(), requestTo(TLE_URL))
                .andExpect(header("User-Agent", "SatMaestro-test"))
                .andRespond(withSuccess(TLE_JSON, MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(TRANSMITTERS_URL))
                .andExpect(header("User-Agent", "SatMaestro-test"))
                .andRespond(withSuccess(TRANSMITTERS_JSON, MediaType.APPLICATION_JSON));

        List<OmmElements> satellites = client.defaultSatellites();

        assertEquals(
                List.of(25544, 98194, 101126),
                satellites.stream().map(OmmElements::noradId).sorted().toList(),
                "58753 has no active transmitter");
        assertTrue(satellites.stream().allMatch(s -> "Space-Track.org".equals(s.source())));
        assertTrue(satellites.stream().allMatch(s -> START.equals(s.retrievedAt())));
        server.verify();
    }

    @Test
    void satellitesByIdIncludeTemporaryAndSixDigitNumbers() {
        expectBothLists(1);

        OmmElements iss = client.satellite(25544).orElseThrow();
        OmmElements temporary = client.satellite(98194).orElseThrow();
        OmmElements sixDigit = client.satellite(101126).orElseThrow();

        assertEquals("ISS (ZARYA)", iss.name());
        assertEquals("OBJECT B", temporary.name());
        assertEquals("PTS-2", sixDigit.name());
        assertEquals("Space-Track.org", sixDigit.source());
        assertTrue(client.satellite(58753).isPresent(), "by id, no transmitter is needed");
        assertTrue(client.satellite(12345).isEmpty());
        server.verify();
    }

    @Test
    void bothListsAreDownloadedTogetherAndReusedForTheCacheDuration() {
        expectBothLists(2);

        client.satellite(25544);
        clock.advance(Duration.ofHours(3));
        client.defaultSatellites();
        clock.advance(Duration.ofHours(2));
        OmmElements refreshed = client.satellite(25544).orElseThrow();

        assertEquals(START.plus(Duration.ofHours(5)), refreshed.retrievedAt());
        server.verify();
    }

    @Test
    void whenSatnogsDbIsDownTheLastDownloadIsServedBeyondTheCacheDuration() {
        expectBothLists(1);
        server.expect(once(), requestTo(TLE_URL)).andRespond(withServerError());

        client.satellite(25544);
        clock.advance(Duration.ofDays(2));
        OmmElements stale = client.satellite(25544).orElseThrow();
        clock.advance(Duration.ofHours(1));
        OmmElements stillStale = client.satellite(25544).orElseThrow();

        assertEquals(START, stale.retrievedAt(), "the age shows the elements come from the old download");
        assertEquals(START, stillStale.retrievedAt());
        server.verify();
    }

    @Test
    void beyondTheMaximumAgeTheLastDownloadIsNoLongerServed() {
        expectBothLists(1);
        server.expect(once(), requestTo(TLE_URL)).andRespond(withServerError());

        client.satellite(25544);
        clock.advance(Duration.ofDays(3).plusMinutes(1));

        SatnogsDbUnavailableException error =
                assertThrows(SatnogsDbUnavailableException.class, () -> client.satellite(25544));
        assertTrue(error.getMessage().contains("older than the maximum age"), error.getMessage());
        server.verify();
    }

    @Test
    void theLastDownloadIsKeptOnDiskAndReadBackAfterARestart() {
        expectBothLists(1);
        client.satellite(25544);
        assertTrue(Files.isRegularFile(storage.resolve(SatnogsDbClient.STORED_FILE)));

        // Restart one day later, with SatNOGS DB down.
        clock.advance(Duration.ofDays(1));
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer down = MockRestServiceServer.bindTo(builder).build();
        down.expect(once(), requestTo(TLE_URL)).andRespond(withServerError());
        SatnogsDbClient restarted = newClient(builder);

        List<OmmElements> satellites = restarted.defaultSatellites();

        assertEquals(3, satellites.size());
        assertTrue(satellites.stream().allMatch(s -> START.equals(s.retrievedAt())));
        assertEquals("PTS-2", restarted.satellite(101126).orElseThrow().name());
        down.verify();
    }

    @Test
    void aFreshCopyOnDiskIsServedWithoutCallingSatnogsDb() {
        expectBothLists(1);
        client.satellite(25544);

        clock.advance(Duration.ofHours(1));
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer untouched = MockRestServiceServer.bindTo(builder).build();
        SatnogsDbClient restarted = newClient(builder);

        assertTrue(restarted.satellite(98194).isPresent());
        untouched.verify();
    }

    @Test
    void aFailedDownloadDoesNotReplaceTheCopyOnDisk() throws IOException {
        expectBothLists(1);
        server.expect(once(), requestTo(TLE_URL)).andRespond(withServerError());
        client.satellite(25544);
        String stored = Files.readString(storage.resolve(SatnogsDbClient.STORED_FILE));

        clock.advance(Duration.ofHours(5));
        client.satellite(25544);

        assertEquals(stored, Files.readString(storage.resolve(SatnogsDbClient.STORED_FILE)));
        server.verify();
    }

    @Test
    void nothingOnDiskAndSatnogsDbDownIsReportedAndPausesAllCalls() {
        server.expect(once(), requestTo(TLE_URL)).andRespond(withServerError());

        assertThrows(SatnogsDbUnavailableException.class, () -> client.satellite(25544));
        // Paused: SatNOGS DB is not called again.
        assertThrows(SatnogsDbUnavailableException.class, () -> client.defaultSatellites());
        server.verify();
    }

    @Test
    void anUnreadableCopyOnDiskIsIgnored() throws IOException {
        Files.writeString(storage.resolve(SatnogsDbClient.STORED_FILE), "{not json");
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer fresh = MockRestServiceServer.bindTo(builder).build();
        fresh.expect(once(), requestTo(TLE_URL)).andRespond(withSuccess(TLE_JSON, MediaType.APPLICATION_JSON));
        fresh.expect(once(), requestTo(TRANSMITTERS_URL))
                .andRespond(withSuccess(TRANSMITTERS_JSON, MediaType.APPLICATION_JSON));

        assertTrue(newClient(builder).satellite(25544).isPresent());
        fresh.verify();
    }

    @Test
    void htmlInsteadOfJsonIsAnError() {
        server.expect(once(), requestTo(TLE_URL))
                .andRespond(withSuccess("<html>maintenance</html>", MediaType.TEXT_HTML));

        assertThrows(SatnogsDbUnavailableException.class, () -> client.satellite(25544));
        assertFalse(Files.exists(storage.resolve(SatnogsDbClient.STORED_FILE)));
        server.verify();
    }

    @Test
    void aMalformedEntryIsSkippedAndTheOthersAreKept() {
        String withBrokenEntry = TLE_JSON.replaceFirst("\\[", """
                [{"tle0": "0 BROKEN", "tle1": "1 00001U", "tle2": "2 00001", "tle_source": "test",
                  "sat_id": "XXXX", "norad_cat_id": 1},""");
        server.expect(once(), requestTo(TLE_URL)).andRespond(withSuccess(withBrokenEntry, MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(TRANSMITTERS_URL))
                .andRespond(withSuccess(TRANSMITTERS_JSON, MediaType.APPLICATION_JSON));

        assertTrue(client.satellite(1).isEmpty());
        assertTrue(client.satellite(25544).isPresent());
        server.verify();
    }

    private SatnogsDbClient newClient(RestClient.Builder builder) {
        SatMaestroProperties.SatnogsDb settings = new SatMaestroProperties.SatnogsDb(
                "https://satnogs.test", Duration.ofHours(4), Duration.ofDays(3), storage.toString(), "SatMaestro-test");
        return new SatnogsDbClient(builder, settings, clock);
    }

    /** Each download asks for the two lists, in this order. */
    private void expectBothLists(int downloads) {
        for (int i = 0; i < downloads; i++) {
            server.expect(once(), requestTo(TLE_URL)).andRespond(withSuccess(TLE_JSON, MediaType.APPLICATION_JSON));
            server.expect(once(), requestTo(TRANSMITTERS_URL))
                    .andRespond(withSuccess(TRANSMITTERS_JSON, MediaType.APPLICATION_JSON));
        }
    }

    private static String fixture(String name) {
        try (InputStream in = SatnogsDbClientTest.class.getResourceAsStream("/satnogs-db/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException | NullPointerException e) {
            throw new IllegalStateException("missing test fixture satnogs-db/" + name, e);
        }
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
