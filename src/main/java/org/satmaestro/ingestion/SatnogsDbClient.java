package org.satmaestro.ingestion;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.satmaestro.config.SatMaestroProperties;
import org.satmaestro.orbit.OmmElements;
import org.satmaestro.orbit.OrbitalElementsSource;
import org.satmaestro.orbit.TleLines;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Reads satellites and orbital elements from SatNOGS DB (https://db.satnogs.org), the catalogue
 * the SatNOGS network itself uses. Data under CC BY-SA 4.0: SatNOGS DB must be credited.
 *
 * <p>Two public lists are downloaded together, each whole, and form one snapshot:
 * <ul>
 *   <li>{@code /api/tle/}: the latest two-line elements of every satellite SatNOGS DB tracks;</li>
 *   <li>{@code /api/transmitters/}: every known transmitter, with its {@code status}.</li>
 * </ul>
 * The default list holds the satellites that have at least one {@code active} transmitter: a pass
 * of a satellite without one can never be scheduled on SatNOGS Network.
 *
 * <p>A new download is tried every {@code cache-ttl}. When it fails, the last successful snapshot
 * keeps being served, until it is older than {@code max-age} (then HTTP 503). That snapshot is
 * written to {@code storage-dir}, so a restart while SatNOGS DB is down still has data. After any
 * error no new call is made for one {@code cache-ttl}. There is no fallback to another catalogue.
 */
public class SatnogsDbClient implements OrbitalElementsSource {

    /** Name of the file holding the last successful download in the storage folder. */
    static final String STORED_FILE = "satnogs-db.json";

    private static final Logger LOG = Logger.getLogger(SatnogsDbClient.class.getName());
    private static final String CACHE_KEY = "snapshot";

    private final RestClient http;
    private final PoliteCache cache;
    private final Path storageDir;
    private final JsonMapper json = JsonMapper.builder().build();

    public SatnogsDbClient(SatMaestroProperties properties) {
        this(RestClient.builder(), properties.satnogsDb(), Clock.systemUTC());
    }

    SatnogsDbClient(RestClient.Builder builder, SatMaestroProperties.SatnogsDb settings, Clock clock) {
        this.http = builder.baseUrl(settings.baseUrl())
                .defaultHeader(HttpHeaders.USER_AGENT, settings.userAgent())
                .build();
        this.cache = new PoliteCache(
                "SatNOGS DB", settings.cacheTtl(), settings.maxAge(), clock, SatnogsDbUnavailableException::new);
        this.storageDir = settings.storageDir() == null || settings.storageDir().isBlank()
                ? null
                : Path.of(settings.storageDir());
        loadStored(clock);
    }

    @Override
    public List<OmmElements> defaultSatellites() {
        Snapshot snapshot = snapshot();
        return snapshot.elements().values().stream()
                .filter(satellite -> snapshot.activeTransmitterSatellites().contains(satellite.noradId()))
                .toList();
    }

    @Override
    public Optional<OmmElements> satellite(int noradId) {
        if (noradId <= 0) {
            throw new IllegalArgumentException("NORAD ids are positive numbers");
        }
        return Optional.ofNullable(snapshot().elements().get(noradId));
    }

    private Snapshot snapshot() {
        return cache.<Snapshot>get(CACHE_KEY, this::downloadAndStore).value();
    }

    private Snapshot downloadAndStore(Instant downloadedAt) {
        JsonNode tle = readJson(download("/api/tle/"), "/api/tle/");
        JsonNode transmitters = readJson(download("/api/transmitters/"), "/api/transmitters/");
        Snapshot snapshot = toSnapshot(tle, transmitters, downloadedAt);
        store(tle, transmitters, downloadedAt);
        return snapshot;
    }

    private Snapshot toSnapshot(JsonNode tle, JsonNode transmitters, Instant downloadedAt) {
        SatnogsDbTle[] entries = json.treeToValue(tle, SatnogsDbTle[].class);
        SatnogsDbTransmitter[] radios = json.treeToValue(transmitters, SatnogsDbTransmitter[].class);

        Map<Integer, OmmElements> byNoradId = new LinkedHashMap<>();
        for (SatnogsDbTle entry : entries) {
            if (entry.noradCatId() == null) {
                continue;
            }
            try {
                byNoradId.put(
                        entry.noradCatId(),
                        TleLines.parse(
                                entry.noradCatId(),
                                entry.tle0(),
                                entry.tle1(),
                                entry.tle2(),
                                entry.tleSource(),
                                downloadedAt));
            } catch (IllegalArgumentException e) {
                // One malformed element set must not hide all the others.
                LOG.log(Level.WARNING, "skipping NORAD " + entry.noradCatId() + " from SatNOGS DB: " + e.getMessage());
            }
        }
        Set<Integer> active = Arrays.stream(radios)
                .filter(SatnogsDbTransmitter::isActive)
                .map(SatnogsDbTransmitter::noradCatId)
                .filter(Objects::nonNull)
                .collect(Collectors.toUnmodifiableSet());
        return new Snapshot(Collections.unmodifiableMap(byNoradId), active);
    }

    private String download(String path) {
        return http.get()
                .uri(uri -> uri.path(path).queryParam("format", "json").build())
                .exchange((request, response) -> {
                    if (response.getStatusCode().isError()) {
                        throw new SatnogsDbUnavailableException("SatNOGS DB answered HTTP "
                                + response.getStatusCode().value() + " on " + path);
                    }
                    MediaType contentType = response.getHeaders().getContentType();
                    if (contentType == null || !contentType.getSubtype().contains("json")) {
                        throw new SatnogsDbUnavailableException(
                                "SatNOGS DB answered " + contentType + " instead of JSON on " + path);
                    }
                    String body = response.bodyTo(String.class);
                    if (body == null || body.isBlank()) {
                        throw new SatnogsDbUnavailableException("SatNOGS DB answered an empty body on " + path);
                    }
                    return body;
                });
    }

    private JsonNode readJson(String body, String path) {
        try {
            JsonNode node = json.readTree(body);
            if (!node.isArray()) {
                throw new SatnogsDbUnavailableException("SatNOGS DB did not answer a JSON list on " + path);
            }
            return node;
        } catch (JacksonException e) {
            throw new SatnogsDbUnavailableException("SatNOGS DB answered unreadable JSON on " + path, e);
        }
    }

    /** Writes the snapshot to a temporary file, then renames it, so a crash never leaves half a file. */
    private void store(JsonNode tle, JsonNode transmitters, Instant downloadedAt) {
        if (storageDir == null) {
            return;
        }
        ObjectNode root = json.createObjectNode();
        root.put("downloadedAt", downloadedAt.toString());
        root.set("tle", tle);
        root.set("transmitters", transmitters);
        Path target = storageDir.resolve(STORED_FILE);
        try {
            Files.createDirectories(storageDir);
            Path temporary = Files.createTempFile(storageDir, STORED_FILE, ".tmp");
            Files.writeString(temporary, json.writeValueAsString(root), StandardCharsets.UTF_8);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | JacksonException e) {
            // The download itself succeeded: serve it, only the restart safety net is missing.
            LOG.log(Level.WARNING, "could not keep the SatNOGS DB download in " + target + ": " + e.getMessage());
        }
    }

    private void loadStored(Clock clock) {
        if (storageDir == null) {
            return;
        }
        Path file = storageDir.resolve(STORED_FILE);
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            JsonNode root = json.readTree(Files.readString(file, StandardCharsets.UTF_8));
            Instant downloadedAt = Instant.parse(root.required("downloadedAt").asString());
            Snapshot snapshot = toSnapshot(root.required("tle"), root.required("transmitters"), downloadedAt);
            cache.seed(CACHE_KEY, snapshot, downloadedAt);
            LOG.info("SatNOGS DB download of " + downloadedAt + " read back from " + file + " ("
                    + Duration.between(downloadedAt, clock.instant()).toHours() + " hours old, "
                    + snapshot.elements().size() + " satellites)");
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.WARNING, "ignoring unreadable SatNOGS DB copy " + file + ": " + e.getMessage());
        }
    }

    /** One download of both lists. */
    private record Snapshot(Map<Integer, OmmElements> elements, Set<Integer> activeTransmitterSatellites) {}
}
