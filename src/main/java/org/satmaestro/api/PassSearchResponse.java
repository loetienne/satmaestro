package org.satmaestro.api;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.satmaestro.passes.PassSearchResult;

/**
 * @param satellitesRequested  satellites in the selection (ids, group or default list)
 * @param satellitesComputed   satellites that can be seen from the station at all, and were computed
 * @param satellitesInvalidOrbit satellites discarded because their orbit is invalid over the window
 *                             (re-entered, or elements too old); not counted in satellitesComputed
 * @param passesWithStaleElements passes whose {@code staleElements} is true
 * @param elementsDownloadedAt when SatMaestro downloaded the orbital elements used (the oldest, if
 *                             they come from several downloads); null for an empty selection
 * @param elementsAgeHours     age of that download when the answer was made, to 0.1 hour; beyond the
 *                             configured maximum age the API answers 503 instead
 */
public record PassSearchResponse(
        String from,
        String to,
        int satellitesRequested,
        int satellitesComputed,
        int satellitesInvalidOrbit,
        int passesWithStaleElements,
        String elementsDownloadedAt,
        Double elementsAgeHours,
        List<PassResponse> passes) {

    public static PassSearchResponse from(PassSearchResult result, Instant now) {
        Instant downloadedAt = result.elementsDownloadedAt();
        return new PassSearchResponse(
                result.from().truncatedTo(ChronoUnit.SECONDS).toString(),
                result.to().truncatedTo(ChronoUnit.SECONDS).toString(),
                result.satellitesRequested(),
                result.satellitesComputed(),
                result.satellitesInvalidOrbit(),
                result.passesWithStaleElements().size(),
                downloadedAt == null
                        ? null
                        : downloadedAt.truncatedTo(ChronoUnit.SECONDS).toString(),
                downloadedAt == null ? null : hoursBetween(downloadedAt, now),
                result.passes().stream()
                        .map(pass -> PassResponse.from(pass, result.elementsOf(pass), result.hasStaleElements(pass)))
                        .toList());
    }

    private static double hoursBetween(Instant start, Instant end) {
        return Math.round(Duration.between(start, end).toMillis() / 360_000.0) / 10.0;
    }
}
