# Orbit propagation

How SatMaestro computes where a satellite is at a given time.
Decision records: [ADR 0001](../adr/0001-orekit-and-sgp4.md) (Orekit and SGP4) and
[ADR 0002](../adr/0002-orbits-as-omm-from-celestrak.md) (OMM format).

Related: [where the elements come from](orbital-elements-sources.md),
[finding passes](pass-detection.md), [when elements are too old](orbit-validity.md).

## Concepts in plain words

**Propagation is a pure function.** `position = sgp4(elements, time)`. The elements are a snapshot of
the orbit at one moment, the *epoch*. SGP4 does not simulate step by step from there: it is a set of
formulas, so asking for a position in three days costs the same as in three seconds.

**The elements.** Six numbers are enough to describe an orbit and the satellite's place on it:

| Field of `OmmElements` | What it says |
| --- | --- |
| `meanMotionRevPerDay` | revolutions per day, hence the size of the orbit |
| `eccentricity` | its shape: 0 is a circle, near 1 a very elongated ellipse |
| `inclinationDeg` | tilt against the equator, hence the highest latitude flown over |
| `raanDeg` | direction in which the tilted plane faces |
| `argPerigeeDeg` | where the lowest point (perigee) is, within that plane |
| `meanAnomalyDeg` | where the satellite is along the orbit at the epoch |

A seventh, `bstar`, says how strongly the air brakes this satellite (drag).

