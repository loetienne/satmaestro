package org.satmaestro.api;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import org.satmaestro.orbit.OmmElements;
import org.satmaestro.orbit.SatellitePass;

/**
 * A pass as returned by the API: UTC times to the second, angles rounded to 0.1 degree.
 *
 * @param elementsSource who produced the orbital elements used, for example {@code Space-Track.org}
 *                       (through SatNOGS DB) or {@code CelesTrak} (source celestrak, or a group request)
 * @param elementsEpoch  epoch of those elements, UTC to the second: when the orbit was measured.
 *                       For information only; old epochs mean less accurate predictions
 */
public record PassResponse(
        int noradId,
        String satellite,
        String aos,
        String tca,
        String los,
        double maxElevationDeg,
        double aosAzimuthDeg,
        double losAzimuthDeg,
        long durationSeconds,
        boolean startsBeforeWindow,
        boolean endsAfterWindow,
        String elementsSource,
        String elementsEpoch) {

    public static PassResponse from(SatellitePass pass, OmmElements elements) {
        return new PassResponse(
                pass.noradId(),
                pass.satelliteName(),
                pass.aos().truncatedTo(ChronoUnit.SECONDS).toString(),
                pass.tca().truncatedTo(ChronoUnit.SECONDS).toString(),
                pass.los().truncatedTo(ChronoUnit.SECONDS).toString(),
                round(pass.maxElevationDeg()),
                round(pass.aosAzimuthDeg()),
                round(pass.losAzimuthDeg()),
                pass.duration().toSeconds(),
                pass.startsBeforeWindow(),
                pass.endsAfterWindow(),
                elements == null ? null : elements.source(),
                elements == null ? null : epochUtc(elements.epoch()));
    }

    /** OMM epochs are UTC without a zone, for example {@code 2008-09-20T12:25:40.104192}. */
    private static String epochUtc(String epoch) {
        try {
            return LocalDateTime.parse(epoch)
                    .toInstant(ZoneOffset.UTC)
                    .truncatedTo(ChronoUnit.SECONDS)
                    .toString();
        } catch (DateTimeParseException | NullPointerException e) {
            return null;
        }
    }

    private static double round(double degrees) {
        return Math.round(degrees * 10.0) / 10.0;
    }
}
