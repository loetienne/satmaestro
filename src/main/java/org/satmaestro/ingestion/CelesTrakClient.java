package org.satmaestro.ingestion;

import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.satmaestro.config.SatMaestroProperties;
import org.satmaestro.orbit.OmmElements;
import org.satmaestro.orbit.OrbitalElementsSource;
import org.satmaestro.orbit.SatelliteGroups;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

/**
 * Reads orbital elements from CelesTrak while following its usage policy
 * (https://celestrak.org/usage-policy.php):
 * <ul>
 *   <li>each answer is reused for the cache duration (CelesTrak updates every 2 hours);</li>
 *   <li>after any error, no new call is made for one cache duration, and the last answer is served if there is one.</li>
 * </ul>
 *
 * <p>An answer older than {@code satmaestro.celestrak.max-age} is never served (HTTP 503).
 *
 * <p>Its default list is the union of the configured CelesTrak groups ({@code satmaestro.default-groups}).
 */
public class CelesTrakClient implements OrbitalElementsSource, SatelliteGroups {

    private static final Pattern GROUP_NAME = Pattern.compile("[a-z0-9-]{1,40}");

    private final RestClient http;
    private final PoliteCache cache;
    private final List<String> defaultGroups;

    public CelesTrakClient(SatMaestroProperties properties) {
        this(RestClient.builder(), properties.celestrak(), properties.defaultGroups(), Clock.systemUTC());
    }

    CelesTrakClient(
            RestClient.Builder builder,
            SatMaestroProperties.Celestrak settings,
            List<String> defaultGroups,
            Clock clock) {
        if (defaultGroups == null || defaultGroups.isEmpty()) {
            throw new IllegalArgumentException("at least one default CelesTrak group is needed");
        }
        this.http = builder.baseUrl(settings.baseUrl())
                .defaultHeader(HttpHeaders.USER_AGENT, settings.userAgent())
                .build();
        this.cache = new PoliteCache(
                "CelesTrak", settings.cacheTtl(), settings.maxAge(), clock, CelesTrakUnavailableException::new);
        this.defaultGroups = List.copyOf(defaultGroups);
    }

    @Override
    public List<OmmElements> defaultSatellites() {
        // Several groups may share satellites: keep each one once.
        Map<Integer, OmmElements> merged = new LinkedHashMap<>();
        for (String defaultGroup : defaultGroups) {
            for (OmmElements satellite : group(defaultGroup)) {
                merged.putIfAbsent(satellite.noradId(), satellite);
            }
        }
        return List.copyOf(merged.values());
    }

    /** Groups are served by CelesTrak even when SatNOGS DB is the configured source. */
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
        return cache.<List<OmmElements>>get(key + "=" + value, retrievedAt -> download(key, value, retrievedAt))
                .value();
    }

    private List<OmmElements> download(String key, String value, Instant retrievedAt) {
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
                            : Arrays.stream(body)
                                    .map(omm -> omm.toElements(retrievedAt))
                                    .toList();
                });
    }
}
