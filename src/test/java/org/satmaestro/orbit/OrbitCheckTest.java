package org.satmaestro.orbit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScale;
import org.orekit.time.TimeScalesFactory;

/** The broken orbits are real ones, see {@link OrekitTestData#brokenOrbit}. */
class OrbitCheckTest {

    private static final int AENEAS = 38760;
    private static final int SKYKRAFT_1 = 55041;

    private static TimeScale utc;
    private static AbsoluteDate december2026;

    @BeforeAll
    static void setUp() {
        OrekitTestData.ensureLoaded();
        utc = TimeScalesFactory.getUTC();
        december2026 = new AbsoluteDate("2026-12-17T23:00:00", utc);
    }

    @Test
    void aeneasIsDiscardedBecauseSgp4ThrowsItMillionsOfKilometresAway() {
        assertThat(check(120, OrekitTestData.brokenOrbit(AENEAS), december2026, 24))
                .hasValueSatisfying(reason -> assertThat(reason)
                        .contains("at the start of the window")
                        .contains("the apogee of its elements is at 381 km"));
    }

    @Test
    void aeneasWasFineWhenItsElementsWereFresh() {
        OmmElements aeneas = OrekitTestData.brokenOrbit(AENEAS);

        assertThat(check(120, aeneas, new AbsoluteDate(aeneas.epoch(), utc), 24))
                .isEmpty();
    }

    @Test
    void aSatelliteThatReentersDuringTheWindowIsDiscarded() {
        // 136 km at the start, 72 km a day later.
        OmmElements skykraft = OrekitTestData.brokenOrbit(SKYKRAFT_1);

        assertThat(check(120, skykraft, december2026, 24))
                .hasValueSatisfying(reason ->
                        assertThat(reason).contains("at the end of the window").contains("minimum of 120 km"));
        assertThat(check(140, skykraft, december2026, 24))
                .hasValueSatisfying(reason -> assertThat(reason).contains("at the start of the window"));
        assertThat(check(50, skykraft, december2026, 24))
                .as("the minimum is configurable")
                .isEmpty();
    }

    @Test
    void sgp4FailuresAreReportedAsAProblem() {
        OmmElements impossible = OrekitTestData.orbit(90002, "IMPOSSIBLE", 15.0, 1.5, 51.6, 0, 0, 0);

        assertThat(check(120, impossible, new AbsoluteDate(impossible.epoch(), utc), 24))
                .hasValueSatisfying(reason -> assertThat(reason).startsWith("SGP4 failed"));
    }

    @Test
    void realOrbitsOfEveryKindAreKept() {
        OmmElements[] orbits = {
            OrekitTestData.ISS_OMM,
            OrekitTestData.orbit(90003, "MOLNIYA", 2.006, 0.74, 63.4, 10, 270, 0),
            OrekitTestData.orbit(90004, "GEOSTATIONARY", 1.0027, 0.0002, 0.1, 10, 20, 30),
            OrekitTestData.orbit(90005, "GPS", 2.0056, 0.01, 55, 10, 20, 30),
        };
        for (OmmElements orbit : orbits) {
            AbsoluteDate epoch = new AbsoluteDate(orbit.epoch(), utc);
            for (int hours = 1; hours <= 72; hours++) {
                assertThat(check(120, orbit, epoch, hours))
                        .as("%s over %d hours", orbit.name(), hours)
                        .isEmpty();
            }
        }
    }

    @Test
    void aNegativeMinimumAltitudeIsRefused() {
        assertThatIllegalArgumentException().isThrownBy(() -> new OrbitCheck(-1));
        assertThatIllegalArgumentException().isThrownBy(() -> new OrbitCheck(Double.NaN));
    }

    private static Optional<String> check(double minAltitudeKm, OmmElements elements, AbsoluteDate start, int hours) {
        return new OrbitCheck(minAltitudeKm)
                .findProblem(TleFactory.fromOmm(elements, utc), start, start.shiftedBy(hours * 3600.0));
    }
}
