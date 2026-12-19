package org.satmaestro.orbit;

import java.util.List;

/**
 * Named lists of satellites, a CelesTrak notion ({@code amateur}, {@code weather}, {@code stations}...).
 * Asking for a group is an explicit choice of CelesTrak, whatever the configured source.
 */
public interface SatelliteGroups {

    /** All satellites of a named group. */
    List<OmmElements> group(String group);
}