**Size from speed.** The size of the orbit is not published because it follows from the mean motion:
the closer to the Earth, the faster the satellite. This is Kepler's third law, `a³ = µ / n²`, with `a`
the mean distance to the Earth's centre, `n` the mean motion in radians per second, and `µ` a constant
(the Earth's mass times the gravitational constant). For the ISS, 15.5 revolutions a day give
6795 km from the centre, about 420 km above the ground.

**Why a model at all.** Around a perfect, airless sphere, the ellipse would never change. The real
Earth bulges at the equator, which slowly turns the orbital plane, and its upper atmosphere slows low
satellites. SGP4 is a fast approximation of these effects. For orbits of 225 minutes or more, its
extension SDP4 adds the pull of the Moon and the Sun.

**Elements and model go together.** The published elements are *mean* elements: the small wobbles of
each revolution have been averaged out, in the precise way SGP4 puts them back. Think of a format that
only its own decoder can read: feeding these values to another model, even a better one, gives a worse
answer.

**Two frames.** SGP4 gives positions in **TEME**, axes that do not turn with the Earth. A station does
turn with it. Its position is fixed in **ITRF**, axes attached to the ground. To compare the two, one
must know how far the Earth has turned at that instant. A third, local frame, centred on the station,
then gives what a user wants: **elevation** (0° at the horizon, 90° overhead) and **azimuth** (0°
north, 90° east).

**Several clocks.** Physics needs a clock that never jumps. UTC does: leap seconds are added to keep it
close to the Earth's rotation, which is slightly irregular. A satellite in low orbit covers about
7.5 km per second, so one wrong second is visible. Orekit's `AbsoluteDate` is a point on the continuous
scale; UTC is only used to read and write dates.

## How the code works

```
OmmElements ──TleFactory──> Orekit TLE ──TLEPropagator──> position (TEME)
                                                             │ Earth orientation (OrekitData)
                                        elevation, azimuth <─┘ seen from the station
```

**`OmmElements`** is the only representation of an orbit in SatMaestro, with the units of the OMM
format. CelesTrak provides it directly; `TleLines` builds it from the text lines of SatNOGS DB.

**`TleFactory.fromOmm`** builds Orekit's `TLE` object from those fields, without writing text lines.
Despite its name, that object is just the container SGP4 reads. The work is in the units, since Orekit
wants radians and seconds:

| Value | Published as | Multiplied by |
| --- | --- | --- |
| angles | degrees | π / 180 |
| mean motion | revolutions per day | 2π / 86,400 |
| its first derivative | revolutions per day², **already divided by 2** | 2 × 2π / 86,400² = π / 1.86624 × 10⁹ |
| its second derivative | revolutions per day³, **already divided by 6** | 6 × 2π / 86,400³ = π / 5.3747712 × 10¹³ |

The last two are the trap: the format publishes half and a sixth of the derivatives, hence the factors
2 and 6. SGP4 itself does not use them (it uses `bstar`), so a mistake there would not move the
satellite, and only `TleFactoryTest` on the first one would show it.

An unreadable international designator (`1998-067A`) leaves the launch fields empty. They only
identify the object and play no part in the computation.

**`TLEPropagator.selectExtrapolator`** (Orekit) chooses SGP4 or SDP4 from the period.

**`OrekitData.load`** registers the reference files, from a folder or a zip. Two kinds matter here:

- **leap seconds** (`tai-utc.dat`), to convert UTC;
- **Earth orientation parameters** (files published by the IERS, the service that measures the Earth's
  rotation), for the passage from TEME to ITRF.

The rest of `orekit-data` (gravity field, tides, space weather, positions of the planets) serves more
precise models and is not used by SGP4.

- *Once per JVM*: Orekit keeps the data in a global context. A second call with the same path does
  nothing; with another path, it fails rather than mix two sets.
- *Fails at startup*: `AppConfig` calls it when creating `PassCalculator`, and `load` immediately
  builds the UTC scale and the ITRF frame. A missing folder therefore stops the application with a
  message naming the script to run, instead of breaking the first request.

**The station** is a `GroundStation`: latitude, longitude and altitude on WGS84, the ellipsoid GPS
uses, and the minimum elevation.

## Accuracy

Two different questions:

1. **Is SGP4 computed correctly?** Yes: Skyfield, an independent implementation, gives the same passes
   within 0.07 s and 0.002° ([details](pass-detection.md#validation)).
2. **Is the satellite really there?** Only roughly. As an order of magnitude, elements are good to about
   a kilometre at their epoch, and the error grows by a few kilometres per day in low orbit, mostly
   along the path. At 7.5 km per second, that is mainly a satellite early or late by a fraction of a
   second to a few seconds, which is ample to start a recording. These figures are the commonly quoted
   ones; SatMaestro has not measured them.

## Decisions and why

- **SGP4, because the catalogues are made for it** (ADR 0001).
- **Orekit rather than SGP4 alone**: most of the difficulty is in time, frames and event detection.
- **One internal format, OMM** (ADR 0002): named fields, explicit units, no limit on catalogue numbers.
- **From fields to `TLE` without text**: text lines would mean rounding, checksums and 5-character
  numbers. `TleFactoryTest` checks that both ways put the ISS at the same place, within 1 mm after a day.
- **No Spring in `orbit`**: it can be used in a batch, or tested without starting an application.
- **Simplified Earth orientation**: `getITRF(IERS_2010, true)` ignores the effect of tides on the
  Earth's rotation, which is tiny compared with the kilometre of SGP4.

## Alternatives rejected

- **Numerical propagation**: no gain without a precise initial state, and much slower.
- **SGP4 written by hand**: much to validate for nothing new.
- **Data inside the jar**: 39 MB that age, and could not be refreshed without a new build. The Docker
  image does contain a copy, taken when it is built.

## Known limits

- **SGP4 never says "I don't know".** Far from the epoch it returns absurd positions without an error:
  see [orbit-validity.md](orbit-validity.md).
- **Manoeuvres are unknown.** A satellite that fires its engine leaves its predicted orbit until new
  elements are published.
- **The reference data ages.** The copy of December 2026 has measured values to 2026-11-26 and
  predictions to 2027-12-03. Beyond, Orekit applies no correction, without an error. The difference
  between UTC and the Earth's real rotation is kept under 0.9 s, so the ground would be misplaced by
  about 400 m at most at the equator: small here, but refresh the data every few months
  (`scripts/fetch-orekit-data.sh`). A new leap second would also be missed.
- **One data set per JVM**: changing it requires a restart.
