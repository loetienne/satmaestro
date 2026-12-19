package org.satmaestro.orbit;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.orekit.propagation.analytical.tle.TLE;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScale;

/**
 * Builds an Orekit {@link TLE} from OMM elements, so that satellites are propagated with SGP4
 * without going through the two-line text format (which cannot hold 6-digit catalogue numbers).
 */
public final class TleFactory {

    private static final double SECONDS_PER_DAY = 86_400.0;
    private static final Pattern OBJECT_ID = Pattern.compile("^(\\d{4})-(\\d{3})([A-Z]{0,3})$");

    private TleFactory() {}

    public static TLE fromOmm(OmmElements omm, TimeScale utc) {
        AbsoluteDate epoch = new AbsoluteDate(omm.epoch(), utc);

        // Same unit conversions as Orekit applies when it parses the two-line format.
        double meanMotion = omm.meanMotionRevPerDay() * 2.0 * Math.PI / SECONDS_PER_DAY;
        double meanMotionFirstDerivative = omm.meanMotionDot() * Math.PI / 1.86624e9;
        double meanMotionSecondDerivative = omm.meanMotionDdot() * Math.PI / 5.3747712e13;

        int launchYear = 0;
        int launchNumber = 0;
        String launchPiece = "";
        Matcher matcher =
                OBJECT_ID.matcher(omm.objectId() == null ? "" : omm.objectId().trim());
        if (matcher.matches()) {
            launchYear = Integer.parseInt(matcher.group(1));
            launchNumber = Integer.parseInt(matcher.group(2));
            launchPiece = matcher.group(3);
        }

        return new TLE(
                omm.noradId(),
                omm.classification(),
                launchYear,
                launchNumber,
                launchPiece,
                omm.ephemerisType(),
                omm.elementSetNo(),
                epoch,
                meanMotion,
                meanMotionFirstDerivative,
                meanMotionSecondDerivative,
                omm.eccentricity(),
                Math.toRadians(omm.inclinationDeg()),
                Math.toRadians(omm.argPerigeeDeg()),
                Math.toRadians(omm.raanDeg()),
                Math.toRadians(omm.meanAnomalyDeg()),
                omm.revAtEpoch(),
                omm.bstar(),
                utc);
    }
}
