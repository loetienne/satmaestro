package org.satmaestro.orbit;

/**
 * Cheap test that rules out satellites whose orbit can never bring them above a station's
 * minimum elevation, before any propagation is done.
 *
 * <p>A satellite never flies over latitudes higher than its inclination (or 180 degrees minus
 * its inclination for retrograde orbits). From the highest point of its orbit, a station sees it
 * above elevation {@code e} only within an Earth central angle
 * {@code acos(R cos e / r) - e}. If the station's latitude is beyond the sum of the two, the
 * satellite can never be seen. Longitude is not considered, so a geostationary satellite on the
 * other side of the Earth passes the test and simply gets no passes.
 *
 * <p>The test is deliberately generous (polar Earth radius, apogee altitude, 2 degree margin):
 * a satellite wrongly kept costs a little time, a satellite wrongly dropped is a missed pass.
 */
public final class VisibilityPrefilter {

    private static final double EARTH_MU = 3.986004418e14;
    private static final double EARTH_POLAR_RADIUS_M = 6_356_752.3;
    private static final double MARGIN_DEG = 2.0;

    private VisibilityPrefilter() {
    }

    public static boolean mayBeVisible(OmmElements satellite, GroundStation station) {
        double meanMotion = satellite.meanMotionRevPerDay() * 2.0 * Math.PI / 86_400.0;
        if (meanMotion <= 0.0) {
            return true; // unusable elements: let the propagator decide
        }
        double semiMajorAxis = Math.cbrt(EARTH_MU / (meanMotion * meanMotion));
        double apogeeRadius = semiMajorAxis * (1.0 + satellite.eccentricity());
        double minElevation = Math.toRadians(station.minElevationDeg());

        double ratio = EARTH_POLAR_RADIUS_M * Math.cos(minElevation) / apogeeRadius;
        if (ratio >= 1.0) {
            return false; // below the surface: decayed or corrupt elements
        }
        double reachDeg = Math.toDegrees(Math.acos(ratio) - minElevation);
        double inclination = satellite.inclinationDeg();
        double highestLatitudeDeg = Math.min(inclination, 180.0 - inclination);

        return Math.abs(station.latitudeDeg()) <= highestLatitudeDeg + reachDeg + MARGIN_DEG;
    }
}
