# SatMaestro (backend POC)

Predicts when satellites pass over a ground station, using [Orekit](https://www.orekit.org/) for the
orbit mechanics and [CelesTrak](https://celestrak.org/) for up-to-date orbital elements.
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
curl "http://localhost:8080/api/passes?lat=48.86&lon=2.35&alt=35"
```

Without more parameters, the satellites are those of CelesTrak's `satnogs` group, the satellites
tracked by the SatNOGS network (change it with `satmaestro.default-groups`). You can also choose
satellites by NORAD id, or use another CelesTrak group (`amateur`, `cubesat`, `weather`, `stations`…):

```bash
curl "http://localhost:8080/api/passes?lat=48.86&lon=2.35&norad=25544"
curl "http://localhost:8080/api/passes?lat=48.86&lon=2.35&group=weather&hours=12&minElevation=20"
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

Here is an extract of a real answer to the first request above (Paris, default `satnogs` group),
cut down to three passes:

```json
{
  "from": "2026-12-16T21:21:45Z",
  "to": "2026-12-17T21:21:45Z",
  "satellitesRequested": 622,
  "satellitesComputed": 607,
  "passes": [
    {
      "noradId": 32953,
      "satellite": "YUBILEINY (RS30)",
      "aos": "2026-12-16T21:21:45Z",
      "tca": "2026-12-16T21:25:54Z",
      "los": "2026-12-16T21:34:43Z",
      "maxElevationDeg": 77.4,
      "aosAzimuthDeg": 358.6,
      "losAzimuthDeg": 165.4,
      "durationSeconds": 777,
      "startsBeforeWindow": true,
      "endsAfterWindow": false
    },
    {
      "noradId": 43700,
      "satellite": "ES'HAIL 2",
      "aos": "2026-12-16T21:21:45Z",
      "tca": "2026-12-16T23:30:05Z",
      "los": "2026-12-17T21:21:45Z",
      "maxElevationDeg": 29.6,
      "aosAzimuthDeg": 150,
      "losAzimuthDeg": 150,
      "durationSeconds": 86400,
      "startsBeforeWindow": true,
      "endsAfterWindow": true
    },
    {
      "noradId": 25544,
      "satellite": "ISS (ZARYA)",
      "aos": "2026-12-17T04:49:25Z",
      "tca": "2026-12-17T04:52:29Z",
      "los": "2026-12-17T04:55:32Z",
      "maxElevationDeg": 33.5,
      "aosAzimuthDeg": 212.2,
      "losAzimuthDeg": 80.1,
      "durationSeconds": 367,
      "startsBeforeWindow": false,
      "endsAfterWindow": false
    }
  ]
}
```

`satellitesComputed` is lower than `satellitesRequested` because the prefilter (see below) drops
the satellites that can never rise above the minimum elevation at this latitude.
Each pass gives AOS (rise), TCA (highest point), LOS (set), maximum elevation, rise and set azimuths,
and two flags telling whether the pass was already under way at the start of the window or still
under way at its end. A geostationary satellite such as ES'HAIL 2 (QO-100) stays in view the whole
time, so its "pass" fills the window and both flags are set. Errors come back as RFC 9457 problem details (400 for a bad request,
503 when CelesTrak cannot be reached and nothing is cached).

## How it is built

```
api/        PassController, PassResponse, ApiExceptionHandler      (Spring MVC)
passes/     PassService: picks satellites, merges and sorts passes (plain Java)
orbit/      Orekit integration: data loading, OMM -> TLE, pass detection (plain Java, no Spring)
ingestion/  CelesTrakClient: OMM JSON download with cache and back-off (Spring RestClient)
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
   gives the longest step that cannot miss a crossing. On 300 varied synthetic orbits, it found
   exactly the same passes as a fixed 10-second step (within 1 ms), about 6 times faster.
3. **Parallelism.** Satellites are independent and computed on all cores.

First real run, with the full `satnogs` group: 622 satellites requested, 607 computed
after the prefilter, and the answer in about 7 seconds for a 24-hour window. Earlier measurement
on a 2-core machine: about 450 satellites over 24 hours in roughly 4 seconds, 11 seconds over
72 hours. More cores should mean shorter times.

## Accuracy

`PassCalculatorTest` compares the results with [Skyfield](https://rhodesmill.org/skyfield/), an
independent SGP4 implementation, on a full day of ISS passes. The two agree within 0.1 second on
times and 0.01 degree on elevation; the test allows 2 seconds and 0.1 degree.
`scripts/skyfield_reference.py` regenerates the reference values.

Keep in mind that SGP4 with fresh elements is accurate to about a kilometre near the epoch and
drifts by a few kilometres per day, which is why elements are refreshed every two hours.

## Being a good CelesTrak citizen

CelesTrak updates its data every two hours and blocks addresses that hammer it. The client therefore:

- reuses each answer for 2 hours (`satmaestro.celestrak.cache-ttl`);
- stops calling for one cache period after any error and serves the last answer meanwhile;
- sends a `User-Agent` naming the project. **Set `satmaestro.celestrak.user-agent` to your
  repository URL** before running it anywhere public.

## Docker

```bash
./scripts/fetch-orekit-data.sh && mvn -DskipTests package
docker build -t satmaestro .
docker run -p 8080:8080 satmaestro
```

## Licence

Apache 2.0, like Orekit. Add the `LICENSE` file from apache.org before publishing.
