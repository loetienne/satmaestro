# Orbital elements sources

Where SatMaestro gets the list of satellites and their orbits, and how it reads them.
Decision records: [ADR 0005](../adr/0005-satellite-source-satnogs-db.md) (SatNOGS DB as source) and
[ADR 0006](../adr/0006-no-fallback-serve-last-satnogs-db-download.md) (no fallback, last download
kept on disk, maximum age).

## Concepts in plain words

**Orbital elements.** To predict where a satellite will be, SGP4 needs a handful of numbers
describing its orbit at a given moment (the *epoch*): inclination, eccentricity, mean motion
(revolutions per day), and a few angles and drag terms. Radar and optical tracking networks
(mainly the US Space Force, published through Space-Track.org) measure them and publish a new
set every few hours or days. The older a set is, the further SGP4 drifts from reality (a few
kilometres per day), so sets are refreshed regularly.

**Catalogues.** SatMaestro does not track satellites itself: it reads elements from a public
catalogue.

- **SatNOGS DB** (`db.satnogs.org`), the default. It is the catalogue SatNOGS Network uses to
  identify satellites and to compute the passes it offers to stations. It also knows each
  satellite's radio **transmitters**.
- **CelesTrak** (`celestrak.org`). It republishes the elements of Space-Track.org and others, and
  sorts satellites into named groups (`amateur`, `weather`, `stations`, `satnogs`...).

**NORAD catalogue numbers.** Every tracked object has a number (ISS = 25544). Three special cases:

- *Temporary numbers (98xxx, 99xxx).* After a launch that releases many small satellites, it can
  take weeks to know which tracked object is which satellite. SatNOGS DB then gives the satellite
  a temporary number and attaches to it the elements of the object it is *thought* to be. Example
  from 2026-12-17: satellite 98194 flies with the elements of tracked object 100956.
- *6-digit numbers.* Numbers above 99999 are now assigned (PTS-2, launched in 2026, is 101126).
- *Identification differences.* Two catalogues may disagree on which object is a satellite
  (GreenCube is 53106 in SatNOGS DB, 53109 in CelesTrak).

**The two-line format (TLE).** SatNOGS DB publishes elements as two fixed-width text lines of 69
characters, a format from the punched-card era:

```
1 25544U 98067A   08264.51782528 -.00002182  00000-0 -11606-4 0  2927
2 25544  51.6416 247.4627 0006703 130.5360 325.0288 15.72125391563537
```

Each value sits in fixed columns. Some quirks:

- the catalogue number has only 5 characters. Numbers from 100000 to 339999 use the **Alpha-5**
  form: a letter stands for the first two digits (`A` = 10, `B` = 11..., skipping `I` and `O`, so
  `A1126` = 101126 and `Z9999` = 339999);
- the epoch is a 2-digit year (57-99 → 1900s, 00-56 → 2000s) plus the day of the year with its
  fraction: `08264.51782528` is day 264 of 2008, 51.78 % into the day;
- the eccentricity has an implied `0.` (`0006703` is 0.0006703), and B* (drag) and the second
  derivative of the mean motion use an implied decimal point and exponent (`-11606-4` is
  -0.11606 × 10⁻⁴);
- the last digit of each line is a checksum: the sum of all digits, each minus sign counting 1,
  modulo 10. It catches transmission errors.

CelesTrak publishes the same values as **OMM** (a JSON layout with named fields), which has none
of these quirks.

**Two different ages.** The *epoch* is when the tracking network measured the orbit; it says how
far SGP4 has to extrapolate, and some satellites in SatNOGS DB have epochs years old because
nobody tracks them any more. The *download time* is when SatMaestro fetched the catalogue; it says
how stale the local copy is. SatMaestro controls the second (it refuses to serve a copy older
than 3 days) and only shows the first, per pass, for information.

## How the code works

```
OrbitalElementsSource (orbit)        defaultSatellites(), satellite(noradId)
├── SatnogsDbClient (ingestion)      /api/tle/ + /api/transmitters/, parsed with TleLines, kept on disk
└── CelesTrakClient (ingestion)      gp.php OMM JSON          (only with satmaestro.source=celestrak)

SatelliteGroups (orbit)              group(name)
└── CelesTrakClient                  always: asking for a group is choosing CelesTrak
```

- **One representation.** Whatever the catalogue, elements become an `OmmElements` record. Lines
  from SatNOGS DB are read by `TleLines` into that record, so `VisibilityPrefilter`, `TleFactory`
  and `PassCalculator` do not know where elements came from.
