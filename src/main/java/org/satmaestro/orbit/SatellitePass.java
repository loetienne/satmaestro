package org.satmaestro.orbit;

import java.time.Duration;
import java.time.Instant;

/**
 * One pass of a satellite above a station's minimum elevation.
 *
 * @param aos                acquisition of signal: the satellite rises above the minimum elevation
 * @param tca                time of closest approach: highest elevation of the pass
 * @param los                loss of signal: the satellite sets below the minimum elevation
 * @param startsBeforeWindow the pass was already in progress when the computation window started
 * @param endsAfterWindow    the pass was still in progress when the computation window ended
 */
public record SatellitePass(
        int noradId,
        String satelliteName,
        Instant aos,
        Instant tca,
        Instant los,
        double maxElevationDeg,
        double aosAzimuthDeg,
        double losAzimuthDeg,
        boolean startsBeforeWindow,
        boolean endsAfterWindow) {

    public Duration duration() {
        return Duration.between(aos, los);
    }
}
