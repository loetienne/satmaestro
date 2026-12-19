package org.satmaestro.api;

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
 * @param staleElements  true if those elements were too old for their kind of orbit at the start of the
 *                       pass, so that its times may be wrong (ADR 0008)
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
        String elementsEpoch,
        boolean staleElements) {

    public static PassResponse from(SatellitePass pass, OmmElements elements, boolean staleElements) {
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
                elements == null
                        ? null
                        : elements.epochInstant()
                                .map(epoch ->
                                        epoch.truncatedTo(ChronoUnit.SECONDS).toString())
                                .orElse(null),
                staleElements);
    }

    private static double round(double degrees) {
        return Math.round(degrees * 10.0) / 10.0;
    }
}
