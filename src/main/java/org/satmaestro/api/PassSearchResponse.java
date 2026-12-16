package org.satmaestro.api;

import java.time.temporal.ChronoUnit;
import java.util.List;

import org.satmaestro.passes.PassSearchResult;

/**
 * @param satellitesRequested satellites in the selection (ids, group or default list)
 * @param satellitesComputed  satellites that can be seen from the station at all, and were computed
 */
public record PassSearchResponse(
        String from,
        String to,
        int satellitesRequested,
        int satellitesComputed,
        List<PassResponse> passes) {

    public static PassSearchResponse from(PassSearchResult result) {
        return new PassSearchResponse(
                result.from().truncatedTo(ChronoUnit.SECONDS).toString(),
                result.to().truncatedTo(ChronoUnit.SECONDS).toString(),
                result.satellitesRequested(),
                result.satellitesComputed(),
                result.passes().stream().map(PassResponse::from).toList());
    }
}
