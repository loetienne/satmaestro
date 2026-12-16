package org.satmaestro.orbit;

/**
 * Mean orbital elements of one satellite in the CCSDS OMM layout used by CelesTrak.
 *
 * <p>Units follow the OMM conventions: angles in degrees, mean motion in revolutions per day,
 * {@code meanMotionDot} and {@code meanMotionDdot} exactly as published (first derivative / 2,
 * second derivative / 6), {@code bstar} in inverse Earth radii.
 *
 * @param noradId        NORAD catalogue number
 * @param name           object name
 * @param objectId       international designator, for example {@code 1998-067A}
 * @param epoch          epoch in UTC, ISO-8601 without zone, for example {@code 2008-09-20T12:25:40.104192}
 * @param classification classification letter, usually {@code U}
 * @param ephemerisType  ephemeris type, 0 for SGP4
 * @param elementSetNo   element set number
 * @param revAtEpoch     revolution number at epoch
 */
public record OmmElements(
        int noradId,
        String name,
        String objectId,
        String epoch,
        double meanMotionRevPerDay,
        double eccentricity,
        double inclinationDeg,
        double raanDeg,
        double argPerigeeDeg,
        double meanAnomalyDeg,
        double bstar,
        double meanMotionDot,
        double meanMotionDdot,
        char classification,
        int ephemerisType,
        int elementSetNo,
        int revAtEpoch) {
}
