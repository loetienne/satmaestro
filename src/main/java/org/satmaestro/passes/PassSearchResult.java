package org.satmaestro.passes;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.satmaestro.orbit.OmmElements;
import org.satmaestro.orbit.SatellitePass;

/**
 * @param satellitesRequested satellites in the selection (ids, group or default list)
 * @param satellitesComputed  satellites whose passes were computed: those left after ruling out the ones that can
 *                            never be seen from the station and the ones whose orbit is invalid
 * @param satellitesInvalidOrbit satellites discarded because SGP4 gives no believable orbit for them
 *                            over the window (re-entered, or elements too old)
 * @param elementsDownloadedAt when the oldest element set of the selection was downloaded, or null
 *                            if the selection is empty
 * @param passes              passes of all computed satellites, sorted by start time
 * @param passesWithStaleElements those of the passes whose elements were too old at their start
 * @param elementsUsed        for each computed satellite (NORAD id), the element set used
 */
public record PassSearchResult(
        Instant from,
        Instant to,
        int satellitesRequested,
        int satellitesComputed,
        int satellitesInvalidOrbit,
        Instant elementsDownloadedAt,
        List<SatellitePass> passes,
        Set<SatellitePass> passesWithStaleElements,
        Map<Integer, OmmElements> elementsUsed) {

    public PassSearchResult {
        passes = List.copyOf(passes);
        passesWithStaleElements = Set.copyOf(passesWithStaleElements);
        elementsUsed = Map.copyOf(elementsUsed);
    }

    /** The element set behind a pass, or null if unknown. */
    public OmmElements elementsOf(SatellitePass pass) {
        return elementsUsed.get(pass.noradId());
    }

    /** Whether the elements behind a pass were too old at its start; its times may then be wrong. */
    public boolean hasStaleElements(SatellitePass pass) {
        return passesWithStaleElements.contains(pass);
    }
}
