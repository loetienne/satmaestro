package org.satmaestro.api;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.satmaestro.orbit.GroundStation;
import org.satmaestro.passes.PassService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Upcoming passes above a position.
 *
 * <p>{@code GET /api/passes?lat=50.6&lon=5.6&alt=180} gives the passes of every satellite in the
 * default list (with SatNOGS DB, the default source: satellites that have an active transmitter).
 * Add {@code norad=25544} for chosen satellites, or {@code group=weather} for a CelesTrak group;
 * groups are always served by CelesTrak. The answer gives the age of the orbital elements, and
 * each pass the source and epoch of the elements used.
 */
@RestController
@RequestMapping("/api/passes")
public class PassController {

    private final PassService passes;
    private final Clock clock;

    @Autowired
    public PassController(PassService passes) {
        this(passes, Clock.systemUTC());
    }

    PassController(PassService passes, Clock clock) {
        this.passes = passes;
        this.clock = clock;
    }

    @GetMapping
    public PassSearchResponse list(
            @RequestParam("lat") double latitude,
            @RequestParam("lon") double longitude,
            @RequestParam(name = "alt", defaultValue = "0") double altitude,
            @RequestParam(name = "minElevation", defaultValue = "10") double minElevation,
            @RequestParam(name = "hours", defaultValue = "24") int hours,
            @RequestParam(name = "norad", required = false) List<Integer> noradIds,
            @RequestParam(name = "group", required = false) String group,
            @RequestParam(name = "from", required = false) String from) {

        GroundStation station = new GroundStation("request", latitude, longitude, altitude, minElevation);
        return PassSearchResponse.from(
                passes.findPasses(station, noradIds, group, parseStart(from), Duration.ofHours(hours)),
                clock.instant());
    }

    private Instant parseStart(String from) {
        if (from == null || from.isBlank()) {
            return clock.instant();
        }
        try {
            return Instant.parse(from);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("'from' must be an ISO-8601 UTC time such as 2027-03-01T18:00:00Z");
        }
    }
}
