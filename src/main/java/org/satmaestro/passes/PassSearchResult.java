package org.satmaestro.passes;

import java.time.Instant;
import java.util.List;

import org.satmaestro.orbit.SatellitePass;

/**
 * @param satellitesRequested satellites in the selection (ids, group or default list)
 * @param satellitesComputed  satellites left after ruling out those that can never be seen from the station
 * @param passes              passes of all computed satellites, sorted by start time
 */
public record PassSearchResult(
        Instant from,
        Instant to,
        int satellitesRequested,
        int satellitesComputed,
        List<SatellitePass> passes) {
}
