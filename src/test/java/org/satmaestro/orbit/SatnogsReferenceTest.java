package org.satmaestro.orbit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScale;
import org.orekit.time.TimeScalesFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Checks the passes against those SatNOGS Network announced for a real station, 3106, each computed
 * again with the TLE stored with the observation (see the README next to the fixture).
 *
 * <p>Largest gaps seen on the 326 observations the fixture was chosen from: 3.0 s and 0.2 degree.
 * SatNOGS rounds its times down to the second, so up to 1 s is expected.
 */
class SatnogsReferenceTest {

    /** Position and minimum horizon of the station, as given by SatNOGS Network. */
    private static final GroundStation STATION_3106 = new GroundStation("SatNOGS 3106", 50.469, 5.718, 162.0, 15.0);

    private static final double TIME_TOLERANCE_SECONDS = 5.0;
    private static final double ANGLE_TOLERANCE_DEG = 0.3;
    /** Searched before and after the observation, so that the pass is found whole. */
    private static final Duration MARGIN = Duration.ofMinutes(30);

    private static TimeScale utc;
    private static PassCalculator calculator;

    @BeforeAll
    static void setUp() {
        OrekitTestData.ensureLoaded();
        utc = TimeScalesFactory.getUTC();
        calculator = new PassCalculator();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("observations")
    void passMatchesTheOneAnnouncedBySatnogs(Observation announced) {
        SatellitePass pass = passDuring(announced);

        if (announced.startMayBeCut()) {
            assertThat(secondsBetween(announced.start(), pass.aos()))
                    .as("rise time gap (s), the start may be cut")
                    .isLessThan(TIME_TOLERANCE_SECONDS);
        } else {
            assertThat(secondsBetween(announced.start(), pass.aos()))
                    .as("rise time gap (s)")
                    .isCloseTo(0.0, within(TIME_TOLERANCE_SECONDS));
            assertThat(angleBetween(announced.riseAzimuthDeg(), pass.aosAzimuthDeg()))
                    .as("rise azimuth gap (deg)")
                    .isCloseTo(0.0, within(ANGLE_TOLERANCE_DEG));
        }
        if (announced.endMayBeCut()) {
            assertThat(secondsBetween(announced.end(), pass.los()))
                    .as("set time gap (s), the end may be cut")
                    .isGreaterThan(-TIME_TOLERANCE_SECONDS);
        } else {
            assertThat(secondsBetween(announced.end(), pass.los()))
                    .as("set time gap (s)")
                    .isCloseTo(0.0, within(TIME_TOLERANCE_SECONDS));
            assertThat(angleBetween(announced.setAzimuthDeg(), pass.losAzimuthDeg()))
                    .as("set azimuth gap (deg)")
                    .isCloseTo(0.0, within(ANGLE_TOLERANCE_DEG));
        }
        assertThat(pass.maxElevationDeg())
                .as("maximum elevation (deg)")
                .isCloseTo(announced.maxElevationDeg(), within(ANGLE_TOLERANCE_DEG));
    }

    @Test
    void theFixtureCoversTheCasesThatMatter() throws IOException {
        List<Observation> all = observations().toList();

        assertThat(all.stream().map(o -> o.elements().noradId()).distinct().count())
                .as("satellites")
                .isGreaterThanOrEqualTo(40);
        assertThat(all)
                .as("6-digit catalogue number")
                .anyMatch(o -> o.elements().noradId() > 99_999);
        assertThat(all).as("start that may be cut").anyMatch(Observation::startMayBeCut);
        assertThat(all).as("end that may be cut").anyMatch(Observation::endMayBeCut);
    }

    /** The only pass that overlaps the observation. */
    private static SatellitePass passDuring(Observation announced) {
        AbsoluteDate from = new AbsoluteDate(announced.start().minus(MARGIN), utc);
        AbsoluteDate to = new AbsoluteDate(announced.end().plus(MARGIN), utc);
        List<SatellitePass> passes = calculator
                .computePasses(
                        TleFactory.fromOmm(announced.elements(), utc),
                        announced.elements().name(),
                        STATION_3106,
                        from,
                        to)
                .stream()
                .filter(pass ->
                        pass.aos().isBefore(announced.end()) && pass.los().isAfter(announced.start()))
                .toList();
        assertThat(passes).as("passes during the observation").hasSize(1);
        return passes.getFirst();
    }

    static Stream<Observation> observations() throws IOException {
        try (InputStream json = SatnogsReferenceTest.class.getResourceAsStream("/satnogs-network/station-3106.json")) {
            return new JsonMapper().readTree(json).valueStream().map(Observation::from).toList().stream();
        }
    }

    private static double secondsBetween(Instant expected, Instant actual) {
        return Duration.between(expected, actual).toMillis() / 1000.0;
    }

    /** Signed difference between two azimuths, so that 359.9 and 0.1 are 0.2 apart. */
    private static double angleBetween(double expectedDeg, double actualDeg) {
        return Math.IEEEremainder(actualDeg - expectedDeg, 360.0);
    }

    /** An observation as announced by SatNOGS; next to another observation, SatNOGS may have cut it. */
    record Observation(
            long id,
            OmmElements elements,
            Instant start,
            Instant end,
            double riseAzimuthDeg,
            double setAzimuthDeg,
            double maxElevationDeg,
            boolean startMayBeCut,
            boolean endMayBeCut) {

        static Observation from(JsonNode json) {
            Instant start = Instant.parse(json.get("start").asString());
            return new Observation(
                    json.get("id").asLong(),
                    TleLines.parse(
                            json.get("norad_cat_id").asInt(),
                            json.get("tle0").asString(),
                            json.get("tle1").asString(),
                            json.get("tle2").asString(),
                            json.get("tle_source").asString(),
                            start),
                    start,
                    Instant.parse(json.get("end").asString()),
                    json.get("rise_azimuth").asDouble(),
                    json.get("set_azimuth").asDouble(),
                    json.get("max_altitude").asDouble(),
                    !json.get("start_next_to").isNull(),
                    !json.get("end_next_to").isNull());
        }

        @Override
        public String toString() {
            return "observation " + id + ", " + elements.name() + " (" + elements.noradId() + ")";
        }
    }
}
