package org.satmaestro.passes;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;
import org.orekit.errors.OrekitException;
import org.orekit.propagation.analytical.tle.TLE;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.time.UTCScale;
import org.satmaestro.orbit.ElementsFreshness;
import org.satmaestro.orbit.GroundStation;
import org.satmaestro.orbit.OmmElements;
import org.satmaestro.orbit.OrbitCheck;
import org.satmaestro.orbit.OrbitalElementsSource;
import org.satmaestro.orbit.PassCalculator;
import org.satmaestro.orbit.SatelliteGroups;
import org.satmaestro.orbit.SatellitePass;
import org.satmaestro.orbit.TleFactory;
import org.satmaestro.orbit.VisibilityPrefilter;

/**
 * Finds the passes of a set of satellites above one station.
 *
 * <p>The set is either explicit NORAD ids, one CelesTrak group, or, when neither is given, the
 * default list of the elements source (with SatNOGS DB: the satellites that have an active
 * transmitter).
 * Satellites that can never be seen from the station are dropped before any propagation. The
 * others are handled in parallel: those whose orbit is invalid over the window are discarded with
 * a warning ({@link OrbitCheck}), and the passes of the rest are computed.
 */
public class PassService {

    public static final Duration MAX_WINDOW = Duration.ofHours(72);

    /** A real satellite goes round the Earth at most about 16 times a day, so it cannot pass more often. */
    private static final int SUSPICIOUS_PASSES_PER_DAY = 30;

    private static final Logger LOG = Logger.getLogger(PassService.class.getName());

    private final OrbitalElementsSource elements;
    private final SatelliteGroups groups;
    private final PassCalculator calculator;
    private final OrbitCheck orbitCheck;
    private final ElementsFreshness freshness;
    private final long maxSatelliteHours;

    /**
     * @param elements          default list and satellites by id
     * @param groups            named groups (CelesTrak), asked for explicitly
     * @param orbitCheck        discards satellites whose orbit is invalid over the window
     * @param freshness         flags passes computed from elements that are too old; removes nothing
     * @param maxSatelliteHours provisional budget of one request: satellites computed times hours of
     *                          window; until the v0.2 batch precomputes passes
     */
    public PassService(
            OrbitalElementsSource elements,
            SatelliteGroups groups,
            PassCalculator calculator,
            OrbitCheck orbitCheck,
            ElementsFreshness freshness,
            long maxSatelliteHours) {
        if (maxSatelliteHours <= 0) {
            throw new IllegalArgumentException("the satellite-hours budget must be positive");
        }
        this.elements = elements;
        this.groups = groups;
        this.calculator = calculator;
        this.orbitCheck = orbitCheck;
        this.freshness = freshness;
        this.maxSatelliteHours = maxSatelliteHours;
    }

    /**
     * @param noradIds satellites to include, or null/empty
     * @param group    a CelesTrak group, or null; with neither ids nor group, the default list is used.
     *                 Groups are a CelesTrak notion: they are served by CelesTrak whatever the source
     * @throws IllegalArgumentException for a bad selection or window, or beyond the satellite-hours budget
     */
    public PassSearchResult findPasses(
            GroundStation station, List<Integer> noradIds, String group, Instant from, Duration window) {
        if (window.isNegative() || window.isZero() || window.compareTo(MAX_WINDOW) > 0) {
            throw new IllegalArgumentException(
                    "the window must be positive and at most " + MAX_WINDOW.toHours() + " hours");
        }
        List<OmmElements> requested = select(noradIds, group);
        List<OmmElements> reachable = requested.stream()
                .filter(satellite -> VisibilityPrefilter.mayBeVisible(satellite, station))
                .toList();
        checkBudget(reachable.size(), window);

        UTCScale utc = TimeScalesFactory.getUTC();
        AbsoluteDate start = new AbsoluteDate(from, utc);
        AbsoluteDate end = start.shiftedBy(window.toMillis() / 1000.0);

        // Each satellite is independent: spread them over the available cores.
        List<SatelliteResult> computed = reachable.parallelStream()
                .flatMap(satellite -> compute(satellite, station, start, end, utc).stream())
                .toList();
        List<SatellitePass> passes = computed.stream()
                .flatMap(result -> result.passes().stream())
                .sorted(Comparator.comparing(SatellitePass::aos).thenComparingInt(SatellitePass::noradId))
                .toList();

        Map<Integer, OmmElements> used = new HashMap<>();
        Set<SatellitePass> stale = new HashSet<>();
        for (SatelliteResult result : computed) {
            used.put(result.satellite().noradId(), result.satellite());
            result.passes().stream()
                    .filter(pass -> freshness.isStale(result.satellite(), pass.aos()))
                    .forEach(stale::add);
            if (tooManyPasses(result.passes().size(), window)) {
                LOG.warning("NORAD " + result.satellite().noradId() + " ("
                        + result.satellite().name() + ") has "
                        + result.passes().size() + " passes in " + window.toHours() + " hours, more than "
                        + SUSPICIOUS_PASSES_PER_DAY + " a day: its orbit is probably wrong");
            }
        }
        Instant oldestDownload = requested.stream()
                .map(OmmElements::retrievedAt)
                .filter(Objects::nonNull)
                .min(Comparator.naturalOrder())
                .orElse(null);
        return new PassSearchResult(
                from,
                from.plus(window),
                requested.size(),
                computed.size(),
                reachable.size() - computed.size(),
                oldestDownload,
                passes,
                stale,
                used);
    }

