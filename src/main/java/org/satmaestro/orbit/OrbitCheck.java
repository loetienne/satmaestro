package org.satmaestro.orbit;

import java.util.Locale;
import java.util.Optional;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.orekit.bodies.OneAxisEllipsoid;
import org.orekit.errors.OrekitException;
import org.orekit.frames.Frame;
import org.orekit.propagation.analytical.tle.TLE;
import org.orekit.propagation.analytical.tle.TLEPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;

/**
 * Tells whether SGP4 still gives a believable orbit over a time window, before passes are computed.
 *
 * <p>SGP4 extrapolates drag with a polynomial of the time since the epoch. Far from the epoch (or
 * for a satellite about to re-enter) the result stops making sense without any error: the satellite
 * sinks below the ground, or is thrown millions of kilometres away. Both are checked at the start
 * and at the end of the window:
 *
 * <ul>
 *   <li>altitude under the minimum: the satellite has re-entered, or the model has collapsed;
 *   <li>distance to the Earth's centre over {@value #MAX_APOGEE_RATIO} times the apogee of the
 *       elements: drag only brings a satellite down, so the model has diverged.
 * </ul>
 */
public final class OrbitCheck {

    /** Generous on purpose: natural perturbations move an apogee by far less than this. */
    private static final double MAX_APOGEE_RATIO = 2.0;

    private final double minAltitudeKm;
    private final OneAxisEllipsoid earth;

    /**
     * Needs {@link OrekitData#load} to have run.
     *
     * @param minAltitudeKm altitude under which a satellite cannot stay in orbit
     */
    public OrbitCheck(double minAltitudeKm) {
        if (!(minAltitudeKm >= 0.0) || Double.isInfinite(minAltitudeKm)) {
            throw new IllegalArgumentException("the minimum altitude must be zero or more");
        }
        this.minAltitudeKm = minAltitudeKm;
        this.earth = PassCalculator.wgs84Earth();
    }

    /** Why the orbit cannot be used over this window, or empty if it can. */
    public Optional<String> findProblem(TLE tle, AbsoluteDate start, AbsoluteDate end) {
        try {
            TLEPropagator propagator = TLEPropagator.selectExtrapolator(tle);
            return problemAt(propagator, start, "start").or(() -> problemAt(propagator, end, "end"));
        } catch (OrekitException e) {
            return Optional.of("SGP4 failed: " + e.getMessage());
        }
    }

    private Optional<String> problemAt(TLEPropagator propagator, AbsoluteDate date, String moment) {
        Frame frame = propagator.getFrame();
        Vector3D position = propagator.getPVCoordinates(date, frame).getPosition();
        double altitudeKm = earth.transform(position, frame, date).getAltitude() / 1000.0;
        if (Double.isNaN(altitudeKm)) {
            // Orekit does not always throw when the SGP4 formulas break down.
            return Optional.of("SGP4 failed: no position at the " + moment + " of the window");
        }
        if (altitudeKm < minAltitudeKm) {
            return Optional.of(String.format(
                    Locale.ROOT,
                    "altitude %.0f km at the %s of the window, under the minimum of %.0f km",
                    altitudeKm,
                    moment,
                    minAltitudeKm));
        }
        double apogeeRadius = apogeeRadius(propagator.getTLE());
        if (position.getNorm() > MAX_APOGEE_RATIO * apogeeRadius) {
            return Optional.of(String.format(
                    Locale.ROOT,
                    "altitude %.0f km at the %s of the window, but the apogee of its elements is at %.0f km",
                    altitudeKm,
                    moment,
                    (apogeeRadius - Constants.WGS84_EARTH_EQUATORIAL_RADIUS) / 1000.0));
        }
        return Optional.empty();
    }

    private static double apogeeRadius(TLE tle) {
        double meanMotion = tle.getMeanMotion();
        double semiMajorAxis = Math.cbrt(Constants.WGS84_EARTH_MU / (meanMotion * meanMotion));
        return semiMajorAxis * (1.0 + tle.getE());
    }
}
