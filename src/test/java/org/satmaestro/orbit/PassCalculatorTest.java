package org.satmaestro.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.propagation.analytical.tle.TLE;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScale;
import org.orekit.time.TimeScalesFactory;

/**
 * Checks the passes against an independent SGP4 implementation: the expected values below were
 * computed with Skyfield 1.55 (see scripts/skyfield_reference.py) for the same elements and station.
 */
class PassCalculatorTest {

    private static final GroundStation LIEGE = new GroundStation("Liege", 50.6, 5.6, 180.0, 10.0);

    /** AOS, TCA, LOS, max elevation (deg), AOS azimuth (deg), LOS azimuth (deg) from Skyfield. */
    private static final Object[][] SKYFIELD_PASSES = {
        {"2008-09-20T18:22:02.696Z", "2008-09-20T18:22:20.249Z", "2008-09-20T18:22:37.744Z", 10.102, 143.109, 131.642},
        {"2008-09-20T19:54:15.574Z", "2008-09-20T19:57:05.828Z", "2008-09-20T19:59:56.338Z", 45.933, 229.979, 80.487},
        {"2008-09-20T21:29:27.281Z", "2008-09-20T21:32:23.453Z", "2008-09-20T21:35:19.457Z", 71.593, 269.075, 80.005},
        {"2008-09-20T23:04:52.500Z", "2008-09-20T23:07:49.088Z", "2008-09-20T23:10:44.928Z", 87.418, 283.006, 105.531},
        {"2008-09-21T00:40:27.668Z", "2008-09-21T00:42:54.387Z", "2008-09-21T00:45:20.436Z", 23.880, 269.672, 156.430},
    };

    private static TimeScale utc;
    private static TLE iss;
    private static PassCalculator calculator;

    @BeforeAll
    static void setUp() {
        OrekitTestData.ensureLoaded();
        utc = TimeScalesFactory.getUTC();
        iss = TleFactory.fromOmm(OrekitTestData.ISS_OMM, utc);
        calculator = new PassCalculator();
    }

    @Test
    void passesMatchSkyfieldWithinTwoSeconds() {
        AbsoluteDate start = iss.getDate();
        List<SatellitePass> passes = calculator.computePasses(iss, "ISS", LIEGE, start, start.shiftedBy(86_400.0));

        assertEquals(SKYFIELD_PASSES.length, passes.size(), "number of passes");
        for (int i = 0; i < passes.size(); i++) {
            SatellitePass pass = passes.get(i);
            Object[] expected = SKYFIELD_PASSES[i];
            assertClose(Instant.parse((String) expected[0]), pass.aos(), 2.0, "AOS of pass " + i);
            assertClose(Instant.parse((String) expected[1]), pass.tca(), 2.0, "TCA of pass " + i);
            assertClose(Instant.parse((String) expected[2]), pass.los(), 2.0, "LOS of pass " + i);
            assertEquals((double) expected[3], pass.maxElevationDeg(), 0.1, "max elevation of pass " + i);
            assertEquals((double) expected[4], pass.aosAzimuthDeg(), 0.5, "AOS azimuth of pass " + i);
            assertEquals((double) expected[5], pass.losAzimuthDeg(), 0.5, "LOS azimuth of pass " + i);
            assertFalse(pass.startsBeforeWindow());
            assertFalse(pass.endsAfterWindow());
            assertEquals(25544, pass.noradId());
        }
    }

    @Test
    void passInProgressAtWindowStartIsCut() {
        AbsoluteDate midPass = new AbsoluteDate("2008-09-20T21:32:00", utc);
        List<SatellitePass> passes = calculator.computePasses(iss, "ISS", LIEGE, midPass, midPass.shiftedBy(600.0));

        assertEquals(1, passes.size());
        SatellitePass pass = passes.get(0);
        assertTrue(pass.startsBeforeWindow());
        assertFalse(pass.endsAfterWindow());
        assertClose(midPass.toInstant(), pass.aos(), 0.01, "AOS is the window start");
        assertClose(Instant.parse("2008-09-20T21:35:19.457Z"), pass.los(), 2.0, "LOS");
    }

