package org.satmaestro.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.frames.FramesFactory;
import org.orekit.propagation.analytical.tle.TLE;
import org.orekit.propagation.analytical.tle.TLEPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScale;
import org.orekit.time.TimeScalesFactory;

class TleFactoryTest {

    private static TimeScale utc;

    @BeforeAll
    static void loadData() {
        OrekitTestData.ensureLoaded();
        utc = TimeScalesFactory.getUTC();
    }

    @Test
    void ommGivesTheSameElementsAsTheTwoLineText() {
        TLE fromLines = new TLE(OrekitTestData.ISS_LINE_1, OrekitTestData.ISS_LINE_2, utc);
        TLE fromOmm = TleFactory.fromOmm(OrekitTestData.ISS_OMM, utc);

        assertEquals(fromLines.getSatelliteNumber(), fromOmm.getSatelliteNumber());
        assertEquals(fromLines.getLaunchYear(), fromOmm.getLaunchYear());
        assertEquals(fromLines.getLaunchNumber(), fromOmm.getLaunchNumber());
        assertEquals(fromLines.getLaunchPiece(), fromOmm.getLaunchPiece());
        assertEquals(0.0, fromLines.getDate().durationFrom(fromOmm.getDate()), 1.0e-6);
        assertEquals(fromLines.getMeanMotion(), fromOmm.getMeanMotion(), 1.0e-15);
        assertEquals(fromLines.getMeanMotionFirstDerivative(), fromOmm.getMeanMotionFirstDerivative(), 1.0e-20);
        assertEquals(fromLines.getE(), fromOmm.getE(), 1.0e-12);
        assertEquals(fromLines.getI(), fromOmm.getI(), 1.0e-12);
        assertEquals(fromLines.getRaan(), fromOmm.getRaan(), 1.0e-12);
        assertEquals(fromLines.getPerigeeArgument(), fromOmm.getPerigeeArgument(), 1.0e-12);
        assertEquals(fromLines.getMeanAnomaly(), fromOmm.getMeanAnomaly(), 1.0e-12);
        assertEquals(fromLines.getBStar(), fromOmm.getBStar(), 1.0e-15);
    }

    @Test
    void ommAndTwoLineTextPropagateToTheSamePosition() {
        TLE fromLines = new TLE(OrekitTestData.ISS_LINE_1, OrekitTestData.ISS_LINE_2, utc);
        TLE fromOmm = TleFactory.fromOmm(OrekitTestData.ISS_OMM, utc);
        AbsoluteDate oneDayLater = fromLines.getDate().shiftedBy(86_400.0);

        Vector3D expected =
                TLEPropagator.selectExtrapolator(fromLines).getPosition(oneDayLater, FramesFactory.getTEME());
        Vector3D actual = TLEPropagator.selectExtrapolator(fromOmm).getPosition(oneDayLater, FramesFactory.getTEME());

        assertEquals(0.0, Vector3D.distance(expected, actual), 1.0e-3, "distance in metres");
    }

    @Test
    void unknownInternationalDesignatorLeavesLaunchFieldsEmpty() {
        OmmElements omm = OrekitTestData.ISS_OMM;
        OmmElements unknown = new OmmElements(
                omm.noradId(),
                omm.name(),
                "UNKNOWN",
                omm.epoch(),
                omm.meanMotionRevPerDay(),
                omm.eccentricity(),
                omm.inclinationDeg(),
                omm.raanDeg(),
                omm.argPerigeeDeg(),
                omm.meanAnomalyDeg(),
                omm.bstar(),
                omm.meanMotionDot(),
                omm.meanMotionDdot(),
                omm.classification(),
                omm.ephemerisType(),
                omm.elementSetNo(),
                omm.revAtEpoch(),
                omm.source(),
                omm.retrievedAt());

        TLE tle = TleFactory.fromOmm(unknown, utc);

        assertEquals(0, tle.getLaunchYear());
        assertEquals(0, tle.getLaunchNumber());
        assertEquals("", tle.getLaunchPiece());
    }
}
