package org.satmaestro.orbit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class VisibilityPrefilterTest {

    private static final GroundStation LIEGE = new GroundStation("Liege", 50.6, 5.6, 180.0, 10.0);
    private static final GroundStation QUITO = new GroundStation("Quito", -0.2, -78.5, 2850.0, 10.0);
    private static final GroundStation SVALBARD = new GroundStation("Svalbard", 78.2, 15.4, 500.0, 10.0);

    private static final OmmElements EQUATORIAL_LEO =
            OrekitTestData.orbit(90010, "equatorial 550 km", 15.05, 0.001, 6.0, 0.0, 0.0, 0.0);
    private static final OmmElements POLAR_LEO =
            OrekitTestData.orbit(90011, "sun-synchronous 550 km", 15.05, 0.001, 97.6, 0.0, 0.0, 0.0);
    private static final OmmElements GEOSTATIONARY =
            OrekitTestData.orbit(90012, "geostationary", 1.0027, 0.0003, 0.05, 0.0, 0.0, 0.0);

    @Test
    void issIsVisibleFromLiege() {
        assertTrue(VisibilityPrefilter.mayBeVisible(OrekitTestData.ISS_OMM, LIEGE));
    }

    @Test
    void equatorialSatelliteIsOnlyVisibleNearTheEquator() {
        assertFalse(VisibilityPrefilter.mayBeVisible(EQUATORIAL_LEO, LIEGE));
        assertTrue(VisibilityPrefilter.mayBeVisible(EQUATORIAL_LEO, QUITO));
    }

    @Test
    void polarSatelliteIsVisibleEverywhere() {
        assertTrue(VisibilityPrefilter.mayBeVisible(POLAR_LEO, LIEGE));
        assertTrue(VisibilityPrefilter.mayBeVisible(POLAR_LEO, QUITO));
        assertTrue(VisibilityPrefilter.mayBeVisible(POLAR_LEO, SVALBARD));
    }

    @Test
    void geostationarySatelliteIsNotVisibleNearThePole() {
        assertTrue(VisibilityPrefilter.mayBeVisible(GEOSTATIONARY, LIEGE));
        assertFalse(VisibilityPrefilter.mayBeVisible(GEOSTATIONARY, SVALBARD));
    }

    @Test
    void issIsNotVisibleFromSvalbard() {
        assertFalse(VisibilityPrefilter.mayBeVisible(OrekitTestData.ISS_OMM, SVALBARD));
    }
}