- **`TleLines`** reads the columns, checks both checksums and that both lines name the same object.
  It accepts 5-digit and Alpha-5 catalogue fields. The satellite's number is **not** taken from the
  lines but from the catalogue (`norad_cat_id` in SatNOGS DB), because of temporary numbers.
- **`source`.** Each `OmmElements` keeps who produced it: SatNOGS DB's `tle_source`
  (`Space-Track.org`, `Celestrak (supplemental)`, `SatNOGS Team`, `McCants`...) or `CelesTrak`.
  The API returns it with every pass as `elementsSource`, next to `elementsEpoch` (the TLE epoch).
- **`retrievedAt`.** Each `OmmElements` also keeps when it was downloaded. The answer gives the
  oldest one of the selection as `elementsDownloadedAt`, and its age as `elementsAgeHours`.
- **`SatnogsDbClient`** downloads two lists together, each whole in one request, and treats them
  as one snapshot with a single download time:
  - `GET /api/tle/?format=json`: the latest element set of each satellite (1687 on 2026-12-17,
    about 0.5 MB): `tle0` (`"0 "` + name), `tle1`, `tle2`, `tle_source`, `sat_id`, `norad_cat_id`,
    `updated`;
  - `GET /api/transmitters/?format=json`: every known transmitter (5224, about 4 MB).
  Satellites by id are looked up in the first list. The **default list** is the satellites of the
  first list that have at least one active transmitter in the second.
- **Which field says a transmitter is active.** `status`, with values `active`, `inactive` or
  `invalid` (the last one did not occur on 2026-12-17). There is also a boolean `alive`: on
  2026-12-17 it matched `status` for all 5224 transmitters (2924 active and alive, 2300 inactive
  and not alive). SatMaestro reads `status == "active"`, which is the field SatNOGS DB edits and
  the one that can say `invalid`. The two lists are joined on `norad_cat_id` (joining on `sat_id`
  gave exactly the same 1585 satellites).
- **Groups** are a CelesTrak notion (`SatelliteGroups`): `group=...` is always served by CelesTrak,
  even when the source is SatNOGS DB. It is an explicit choice, and passes then carry
  `elementsSource: "CelesTrak"`.
- **No fallback** (ADR 0006). When SatNOGS DB cannot be reached, SatMaestro does not switch to
  CelesTrak: it keeps serving the last successful SatNOGS DB download, with its age.
- **The last download is kept on disk** in `satmaestro.satnogs-db.storage-dir`, as one file
  `satnogs-db.json`: `{"downloadedAt": "...", "tle": [...], "transmitters": [...]}`, the two lists
  exactly as SatNOGS DB sent them. It is written to a temporary file then renamed, so a crash never
  leaves half a file, and only after a complete, readable download. At startup the file is read
  back: if it is younger than the cache duration, SatNOGS DB is not even called. An unreadable file
  is ignored (with a warning).
- **`PoliteCache`** (shared by both clients) keeps each answer for the cache duration (4 h for
  SatNOGS DB, 2 h for CelesTrak). After any error it stops calling the catalogue for one cache
  duration and serves the last answer. It never serves an answer older than the maximum age
  (3 days for both): the API then answers **503**, as when nothing was ever downloaded.

Configuration (`application.properties`):

| Property | Default | Meaning |
| --- | --- | --- |
| `satmaestro.source` | `satnogs-db` | `satnogs-db` or `celestrak`; no fallback between them |
| `satmaestro.satnogs-db.base-url` | `https://db.satnogs.org` | change it to test against a local copy |
| `satmaestro.satnogs-db.cache-ttl` | `4h` | how often a new download is tried |
| `satmaestro.satnogs-db.max-age` | `3d` | beyond, the last download is not served (503) |
| `satmaestro.satnogs-db.storage-dir` | `data/satnogs-db` | where the last download is kept; empty: not kept |
| `satmaestro.satnogs-db.user-agent` | `SatMaestro/0.1` | names the project to SatNOGS DB |
| `satmaestro.celestrak.max-age` | `3d` | same rule for CelesTrak answers |
| `satmaestro.default-groups` | `satnogs` | CelesTrak default list (source `celestrak` only) |

## Decisions and why

- **SatNOGS DB by default** (ADR 0005): SatMaestro schedules observations on SatNOGS Network,
  which uses SatNOGS DB's satellites, numbers and elements. CelesTrak's `satnogs` group missed 75
  satellites that SatNOGS offered to a real station (temporary numbers, recent launches,
  identification differences).
