package org.satmaestro.orbit;

import java.time.Duration;
import java.time.Instant;

/**
 * Tells whether orbital elements are too old for a prediction to be trusted at a given time.
 *
 * <p>The limit depends on the orbit: drag, the main source of error, is strong in low orbit and
 * negligible higher up. This only informs; {@link OrbitCheck} is what discards satellites.
 */
public final class ElementsFreshness {

    private final Duration lowOrbitLimit;
    private final Duration otherOrbitsLimit;
    private final double lowOrbitMinRevsPerDay;

    /**
     * @param lowOrbitLimit         age beyond which the elements of a low orbit are stale
     * @param otherOrbitsLimit      age beyond which the elements of any other orbit are stale
     * @param lowOrbitMinRevsPerDay an orbit is low if it makes more revolutions per day than this
     */
    public ElementsFreshness(Duration lowOrbitLimit, Duration otherOrbitsLimit, double lowOrbitMinRevsPerDay) {
        if (!lowOrbitLimit.isPositive() || !otherOrbitsLimit.isPositive()) {
            throw new IllegalArgumentException("the age limits of orbital elements must be positive");
        }
        if (!(lowOrbitMinRevsPerDay > 0.0) || Double.isInfinite(lowOrbitMinRevsPerDay)) {
            throw new IllegalArgumentException("the revolutions per day of a low orbit must be positive");
        }
        this.lowOrbitLimit = lowOrbitLimit;
        this.otherOrbitsLimit = otherOrbitsLimit;
        this.lowOrbitMinRevsPerDay = lowOrbitMinRevsPerDay;
    }

    /** Whether the elements are older than their limit at this time; also true if their epoch is unreadable. */
    public boolean isStale(OmmElements elements, Instant at) {
        Duration limit = elements.meanMotionRevPerDay() > lowOrbitMinRevsPerDay ? lowOrbitLimit : otherOrbitsLimit;
        return elements.epochInstant()
                .map(epoch -> Duration.between(epoch, at).compareTo(limit) > 0)
                .orElse(true);
    }
}
