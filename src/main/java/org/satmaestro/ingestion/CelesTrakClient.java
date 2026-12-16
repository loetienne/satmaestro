package org.satmaestro.ingestion;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.satmaestro.config.SatMaestroProperties;
import org.satmaestro.orbit.OmmElements;
import org.satmaestro.orbit.OrbitalElementsSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Reads orbital elements from CelesTrak while following its usage policy
 * (https://celestrak.org/usage-policy.php):
 * <ul>
 *   <li>each answer is reused for the cache duration (CelesTrak updates every 2 hours);</li>
 *   <li>after any error, no new call is made for one cache duration, and the last answer is served if there is one.</li>
 * </ul>
 */
@Component
public class CelesTrakClient implements OrbitalElementsSource {

    private static final Pattern GROUP_NAME = Pattern.compile("[a-z0-9-]{1,40}");

    private final RestClient http;
    private final Duration cacheTtl;
    private final Clock clock;
    private final Map<String, CachedAnswer> cache = new ConcurrentHashMap<>();
    private volatile Instant pausedUntil = Instant.MIN;

    @Autowired
    public CelesTrakClient(SatMaestroProperties properties) {
        this(RestClient.builder(), properties.celestrak(), Clock.systemUTC());
    }

    CelesTrakClient(RestClient.Builder builder, SatMaestroProperties.Celestrak settings, Clock clock) {
        this.http = builder.baseUrl(settings.baseUrl())
                .defaultHeader(HttpHeaders.USER_AGENT, settings.userAgent())
                .build();
        this.cacheTtl = settings.cacheTtl();
        this.clock = clock;
    }

    @Override
    public List<OmmElements> group(String group) {
        if (group == null || !GROUP_NAME.matcher(group).matches()) {
            throw new IllegalArgumentException("invalid CelesTrak group name: " + group);
        }
        return fetch("GROUP", group);
    }

    @Override
    public Optional<OmmElements> satellite(int noradId) {
        if (noradId <= 0) {
            throw new IllegalArgumentException("NORAD ids are positive numbers");
        }
        return fetch("CATNR", Integer.toString(noradId)).stream().findFirst();
    }

    private List<OmmElements> fetch(String key, String value) {
        String cacheKey = key + "=" + value;
        Instant now = clock.instant();
        CachedAnswer cached = cache.get(cacheKey);
        if (cached != null && now.isBefore(cached.expiresAt())) {
            return cached.elements();
        }
        if (now.isBefore(pausedUntil)) {
            if (cached != null) {
                return cached.elements();
            }
            throw new CelesTrakUnavailableException(
                    "CelesTrak calls are paused until " + pausedUntil + " after an error");
        }
        try {
            List<OmmElements> fresh = download(key, value);
            cache.put(cacheKey, new CachedAnswer(fresh, now.plus(cacheTtl)));
            return fresh;
        } catch (RestClientException | CelesTrakUnavailableException e) {
            pausedUntil = now.plus(cacheTtl);
            if (cached != null) {
                return cached.elements();
            }
            if (e instanceof CelesTrakUnavailableException unavailable) {
                throw unavailable;
            }
            throw new CelesTrakUnavailableException("CelesTrak is unreachable: " + e.getMessage(), e);
        }
    }

    private List<OmmElements> download(String key, String value) {
        return http.get()
                .uri(uri -> uri.path("/NORAD/elements/gp.php")
                        .queryParam(key, value)
                        .queryParam("FORMAT", "json")
                        .build())
                .exchange((request, response) -> {
                    if (response.getStatusCode().isError()) {
                        throw new CelesTrakUnavailableException("CelesTrak answered HTTP "
                                + response.getStatusCode().value());
                    }
                    MediaType type = response.getHeaders().getContentType();
                    if (type == null || !type.getSubtype().contains("json")) {
                        // Unknown satellites or groups come back as a plain-text "No GP data found".
                        return List.of();
                    }
                    CelesTrakOmm[] body = response.bodyTo(CelesTrakOmm[].class);
                    return body == null
                            ? List.of()
                            : Arrays.stream(body).map(CelesTrakOmm::toElements).toList();
                });
    }

    private record CachedAnswer(List<OmmElements> elements, Instant expiresAt) {}
}