- **Default list = satellites with an active transmitter.** An observation on SatNOGS Network is
  made for a transmitter: a pass of a satellite without an active one can never be scheduled.
  On 2026-12-17 this keeps 1585 of the 1687 satellites.
- **Bulk download, cache 4 h, pause after an error, `User-Agent`.** SatNOGS DB documents no usage
  limit, so SatMaestro behaves as for CelesTrak: two requests per 4 hours at most, nothing after an
  error. 4 hours rather than 2 because SatNOGS DB's lists are heavier (4.5 MB together); elements
  4 hours old are still accurate to a few kilometres, far below what matters for a pass time.
- **Number from `norad_cat_id`, not from the lines**, because of temporary numbers (the lines
  belong to the tracked object, the satellite is the SatNOGS DB entry).
- **A malformed entry is skipped** (with a warning in the log), not the whole list.
- **No fallback to CelesTrak, the last download instead** (ADR 0006). A fallback changed the answer
  depending on the satellite: with SatNOGS DB down, `norad=98194` (temporary number, unknown to
  CelesTrak) failed while `norad=25544` worked, and the default list silently became CelesTrak's.
  Elements a few days old still give pass times good enough for scheduling, so the last SatNOGS DB
  download is a better substitute, as long as its age is shown.
- **Maximum age 3 days, on the download time.** It is the freshness of our copy that SatMaestro
  controls. Beyond 3 days without a successful download, something is wrong and should be noticed:
  a 503 rather than predictions that silently degrade. The TLE epoch is not used for this rule,
  since old epochs are normal for satellites that are rarely tracked.
- **Raw JSON on disk, one file.** Raw, so a parser change applies to the stored copy too and the
  data stays as SatNOGS DB published it; one file, so the two lists and their date are always
  replaced together.

## Alternatives rejected

- **Orekit's parser (`new TLE(line1, line2)`)** then conversion to `OmmElements`. Reliable, and
  used in the tests as the reference (`TleLinesTest`; also checked once against the full list of
  2026-12-17: 1687 entries, no difference). Rejected for the main path because we need
  `OmmElements` for the prefilter anyway, and because it ties the reading to Orekit's own checks
  on the catalogue field.
- **All satellites of SatNOGS DB as default list.** Simpler (one request), but includes satellites
  that cannot be observed on SatNOGS Network.
- **Per-satellite requests** (`/api/tle/?norad_cat_id=...`). Many more requests for the default
  list; the bulk list is small enough.
- **Falling back to CelesTrak for ids SatNOGS DB does not know.** Would silently mix catalogues.
- **Falling back to CelesTrak when SatNOGS DB is unreachable** (first version, ADR 0005).
  Superseded by ADR 0006, see above.
- **Storing parsed elements** instead of the raw lists, or **three files** (two lists and a date):
  see "Raw JSON on disk, one file".
- **A maximum age on the TLE epoch**: would drop satellites SatNOGS still lists and observes.

## Known limits

- **The default list is about 2.5 times longer than CelesTrak's `satnogs` group** (1585 against
  622 at the first real run). Measured on 2026-12-17 over Liège, on 8 cores: 1563 satellites left after the
  prefilter, about 11 s for 24 hours and 41 s for 72 hours. A provisional satellite-hours budget
  keeps requests bounded until the v0.2 batch: see [pass-request-budget.md](pass-request-budget.md).
- **No frequency filter yet**: a station only hears transmitters in its antenna's band. This
  belongs with stations (v0.2).
- **`sat_id` (the SatNOGS DB identifier) is not kept yet.** Scheduling observations will need it
  (ADR 0005); it is in the downloaded data.
- **`norad_follow_id`** (on 297 active transmitters, it names the tracked object whose elements a
  satellite follows) is not read: SatNOGS DB already attaches the followed object's lines in
  `/api/tle/`.
- **An outage of SatNOGS DB longer than 3 days makes the API unavailable** (503) until it comes
  back, or until someone switches to `satmaestro.source=celestrak` on purpose.
- **The stored copy needs a writable folder.** If writing fails, the download is still served,
  only the restart safety net is missing (a warning is logged). In Docker, mount `/app/data`.
- **`elementsDownloadedAt` is the oldest download of the selection**: with CelesTrak, a default
  list made of several groups may mix answers of different ages.
- **The epoch is rounded to the microsecond** (the format itself is only precise to about 1 ms).
- **Licence.** SatNOGS DB data is under CC BY-SA 4.0: SatNOGS DB must be credited wherever its
  data is shown, and data derived from it shared under the same licence.
