package org.satmaestro.orbit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.orekit.bodies.GeodeticPoint;
import org.orekit.bodies.OneAxisEllipsoid;
import org.orekit.frames.Frame;
import org.orekit.frames.FramesFactory;
import org.orekit.frames.TopocentricFrame;
import org.orekit.propagation.Propagator;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.analytical.tle.TLE;
import org.orekit.propagation.analytical.tle.TLEPropagator;
import org.orekit.propagation.events.ElevationDetector;
import org.orekit.propagation.events.ElevationExtremumDetector;
import org.orekit.propagation.events.EventDetector;
import org.orekit.propagation.events.EventsLogger;
import org.orekit.propagation.events.handlers.ContinueOnEvent;
import org.orekit.propagation.events.intervals.AdaptableInterval;
import org.orekit.propagation.events.intervals.ElevationDetectionAdaptableIntervalFactory;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;
import org.orekit.utils.IERSConventions;

/**
 * Computes the passes of a satellite above a ground station with Orekit.
 *
 * <p>Each call builds its own SGP4 propagator and topocentric frame, so one instance can be
 * shared between threads once {@link OrekitData#load} has run.
 */
public class PassCalculator {

    /**
     * Step between two checks of the elevation when the satellite is close to the minimum
     * elevation; passes shorter than this may be missed.
     */
    private static final double FINE_CHECK_SECONDS = 10.0;
    /** Precision on event dates. */
    private static final double THRESHOLD_SECONDS = 1.0e-3;

    private final OneAxisEllipsoid earth;
    private final boolean adaptiveStep;

    public PassCalculator() {
        this(true);
    }

    /**
     * @param adaptiveStep if true, the satellite is checked every {@value #FINE_CHECK_SECONDS} s only
     *                     when its elevation is near the minimum; far from it, Orekit computes the
     *                     longest step that cannot miss a crossing. If false, the fine step is used
     *                     everywhere (slower, kept to check that both give the same passes).
     */
    PassCalculator(boolean adaptiveStep) {
        this.earth = wgs84Earth();
        this.adaptiveStep = adaptiveStep;
    }

    /** The Earth's shape (WGS84), turning with the Earth. */
    static OneAxisEllipsoid wgs84Earth() {
        Frame itrf = FramesFactory.getITRF(IERSConventions.IERS_2010, true);
        return new OneAxisEllipsoid(Constants.WGS84_EARTH_EQUATORIAL_RADIUS, Constants.WGS84_EARTH_FLATTENING, itrf);
    }

    public List<SatellitePass> computePasses(
            TLE tle, String satelliteName, GroundStation station, AbsoluteDate start, AbsoluteDate end) {
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("the end of the window must be after its start");
        }
        TopocentricFrame topo = new TopocentricFrame(
                earth,
                new GeodeticPoint(
                        Math.toRadians(station.latitudeDeg()),
                        Math.toRadians(station.longitudeDeg()),
                        station.altitudeMeters()),
                station.name());
        double minElevation = Math.toRadians(station.minElevationDeg());

        AdaptableInterval checkInterval = adaptiveStep
                // Fine checks between 5 degrees below and 15 degrees above the minimum elevation
                // (Orekit's default band around the horizon, moved to the station's minimum).
                ? ElevationDetectionAdaptableIntervalFactory.getAdaptableInterval(
                        topo,
                        minElevation + ElevationDetectionAdaptableIntervalFactory.DEFAULT_ELEVATION_SWITCH_INF,
                        minElevation + ElevationDetectionAdaptableIntervalFactory.DEFAULT_ELEVATION_SWITCH_SUP,
                        FINE_CHECK_SECONDS)
                : AdaptableInterval.of(FINE_CHECK_SECONDS);

        EventDetector visibility = new ElevationDetector(checkInterval, THRESHOLD_SECONDS, topo)
                .withConstantElevation(minElevation)
                .withHandler(new ContinueOnEvent());
        EventDetector culmination = new ElevationExtremumDetector(topo)
                .withMaxCheck(checkInterval)
                .withThreshold(THRESHOLD_SECONDS)
                .withHandler(new ContinueOnEvent());

        Propagator propagator = TLEPropagator.selectExtrapolator(tle);
        // State at the start of the window, computed before any detector is attached so that
        // events between the TLE epoch and the window are not logged.
        SpacecraftState first = propagator.propagate(start);

        EventsLogger logger = new EventsLogger();
        propagator.addEventDetector(logger.monitorDetector(visibility));
        propagator.addEventDetector(logger.monitorDetector(culmination));
        SpacecraftState last = propagator.propagate(start, end);

        List<EventsLogger.LoggedEvent> events = new ArrayList<>(logger.getLoggedEvents());
        events.sort(Comparator.comparing(EventsLogger.LoggedEvent::getDate));

        List<SatellitePass> passes = new ArrayList<>();
        PassBuilder current = null;
        if (elevation(topo, first) >= minElevation) {
            current = new PassBuilder(first, topo, true);
        }
        for (EventsLogger.LoggedEvent event : events) {
            SpacecraftState state = event.getState();
            if (event.getEventDetector() == visibility) {
                if (event.isIncreasing()) {
                    current = new PassBuilder(state, topo, false);
                } else if (current != null) {
                    passes.add(current.close(state, false, tle.getSatelliteNumber(), satelliteName));
                    current = null;
                }
            } else if (current != null && !event.isIncreasing()) {
                // Elevation rate going from positive to negative: a culmination.
                current.culminate(state);
            }
        }
        if (current != null) {
            passes.add(current.close(last, true, tle.getSatelliteNumber(), satelliteName));
        }
        return passes;
    }

    private static double elevation(TopocentricFrame topo, SpacecraftState state) {
        Vector3D position = state.getPVCoordinates().getPosition();
        return topo.getElevation(position, state.getFrame(), state.getDate());
    }

    private static double azimuthDeg(TopocentricFrame topo, SpacecraftState state) {
        Vector3D position = state.getPVCoordinates().getPosition();
        return Math.toDegrees(topo.getAzimuth(position, state.getFrame(), state.getDate()));
    }

    private static final class PassBuilder {
        private final TopocentricFrame topo;
        private final SpacecraftState aos;
        private final boolean startsBeforeWindow;
        private SpacecraftState highest;
        private double highestElevation;

        PassBuilder(SpacecraftState aos, TopocentricFrame topo, boolean startsBeforeWindow) {
            this.topo = topo;
            this.aos = aos;
            this.startsBeforeWindow = startsBeforeWindow;
            this.highest = aos;
            this.highestElevation = elevation(topo, aos);
        }

        void culminate(SpacecraftState state) {
            double candidate = elevation(topo, state);
            if (candidate > highestElevation) {
                highest = state;
                highestElevation = candidate;
            }
        }

        SatellitePass close(SpacecraftState los, boolean endsAfterWindow, int noradId, String name) {
            // A pass cut by the window may have its highest point at one of its ends.
            culminate(los);
            AbsoluteDate aosDate = aos.getDate();
            return new SatellitePass(
                    noradId,
                    name,
                    aosDate.toInstant(),
                    highest.getDate().toInstant(),
                    los.getDate().toInstant(),
                    Math.toDegrees(highestElevation),
                    azimuthDeg(topo, aos),
                    azimuthDeg(topo, los),
                    startsBeforeWindow,
                    endsAfterWindow);
        }
    }
}
