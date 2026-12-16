package org.satmaestro.orbit;

/**
 * A ground station seen from Orekit: geodetic position on the WGS84 ellipsoid and the lowest
 * elevation at which it can track a satellite.
 */
public record GroundStation(
        String name,
        double latitudeDeg,
        double longitudeDeg,
        double altitudeMeters,
        double minElevationDeg) {

    public GroundStation {
        if (latitudeDeg < -90 || latitudeDeg > 90) {
            throw new IllegalArgumentException("latitude must be between -90 and 90 degrees");
        }
        if (longitudeDeg < -180 || longitudeDeg > 180) {
            throw new IllegalArgumentException("longitude must be between -180 and 180 degrees");
        }
        if (minElevationDeg < 0 || minElevationDeg >= 90) {
            throw new IllegalArgumentException("minimum elevation must be between 0 and 90 degrees");
        }
        if (name == null || name.isBlank()) {
            name = "station";
        }
    }
}
