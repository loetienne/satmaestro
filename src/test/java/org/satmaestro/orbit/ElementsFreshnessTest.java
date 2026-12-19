package org.satmaestro.orbit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ElementsFreshnessTest {

    private static final Duration DAYS_30 = Duration.ofDays(30);
    private static final Duration DAYS_90 = Duration.ofDays(90);
    private static final ElementsFreshness FRESHNESS = new ElementsFreshness(DAYS_30, DAYS_90, 11);

    @Test
    void lowOrbitsAreStaleAfterThirtyDays() {
        OmmElements low = orbit(15.5);

        assertThat(FRESHNESS.isStale(low, epochPlus(low, DAYS_30))).isFalse();
        assertThat(FRESHNESS.isStale(low, epochPlus(low, DAYS_30.plusMillis(1))))
                .isTrue();
    }

    @Test
    void otherOrbitsAreStaleAfterNinetyDays() {
        OmmElements geostationary = orbit(1.0027);

        assertThat(FRESHNESS.isStale(geostationary, epochPlus(geostationary, DAYS_90)))
                .isFalse();
        assertThat(FRESHNESS.isStale(geostationary, epochPlus(geostationary, DAYS_90.plusMillis(1))))
                .isTrue();
    }

    @Test
    void anOrbitIsLowAboveElevenRevolutionsPerDay() {
        Duration between = Duration.ofDays(60);

        assertThat(FRESHNESS.isStale(orbit(11.0), epochPlus(orbit(11.0), between)))
                .isFalse();
        assertThat(FRESHNESS.isStale(orbit(11.01), epochPlus(orbit(11.01), between)))
                .isTrue();
    }

    @Test
    void theLimitsAreConfigurable() {
        ElementsFreshness strict = new ElementsFreshness(Duration.ofDays(5), Duration.ofDays(10), 2);
        OmmElements gps = orbit(2.0056);

        assertThat(strict.isStale(gps, epochPlus(gps, Duration.ofDays(6)))).isTrue();
        assertThat(FRESHNESS.isStale(gps, epochPlus(gps, Duration.ofDays(6)))).isFalse();
    }

    @Test
    void elementsWithAnUnreadableEpochAreStale() {
        assertThat(FRESHNESS.isStale(OrekitTestData.issWithEpoch("unknown"), Instant.parse("2026-12-19T00:00:00Z")))
                .isTrue();
    }

    @Test
    void limitsThatMakeNoSenseAreRefused() {
        assertThatIllegalArgumentException().isThrownBy(() -> new ElementsFreshness(Duration.ZERO, DAYS_90, 11));
        assertThatIllegalArgumentException().isThrownBy(() -> new ElementsFreshness(DAYS_30, DAYS_90.negated(), 11));
        assertThatIllegalArgumentException().isThrownBy(() -> new ElementsFreshness(DAYS_30, DAYS_90, 0));
        assertThatIllegalArgumentException().isThrownBy(() -> new ElementsFreshness(DAYS_30, DAYS_90, Double.NaN));
    }

    private static OmmElements orbit(double revsPerDay) {
        return OrekitTestData.orbit(90010, "TEST", revsPerDay, 0.001, 51.6, 0, 0, 0);
    }

    private static Instant epochPlus(OmmElements elements, Duration age) {
        return elements.epochInstant().orElseThrow().plus(age);
    }
}
