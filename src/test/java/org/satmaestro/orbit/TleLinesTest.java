package org.satmaestro.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.frames.FramesFactory;
import org.orekit.propagation.analytical.tle.TLE;
import org.orekit.propagation.analytical.tle.TLEPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScale;
import org.orekit.time.TimeScalesFactory;

class TleLinesTest {

    /** SatNOGS DB, 2026-12-17: a satellite with a temporary number, flying with the lines of object 100956. */
    private static final String TEMPORARY_LINE_1 =
            "1 A0956U 26229B   26351.21641531  .00001527  00000-0  13558-3 0  9991";

    private static final String TEMPORARY_LINE_2 =
            "2 A0956  97.6982  86.3350 0008403 202.8095 157.2755 14.97596636 10659";

    /** SatNOGS DB, 2026-12-17: PTS-2, a 6-digit catalogue number written in Alpha-5. */
    private static final String SIX_DIGIT_LINE_1 =
            "1 A1126U 26237R   26351.27729055  .00000539  00000-0  75021-4 0  9990";

    private static final String SIX_DIGIT_LINE_2 =
            "2 A1126  52.9891  68.3001 0008420  61.4606 298.7223 14.93102584  8649";

    private static final GroundStation LIEGE = new GroundStation("Liege", 50.6, 5.6, 180.0, 10.0);

    private static TimeScale utc;

    @BeforeAll
    static void loadData() {
        OrekitTestData.ensureLoaded();
        utc = TimeScalesFactory.getUTC();
    }

    @Test
    void issLinesGiveTheSameElementsAsCelesTraksOmm() {
        OmmElements parsed = TleLines.parse(
                25544,
                "0 ISS (ZARYA)",
                OrekitTestData.ISS_LINE_1,
                OrekitTestData.ISS_LINE_2,
                "CelesTrak",
                OrekitTestData.RETRIEVED_AT);

        assertEquals(OrekitTestData.ISS_OMM, parsed);
    }

    @Test
    void readingMatchesOrekitsOwnParser() {
        TLE orekit = new TLE(SIX_DIGIT_LINE_1, SIX_DIGIT_LINE_2, utc);
        TLE ours = TleFactory.fromOmm(
                TleLines.parse(
                        101126,
                        "PTS-2",
                        SIX_DIGIT_LINE_1,
                        SIX_DIGIT_LINE_2,
                        "Space-Track.org",
                        OrekitTestData.RETRIEVED_AT),
                utc);

        assertEquals(orekit.getSatelliteNumber(), ours.getSatelliteNumber());
        assertEquals(orekit.getLaunchYear(), ours.getLaunchYear());
        assertEquals(orekit.getLaunchNumber(), ours.getLaunchNumber());
        assertEquals(orekit.getLaunchPiece(), ours.getLaunchPiece());
        assertEquals(orekit.getElementNumber(), ours.getElementNumber());
        assertEquals(orekit.getRevolutionNumberAtEpoch(), ours.getRevolutionNumberAtEpoch());
        assertEquals(0.0, orekit.getDate().durationFrom(ours.getDate()), 1.0e-6);
        assertEquals(orekit.getMeanMotion(), ours.getMeanMotion(), 1.0e-15);
        assertEquals(orekit.getMeanMotionFirstDerivative(), ours.getMeanMotionFirstDerivative(), 1.0e-20);
        assertEquals(orekit.getE(), ours.getE(), 1.0e-12);
        assertEquals(orekit.getI(), ours.getI(), 1.0e-12);
        assertEquals(orekit.getRaan(), ours.getRaan(), 1.0e-12);
        assertEquals(orekit.getPerigeeArgument(), ours.getPerigeeArgument(), 1.0e-12);
        assertEquals(orekit.getMeanAnomaly(), ours.getMeanAnomaly(), 1.0e-12);
        assertEquals(orekit.getBStar(), ours.getBStar(), 1.0e-15);

        AbsoluteDate oneDayLater = orekit.getDate().shiftedBy(86_400.0);
        Vector3D expected = TLEPropagator.selectExtrapolator(orekit).getPosition(oneDayLater, FramesFactory.getTEME());
        Vector3D actual = TLEPropagator.selectExtrapolator(ours).getPosition(oneDayLater, FramesFactory.getTEME());
        assertEquals(0.0, Vector3D.distance(expected, actual), 1.0e-3, "distance in metres");
    }