    @Test
    void passInProgressAtWindowEndIsCut() {
        AbsoluteDate start = new AbsoluteDate("2008-09-20T21:20:00", utc);
        AbsoluteDate midPass = new AbsoluteDate("2008-09-20T21:31:00", utc);
        List<SatellitePass> passes = calculator.computePasses(iss, "ISS", LIEGE, start, midPass);

        assertEquals(1, passes.size());
        SatellitePass pass = passes.get(0);
        assertFalse(pass.startsBeforeWindow());
        assertTrue(pass.endsAfterWindow());
        assertClose(midPass.toInstant(), pass.los(), 0.01, "LOS is the window end");
        assertClose(midPass.toInstant(), pass.tca(), 0.01, "highest point so far is the window end");
    }

    @Test
    void higherMinimumElevationKeepsOnlyHighPasses() {
        GroundStation picky = new GroundStation("Liege", 50.6, 5.6, 180.0, 50.0);
        AbsoluteDate start = iss.getDate();
        List<SatellitePass> passes = calculator.computePasses(iss, "ISS", picky, start, start.shiftedBy(86_400.0));

        assertEquals(2, passes.size(), "only the 71.6 and 87.4 degree passes climb above 50 degrees");
    }

    @Test
    void windowMustMoveForward() {
        AbsoluteDate start = iss.getDate();
        assertThrows(
                IllegalArgumentException.class,
                () -> calculator.computePasses(iss, "ISS", LIEGE, start, start.shiftedBy(-60.0)));
    }

    @Test
    void stationRejectsImpossibleCoordinates() {
        assertThrows(IllegalArgumentException.class, () -> new GroundStation("x", 91.0, 0.0, 0.0, 10.0));
        assertThrows(IllegalArgumentException.class, () -> new GroundStation("x", 0.0, 181.0, 0.0, 10.0));
        assertThrows(IllegalArgumentException.class, () -> new GroundStation("x", 0.0, 0.0, 0.0, 95.0));
    }

    @Test
    void adaptiveStepFindsTheSamePassesAsFixedStep() {
        List<OmmElements> orbits = List.of(
                OrekitTestData.ISS_OMM,
                OrekitTestData.orbit(90001, "sun-synchronous 550 km", 15.05, 0.001, 97.6, 10.0, 90.0, 0.0),
                OrekitTestData.orbit(90002, "low inclination 600 km", 14.8, 0.001, 45.0, 200.0, 0.0, 120.0),
                OrekitTestData.orbit(90003, "Molniya", 2.006, 0.72, 63.4, 300.0, 270.0, 40.0),
                OrekitTestData.orbit(90004, "transfer orbit", 2.25, 0.73, 20.0, 80.0, 180.0, 10.0),
                OrekitTestData.orbit(90005, "geostationary", 1.0027, 0.0003, 0.05, 0.0, 0.0, 120.0));
        PassCalculator fixedStep = new PassCalculator(false);
        AbsoluteDate start = iss.getDate();
        AbsoluteDate end = start.shiftedBy(2 * 86_400.0);
        int compared = 0;
        for (OmmElements orbit : orbits) {
            TLE tle = TleFactory.fromOmm(orbit, utc);
            List<SatellitePass> expected = fixedStep.computePasses(tle, orbit.name(), LIEGE, start, end);
            List<SatellitePass> actual = calculator.computePasses(tle, orbit.name(), LIEGE, start, end);
            assertEquals(expected.size(), actual.size(), "number of passes for " + orbit.name());
            for (int i = 0; i < expected.size(); i++) {
                assertClose(expected.get(i).aos(), actual.get(i).aos(), 0.01, orbit.name() + " AOS " + i);
                assertClose(expected.get(i).los(), actual.get(i).los(), 0.01, orbit.name() + " LOS " + i);
                assertEquals(
                        expected.get(i).maxElevationDeg(),
                        actual.get(i).maxElevationDeg(),
                        0.001,
                        orbit.name() + " max elevation " + i);
                compared++;
            }
        }
        assertTrue(compared > 10, "the orbits above should give a fair number of passes");
    }

    private static void assertClose(Instant expected, Instant actual, double toleranceSeconds, String what) {
        double gap = Math.abs(Duration.between(expected, actual).toNanos()) / 1.0e9;
        assertTrue(
                gap <= toleranceSeconds,
                what + ": expected " + expected + " but was " + actual + " (" + gap + " s apart)");
    }
}
