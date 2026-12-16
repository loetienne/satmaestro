package org.satmaestro.passes;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.orekit.errors.OrekitException;
import org.orekit.propagation.analytical.tle.TLE;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.time.UTCScale;
import org.satmaestro.orbit.GroundStation;
import org.satmaestro.orbit.OmmElements;
import org.satmaestro.orbit.OrbitalElementsSource;
import org.satmaestro.orbit.PassCalculator;
import org.satmaestro.orbit.SatellitePass;
import org.satmaestro.orbit.TleFactory;
import org.satmaestro.orbit.VisibilityPrefilter;

/**
 * Finds the passes of a set of satellites above one station.
 *
 * <p>The set is either explicit NORAD ids, one CelesTrak group, or, when neither is given, the
 * default list (by default CelesTrak's "satnogs" group: satellites with known transmitters).
 * Satellites that can never be seen from the station are dropped before any propagation, and
 * the others are computed in parallel.
 */
public class PassService {

    public static final Duration MAX_WINDOW = Duration.ofHours(72);
    /** Upper bound on satellites actually computed in one request. */
    public static final int MAX_SATELLITES = 1500;

    private static final Logger LOG = Logger.getLogger(PassService.class.getName());

    private final OrbitalElementsSource elements;
    private final PassCalculator calculator;
    private final List<String> defaultGroups;

    public PassService(OrbitalElementsSource elements, PassCalculator calculator, List<String> defaultGroups) {
        if (defaultGroups == null || defaultGroups.isEmpty()) {
            throw new IllegalArgumentException("at least one default group is needed");
        }
        this.elements = elements;
        this.calculator = calculator;
        this.defaultGroups = List.copyOf(defaultGroups);
    }

    /**
     * @param noradIds satellites to include, or null/empty
     * @param group    a CelesTrak group, or null; with neither ids nor group, the default list is used
     */
    public PassSearchResult findPasses(GroundStation station, List<Integer> noradIds, String group,
                                       Instant from, Duration window) {
        if (window.isNegative() || window.isZero() || window.compareTo(MAX_WINDOW) > 0) {
            throw new IllegalArgumentException(
                    "the window must be positive and at most " + MAX_WINDOW.toHours() + " hours");
        }
        List<OmmElements> requested = select(noradIds, group);
        List<OmmElements> reachable = requested.stream()
                .filter(satellite -> VisibilityPrefilter.mayBeVisible(satellite, station))
                .toList();
        if (reachable.size() > MAX_SATELLITES) {
            throw new IllegalArgumentException("too many satellites (" + reachable.size()
                    + "), the limit is " + MAX_SATELLITES + " per request");
        }

        UTCScale utc = TimeScalesFactory.getUTC();
        AbsoluteDate start = new AbsoluteDate(from, utc);
        AbsoluteDate end = start.shiftedBy(window.toMillis() / 1000.0);

        // Each satellite is independent: spread them over the available cores.
        List<SatellitePass> passes = reachable.parallelStream()
                .flatMap(satellite -> passesOf(satellite, station, start, end, utc).stream())
                .sorted(Comparator.comparing(SatellitePass::aos).thenComparingInt(SatellitePass::noradId))
                .toList();

        return new PassSearchResult(from, from.plus(window), requested.size(), reachable.size(), passes);
    }

    private List<SatellitePass> passesOf(OmmElements satellite, GroundStation station,
                                         AbsoluteDate start, AbsoluteDate end, UTCScale utc) {
        try {
            TLE tle = TleFactory.fromOmm(satellite, utc);
            return calculator.computePasses(tle, satellite.name(), station, start, end);
        } catch (OrekitException | IllegalArgumentException e) {
            // One bad element set (decayed object, odd epoch) must not break the whole answer.
            LOG.log(Level.WARNING, "skipping NORAD " + satellite.noradId() + ": " + e.getMessage());
            return List.of();
        }
    }

    private List<OmmElements> select(List<Integer> noradIds, String group) {
        boolean byId = noradIds != null && !noradIds.isEmpty();
        boolean byGroup = group != null && !group.isBlank();
        if (byId && byGroup) {
            throw new IllegalArgumentException("give NORAD ids or a group, not both");
        }
        if (byGroup) {
            return elements.group(group.trim());
        }
        if (byId) {
            List<OmmElements> found = new ArrayList<>();
            for (Integer id : noradIds.stream().distinct().toList()) {
                found.add(elements.satellite(id).orElseThrow(
                        () -> new IllegalArgumentException("unknown NORAD id " + id)));
            }
            return found;
        }
        // Default list: several groups may share satellites, keep each one once.
        Map<Integer, OmmElements> merged = new LinkedHashMap<>();
        for (String defaultGroup : defaultGroups) {
            for (OmmElements satellite : elements.group(defaultGroup)) {
                merged.putIfAbsent(satellite.noradId(), satellite);
            }
        }
        return List.copyOf(merged.values());
    }
}
