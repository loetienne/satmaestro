package org.satmaestro.orbit;

import java.util.List;
import java.util.Optional;

/**
 * An offline catalogue for tests: the 2008 ISS elements, plus a copy of them in group "stations",
 * which is also the default list. Every element set carries the source given to the constructor.
 */
public final class FakeElementsSource implements OrbitalElementsSource, SatelliteGroups {

    public static final int TWIN_NORAD_ID = 90001;

    private final OmmElements iss;
    private final OmmElements twin;

    /** Elements marked as coming from CelesTrak, like {@link OrekitTestData#ISS_OMM}. */
    public FakeElementsSource() {
        this(OrekitTestData.ISS_OMM.source());
    }

    public FakeElementsSource(String source) {
        this.iss = copy(OrekitTestData.ISS_OMM.noradId(), OrekitTestData.ISS_OMM.name(), source);
        this.twin = copy(TWIN_NORAD_ID, "ISS TWIN", source);
    }

    @Override
    public List<OmmElements> defaultSatellites() {
        return group("stations");
    }

    @Override
    public List<OmmElements> group(String group) {
        return "stations".equals(group) ? List.of(iss, twin) : List.of();
    }

    @Override
    public Optional<OmmElements> satellite(int noradId) {
        return noradId == iss.noradId() ? Optional.of(iss) : Optional.empty();
    }

    private static OmmElements copy(int noradId, String name, String source) {
        OmmElements iss = OrekitTestData.ISS_OMM;
        return new OmmElements(
                noradId,
                name,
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
                iss.revAtEpoch(),
                source,
                iss.retrievedAt());
    }
}
