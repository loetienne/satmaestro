package org.satmaestro.api;

import java.time.temporal.ChronoUnit;

import org.satmaestro.orbit.SatellitePass;

/** A pass as returned by the API: UTC times to the second, angles rounded to 0.1 degree. */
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
        boolean endsAfterWindow) {

    public static PassResponse from(SatellitePass pass) {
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
                pass.endsAfterWindow());
    }

    private static double round(double degrees) {
        return Math.round(degrees * 10.0) / 10.0;
    }
}