    @Test
    void alpha5CatalogueNumbers() {
        assertEquals(25544, TleLines.catalogueNumber("25544"));
        assertEquals(99156, TleLines.catalogueNumber("99156"));
        assertEquals(100000, TleLines.catalogueNumber("A0000"));
        assertEquals(101126, TleLines.catalogueNumber("A1126"));
        assertEquals(180000, TleLines.catalogueNumber("J0000"), "I is skipped");
        assertEquals(230000, TleLines.catalogueNumber("P0000"), "O is skipped");
        assertEquals(339999, TleLines.catalogueNumber("Z9999"));
        assertThrows(IllegalArgumentException.class, () -> TleLines.catalogueNumber("I0000"));
        assertThrows(IllegalArgumentException.class, () -> TleLines.catalogueNumber("12A45"));
    }

    @Test
    void theSatelliteKeepsTheNumberGivenByTheCatalogueNotTheOneInTheLines() {
        OmmElements temporary = TleLines.parse(
                98194,
                "0 OBJECT B",
                TEMPORARY_LINE_1,
                TEMPORARY_LINE_2,
                "Space-Track.org",
                OrekitTestData.RETRIEVED_AT);

        assertEquals(98194, temporary.noradId());
        assertEquals("OBJECT B", temporary.name());
        assertEquals("2026-229B", temporary.objectId());
        assertEquals("Space-Track.org", temporary.source());
        assertEquals(97.6982, temporary.inclinationDeg(), 1e-12);
        assertEquals(0.13558e-3, temporary.bstar(), 1e-18);
    }

    @Test
    void temporaryAndSixDigitSatellitesGetPasses() {
        PassCalculator calculator = new PassCalculator();
        for (OmmElements satellite : List.of(
                TleLines.parse(
                        98194,
                        "OBJECT B",
                        TEMPORARY_LINE_1,
                        TEMPORARY_LINE_2,
                        "Space-Track.org",
                        OrekitTestData.RETRIEVED_AT),
                TleLines.parse(
                        101126,
                        "PTS-2",
                        SIX_DIGIT_LINE_1,
                        SIX_DIGIT_LINE_2,
                        "Space-Track.org",
                        OrekitTestData.RETRIEVED_AT))) {
            TLE tle = TleFactory.fromOmm(satellite, utc);
            List<SatellitePass> passes = calculator.computePasses(
                    tle, satellite.name(), LIEGE, tle.getDate(), tle.getDate().shiftedBy(86_400.0));

            assertFalse(passes.isEmpty(), satellite.name() + " passes over Liege within a day");
            assertEquals(satellite.noradId(), passes.get(0).noradId());
        }
    }

    @Test
    void rejectsLinesThatBreakTheFormat() {
        String wrongChecksum = SIX_DIGIT_LINE_1.substring(0, 68) + "1";
        assertThrows(
                IllegalArgumentException.class,
                () -> TleLines.parse(
                        101126, "PTS-2", wrongChecksum, SIX_DIGIT_LINE_2, "test", OrekitTestData.RETRIEVED_AT));
        assertThrows(
                IllegalArgumentException.class,
                () -> TleLines.parse(
                        101126, "PTS-2", SIX_DIGIT_LINE_1, TEMPORARY_LINE_2, "test", OrekitTestData.RETRIEVED_AT),
                "the two lines describe different objects");
        assertThrows(
                IllegalArgumentException.class,
                () -> TleLines.parse(
                        101126,
                        "PTS-2",
                        SIX_DIGIT_LINE_1.substring(0, 60),
                        SIX_DIGIT_LINE_2,
                        "test",
                        OrekitTestData.RETRIEVED_AT));
        assertThrows(
                IllegalArgumentException.class,
                () -> TleLines.parse(
                        101126, "PTS-2", SIX_DIGIT_LINE_2, SIX_DIGIT_LINE_1, "test", OrekitTestData.RETRIEVED_AT),
                "lines swapped");
    }
}
