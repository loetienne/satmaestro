# SatMaestro (backend POC)

Predicts when satellites pass over a ground station, using [Orekit](https://www.orekit.org/) for the
orbit mechanics and [SatNOGS DB](https://db.satnogs.org/) for the satellites and their orbital
elements ([CelesTrak](https://celestrak.org/) on request, and for satellite groups).
This is the first brick of a ground-station scheduler for networks such as SatNOGS.

## Run it

Requirements: Java 21, Maven 3.9+, internet access.

```bash
./scripts/fetch-orekit-data.sh   # once: leap seconds and Earth orientation data (a few tens of MB)
mvn verify                       # unit tests, including a comparison against Skyfield
mvn spring-boot:run
```

The code is formatted with [palantir-java-format](https://github.com/palantir/palantir-java-format)
through Spotless. `mvn verify` and the CI fail on unformatted code; run `mvn spotless:apply` to fix it.

On Windows, in PowerShell:

```powershell
.\scripts\fetch-orekit-data.ps1  # once, same data as the Bash script
.\mvnw.cmd verify
.\mvnw.cmd spring-boot:run
```

If PowerShell refuses to run the script because of the execution policy, run it with
`powershell -ExecutionPolicy Bypass -File .\scripts\fetch-orekit-data.ps1`.

Both scripts replace `orekit-data` completely. Run them again every few months to refresh the
Earth orientation data.

Then give a position and get every pass of the next 24 hours:

```bash
curl "http://localhost:8080/api/passes?lat=50.6&lon=5.6&alt=180"
```

Without more parameters, the satellites are those of SatNOGS DB that have at least one active
transmitter, the satellites the SatNOGS network can observe (about 1600). You can also choose
satellites by NORAD id (SatNOGS DB numbers, including temporary 98xxx/99xxx ones and 6-digit ones),
or use a CelesTrak group (`amateur`, `cubesat`, `weather`, `stations`…). Groups always come from
CelesTrak:

```bash
curl "http://localhost:8080/api/passes?lat=50.6&lon=5.6&norad=25544"
curl "http://localhost:8080/api/passes?lat=50.6&lon=5.6&group=weather&hours=12&minElevation=20"
```

| Parameter      | Default | Meaning                                              |
|----------------|---------|------------------------------------------------------|
| `lat`, `lon`   | —       | Station position in degrees (WGS84)                  |
| `alt`          | 0       | Station altitude in metres                           |
| `minElevation` | 10      | Passes lower than this (degrees) are ignored         |
| `hours`        | 24      | Length of the window, at most 72                     |
| `from`         | now     | Start of the window, ISO-8601 UTC                    |
| `norad`        | —       | One or more NORAD ids (`norad=25544&norad=43017`)    |
| `group`        | —       | A CelesTrak group; give `norad` or `group`, not both |

Set `satmaestro.source=celestrak` to use CelesTrak for everything; the default list is then made
of the CelesTrak groups in `satmaestro.default-groups` (`satnogs` by default). There is no
automatic switch between the two: if SatNOGS DB cannot be reached, SatMaestro keeps using its last
successful download (kept in `data/satnogs-db/`, so it survives a restart) and shows its age, up to
3 days old; beyond that, it answers 503.

**Request budget (provisional, until passes are precomputed in v0.2).** One request may compute
at most 40 000 satellite-hours: satellites that can be seen from the station × hours of window
(`satmaestro.passes.max-satellite-hours`). The default list (about 1560 satellites at mid
latitudes) fits over 24 hours, not over 72; beyond the budget the answer is a 400 that says how
many hours would fit. Details: [docs/core/pass-request-budget.md](docs/core/pass-request-budget.md).

The answer looks like this:

```json
{
  "from": "2027-03-01T18:00:00Z",
  "to": "2027-03-02T18:00:00Z",
  "satellitesRequested": 1585,
  "satellitesComputed": 1537,
  "satellitesInvalidOrbit": 26,
  "passesWithStaleElements": 480,
  "elementsDownloadedAt": "2027-03-01T16:00:03Z",
  "elementsAgeHours": 2.0,
  "passes": [
    { "noradId": 25544, "satellite": "ISS (ZARYA)", "aos": "2027-03-01T18:22:02Z", "tca": "...",
      "los": "...", "maxElevationDeg": 45.9, "aosAzimuthDeg": 230.0, "losAzimuthDeg": 80.5,
      "durationSeconds": 340, "startsBeforeWindow": false, "endsAfterWindow": false,
      "elementsSource": "Space-Track.org", "elementsEpoch": "2027-03-01T09:14:51Z",
      "staleElements": false }
  ]
}
```

(The figures are an illustration.) Each pass gives AOS (rise), TCA (highest point), LOS (set), maximum elevation, rise and set azimuths,
two flags telling whether the pass was already under way at the start of the window or still
under way at its end, `elementsSource`, who produced the orbital elements used (SatNOGS DB's
`tle_source`, such as `Space-Track.org`, or `CelesTrak` for groups), and `elementsEpoch`, when
those elements were measured (for information: the older, the less accurate). The answer also
says when the elements were downloaded (`elementsDownloadedAt`) and how old that download is
(`elementsAgeHours`). `satellitesInvalidOrbit` counts the satellites discarded because their orbit
makes no sense over the window: re-entered, or elements too old to be extrapolated
([docs/core/orbit-validity.md](docs/core/orbit-validity.md)). `staleElements` is true on a pass whose
elements are over 30 days old in low orbit, or 90 days otherwise: its times may be wrong. Such passes
are kept, and counted in `passesWithStaleElements`. Errors come back as RFC 9457 problem details (400 for a bad request or a
request over budget, 503 when the orbital elements are missing or more than 3 days old).

## How it is built

```
api/        PassController, PassResponse, ApiExceptionHandler      (Spring MVC)
passes/     PassService: picks satellites, merges and sorts passes (plain Java)
orbit/      Orekit integration: data loading, TLE lines and OMM -> TLE, pass detection (plain Java, no Spring)
ingestion/  SatnogsDbClient, CelesTrakClient: downloads with cache, back-off and maximum age
config/     Properties and bean wiring
```

The `orbit` package does not depend on Spring, so it can be reused in a batch job, a CLI or a
future scheduler module.

Pass detection uses Orekit's SGP4 propagator (`TLEPropagator`) with two event detectors: an
`ElevationDetector` for rise and set, and an `ElevationExtremumDetector` for the culmination.
Events are found to within a millisecond.

## Speed

A request without satellites covers a few hundred of them, so three things keep it fast:

1. **Prefilter.** `VisibilityPrefilter` drops, without any propagation, satellites whose orbit can
   never bring them above the station's minimum elevation (inclination plus visibility reach
   smaller than the station's latitude). It is deliberately generous: on a test catalogue, no
   station placed just beyond its limit saw a single pass in 72 hours.
2. **Adaptive step.** The elevation is checked every 10 seconds only when the satellite is near
   the minimum elevation. Far from it, Orekit's `ElevationDetectionAdaptableIntervalFactory`
   estimates a longer step from the satellite's fastest angular speed. On 300 varied synthetic
   orbits, it found the same passes as a fixed 10-second step (within 1 ms), about 5 times faster.
   Details: [docs/core/pass-detection.md](docs/core/pass-detection.md).
3. **Parallelism.** Satellites are independent and computed on all cores.

Measured on a 2-core machine: about 450 satellites over 24 hours in roughly 4 seconds,
11 seconds over 72 hours. More cores should mean shorter times.

## Accuracy

`PassCalculatorTest` compares the results with [Skyfield](https://rhodesmill.org/skyfield/), an
independent SGP4 implementation, on a full day of ISS passes. The two agree within 0.1 second on
times and 0.01 degree on elevation; the test allows 2 seconds and 0.1 degree.
`scripts/skyfield_reference.py` regenerates the reference values.

`SatnogsReferenceTest` compares them with the passes SatNOGS Network announced for a real station
(3106, 15° horizon), using the TLE stored with each observation. On the 326 finished observations of
2026-12-09 to 2026-12-19, every pass was found, with a median gap of 0.4 s (3.0 s at most) and at
most 0.2° on angles, leaving aside the ends SatNOGS cut to avoid overlaps. The test keeps a selection
covering all 46 satellites and allows 5 s and 0.3°. `scripts/satnogs_reference.py` rebuilds it.

Keep in mind that SGP4 with fresh elements is accurate to about a kilometre near the epoch and
drifts by a few kilometres per day, which is why elements are refreshed every two hours.

How the catalogues are read, and why: [docs/core/orbital-elements-sources.md](docs/core/orbital-elements-sources.md).

## Being a good SatNOGS DB and CelesTrak citizen

Both are free public services. The clients therefore:

- download SatNOGS DB's TLE and transmitter lists whole, at most once every 4 hours
  (`satmaestro.satnogs-db.cache-ttl`), and reuse each CelesTrak answer for 2 hours, the rhythm
  at which CelesTrak updates its data (`satmaestro.celestrak.cache-ttl`);
- stop calling a catalogue for one cache period after any error and serve the last answer meanwhile
  (never older than 3 days: `satmaestro.satnogs-db.max-age`, `satmaestro.celestrak.max-age`);
- send a `User-Agent` naming the project. **Set `satmaestro.satnogs-db.user-agent` and
  `satmaestro.celestrak.user-agent` to your repository URL** before running it anywhere public.

## Docker

```bash
./scripts/fetch-orekit-data.sh && mvn -DskipTests package
docker build -t satmaestro .
docker run -p 8080:8080 -v satmaestro-data:/app/data satmaestro
```

The volume keeps the last SatNOGS DB download across container restarts.

## Data attribution

Satellite, transmitter and orbital element data come from [SatNOGS DB](https://db.satnogs.org/)
by the Libre Space Foundation and contributors, licensed under
[CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). Any page or file showing data
from SatNOGS DB must credit it, and data derived from it must be shared under the same licence.
The test fixtures in `src/test/resources/satnogs-db/` are reduced copies of that data, and those in
`src/test/resources/satnogs-network/` of [SatNOGS Network](https://network.satnogs.org/)
observations, under the same licence.

Satellite groups, and orbital elements when `satmaestro.source=celestrak`, come from [CelesTrak](https://celestrak.org/).

## Licence

Code: Apache 2.0, like Orekit. Add the `LICENSE` file from apache.org before publishing.
