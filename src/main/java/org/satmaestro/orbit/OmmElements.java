package org.satmaestro.orbit;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Optional;

/**
 * Mean orbital elements of one satellite in the CCSDS OMM layout used by CelesTrak.
 *
 * <p>Elements read from two-line text (SatNOGS DB) are converted to this layout too, so that the
 * rest of the code handles a single representation whatever the catalogue.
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
 * @param source         who produced the element set, for example {@code Space-Track.org} or {@code CelesTrak}
 * @param retrievedAt    when SatMaestro downloaded the element set from its catalogue; its age is how
 *                       stale the local copy is (the epoch says how old the measurement itself is)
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
        int revAtEpoch,
        String source,
        Instant retrievedAt) {

    /** The epoch as an instant, or empty if it is missing or unreadable. */
    public Optional<Instant> epochInstant() {
        try {
            return Optional.of(LocalDateTime.parse(epoch).toInstant(ZoneOffset.UTC));
        } catch (DateTimeParseException | NullPointerException e) {
            return Optional.empty();
        }
    }
}