    /**
     * Provisional rule (until the v0.2 batch): computing time grows with satellites times hours, so a
     * request may not exceed the satellite-hours budget.
     */
    private void checkBudget(int satellites, Duration window) {
        double hours = window.toMillis() / 3_600_000.0;
        double satelliteHours = satellites * hours;
        if (satelliteHours <= maxSatelliteHours) {
            return;
        }
        long maxHours = maxSatelliteHours / satellites;
        String advice = maxHours >= 1
                ? "shorten the window ('hours' at most " + maxHours
                        + " for these satellites) or choose fewer satellites"
                : "choose fewer satellites";
        throw new IllegalArgumentException(String.format(
                Locale.ROOT,
                "this request would compute %d satellites over %s hours (%,.0f satellite-hours), more than the"
                        + " budget of %,d satellite-hours: %s with 'norad' or 'group'",
                satellites,
                hours == Math.rint(hours) ? Long.toString((long) hours) : String.format(Locale.ROOT, "%.1f", hours),
                satelliteHours,
                maxSatelliteHours,
                advice));
    }

    /** Windows shorter than a day are judged as a day: two passes in two hours are normal. */
    static boolean tooManyPasses(int passes, Duration window) {
        double days = Math.max(1.0, window.toMillis() / 86_400_000.0);
        return passes > SUSPICIOUS_PASSES_PER_DAY * days;
    }

    private record SatelliteResult(OmmElements satellite, List<SatellitePass> passes) {}

    /** The passes of one satellite, or empty if it is discarded because its orbit is invalid. */
    private Optional<SatelliteResult> compute(
            OmmElements satellite, GroundStation station, AbsoluteDate start, AbsoluteDate end, UTCScale utc) {
        try {
            TLE tle = TleFactory.fromOmm(satellite, utc);
            Optional<String> problem = orbitCheck.findProblem(tle, start, end);
            if (problem.isPresent()) {
                return discard(satellite, problem.get());
            }
            return Optional.of(new SatelliteResult(
                    satellite, calculator.computePasses(tle, satellite.name(), station, start, end)));
        } catch (OrekitException | IllegalArgumentException e) {
            // One bad element set (decayed object, odd epoch) must not break the whole answer.
            return discard(satellite, e.getMessage());
        }
    }

    private static Optional<SatelliteResult> discard(OmmElements satellite, String reason) {
        LOG.warning("discarding NORAD " + satellite.noradId() + " (" + satellite.name() + "), invalid orbit: " + reason
                + " (elements of " + satellite.epoch() + ")");
        return Optional.empty();
    }

    private List<OmmElements> select(List<Integer> noradIds, String group) {
        boolean byId = noradIds != null && !noradIds.isEmpty();
        boolean byGroup = group != null && !group.isBlank();
        if (byId && byGroup) {
            throw new IllegalArgumentException("give NORAD ids or a group, not both");
        }
        if (byGroup) {
            return groups.group(group.trim());
        }
        if (byId) {
            List<OmmElements> found = new ArrayList<>();
            for (Integer id : noradIds.stream().distinct().toList()) {
                found.add(elements.satellite(id)
                        .orElseThrow(() -> new IllegalArgumentException("unknown NORAD id " + id)));
            }
            return found;
        }
        return elements.defaultSatellites();
    }
}
