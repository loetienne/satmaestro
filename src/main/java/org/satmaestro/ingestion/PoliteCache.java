package org.satmaestro.ingestion;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.springframework.web.client.RestClientException;

/**
 * Cache in front of a public catalogue we must not hammer (CelesTrak, SatNOGS DB):
 * <ul>
 *   <li>each answer is reused for the cache duration ({@code ttl});</li>
 *   <li>after any error, no new call is made to the catalogue for one cache duration, whatever the
 *       key, and the last answer for the key keeps being served;</li>
 *   <li>an answer older than {@code maxAge} is never served: the caller gets an
 *       {@link OrbitDataUnavailableException} instead (HTTP 503).</li>
 * </ul>
 */
final class PoliteCache {

    private final String catalogue;
    private final Duration ttl;
    private final Duration maxAge;
    private final Clock clock;
    private final BiFunction<String, Throwable, OrbitDataUnavailableException> unavailable;
    private final Map<String, Entry> entries = new ConcurrentHashMap<>();
    private volatile Instant pausedUntil = Instant.MIN;

    /**
     * @param catalogue   name used in error messages
     * @param unavailable builds the exception thrown when nothing can be served (message, cause or null)
     */
    PoliteCache(
            String catalogue,
            Duration ttl,
            Duration maxAge,
            Clock clock,
            BiFunction<String, Throwable, OrbitDataUnavailableException> unavailable) {
        if (maxAge.compareTo(ttl) < 0) {
            throw new IllegalArgumentException(catalogue + ": the maximum age (" + maxAge
                    + ") must not be shorter than the cache duration (" + ttl + ")");
        }
        this.catalogue = catalogue;
        this.ttl = ttl;
        this.maxAge = maxAge;
        this.clock = clock;
        this.unavailable = unavailable;
    }

    /** Puts an answer obtained earlier (for example read back from disk) as if downloaded at {@code downloadedAt}. */
    void seed(String key, Object value, Instant downloadedAt) {
        entries.put(key, new Entry(value, downloadedAt));
    }

    /**
     * @param download called with the download time, only when the cache has nothing fresh and calls
     *                 are not paused; it may throw {@link RestClientException} or {@link OrbitDataUnavailableException}
     */
    <T> Downloaded<T> get(String key, Function<Instant, T> download) {
        Instant now = clock.instant();
        Entry cached = entries.get(key);
        if (cached != null && now.isBefore(cached.downloadedAt().plus(ttl))) {
            return cached.as();
        }
        if (now.isBefore(pausedUntil)) {
            return lastOrFail(
                    cached, now, catalogue + " calls are paused until " + pausedUntil + " after an error", null);
        }
        try {
            T fresh = download.apply(now);
            entries.put(key, new Entry(fresh, now));
            return new Downloaded<>(fresh, now);
        } catch (RestClientException | OrbitDataUnavailableException e) {
            pausedUntil = now.plus(ttl);
            if (cached == null && e instanceof OrbitDataUnavailableException known) {
                throw known;
            }
            return lastOrFail(cached, now, catalogue + " is unreachable: " + e.getMessage(), e);
        }
    }

    private <T> Downloaded<T> lastOrFail(Entry cached, Instant now, String reason, Throwable cause) {
        if (cached == null) {
            throw unavailable.apply(reason + ", and nothing was downloaded before", cause);
        }
        if (now.isAfter(cached.downloadedAt().plus(maxAge))) {
            throw unavailable.apply(
                    reason + "; the last download (" + cached.downloadedAt() + ") is older than the maximum age of "
                            + maxAge.toHours() + " hours",
                    cause);
        }
        return cached.as();
    }

    /** An answer and the moment it was downloaded. */
    record Downloaded<T>(T value, Instant downloadedAt) {}

    private record Entry(Object value, Instant downloadedAt) {
        @SuppressWarnings("unchecked")
        <T> Downloaded<T> as() {
            return new Downloaded<>((T) value, downloadedAt);
        }
    }
}
