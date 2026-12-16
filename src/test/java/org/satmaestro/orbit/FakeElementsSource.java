package org.satmaestro.orbit;

import java.util.List;
import java.util.Optional;

/** An offline catalogue for tests: the 2008 ISS elements, plus a copy of them in group "stations". */
public final class FakeElementsSource implements OrbitalElementsSource {

    public static final int TWIN_NORAD_ID = 90001;

    @Override
    public List<OmmElements> group(String group) {
        return "stations".equals(group) ? List.of(OrekitTestData.ISS_OMM, twin()) : List.of();
    }

    @Override
    public Optional<OmmElements> satellite(int noradId) {
        return noradId == OrekitTestData.ISS_OMM.noradId() ? Optional.of(OrekitTestData.ISS_OMM) : Optional.empty();
    }

    private static OmmElements twin() {
        OmmElements iss = OrekitTestData.ISS_OMM;
        return new OmmElements(
                TWIN_NORAD_ID,
                "ISS TWIN",
                iss.objectId(),
                iss.epoch(),
                iss.meanMotionRevPerDay(),
                iss.eccentricity(),
                iss.inclinationDeg(),
                iss.raanDeg(),
                iss.argPerigeeDeg(),
                iss.meanAnomalyDeg(),
                iss.bstar(),
                iss.meanMotionDot(),
                iss.meanMotionDdot(),
                iss.classification(),
                iss.ephemerisType(),
                iss.elementSetNo(),
                iss.revAtEpoch());
    }
}
