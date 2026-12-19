# Pass detection

How SatMaestro finds when a satellite can be seen from a station.
Decision records: [ADR 0003](../adr/0003-adaptive-check-interval.md) (adaptive step) and
[ADR 0004](../adr/0004-visibility-prefilter.md) (prefilter).

Related: [how a position is computed](orbit-propagation.md),
[which orbits are discarded or flagged](orbit-validity.md), [request budget](pass-request-budget.md).

## Concepts in plain words

**A pass** is the time a satellite spends above the station's minimum elevation. Three moments matter:

- **AOS** (acquisition of signal): it rises above the minimum;
- **TCA** (time of closest approach): here, its highest point, the *culmination*;
- **LOS** (loss of signal): it goes back under the minimum.

The minimum is rarely 0°: near the horizon there are buildings, trees, and much more air and distance
to cross.

**Finding a crossing.** The elevation is a function of time, with no simple formula for "when is it
10°?". So we look for a change of sign of `f(t) = elevation(t) − minimum`:

1. *step*: evaluate `f` at regular times, until two neighbours have opposite signs;
2. *refine*: narrow the interval between them down to the crossing, as a binary search would.

Orekit calls `f` an **event detector**. Negative to positive is a rise, positive to negative a set.

**Finding the highest point** is the same problem. At the top, the elevation stops growing and starts
falling: its *rate of change* goes from positive to negative. A second detector watches that rate.

**The step is the whole trade-off.** If a satellite rises and sets between two checks, both see it
below and the pass is lost. A short step is safe but expensive, since each check is a propagation.

## How the code works

```
PassService   select → VisibilityPrefilter → budget → in parallel, per satellite:
                  OrbitCheck → PassCalculator → flag stale elements
              → merge and sort by AOS
```

### `PassCalculator`

1. It creates the station's local frame and two detectors: `ElevationDetector` (rise, set) and
   `ElevationExtremumDetector` (culmination), both refined to 1 ms.
2. It computes the state at the start of the window, **before** attaching the detectors. Otherwise
   events between the epoch and the window would be recorded too.
3. It propagates over the window. An `EventsLogger` records the events, and the detectors are told to
   continue after each one (some stop at the first by default).
4. It reads the events in order of time, as a small state machine:

| Event | Action |
| --- | --- |
| rise | open a pass |
| culmination, a pass being open | keep it if it is the highest point so far |
| set | close the pass |
| lowest point, or culmination below the minimum | ignore |

`PassBuilder` keeps the highest point because a pass can have several culminations, for a satellite
on a high orbit.

### Passes cut by the window

- Already above the minimum at the start: a pass is opened there, with `startsBeforeWindow = true`.
- Still above at the end: it is closed there, with `endsAfterWindow = true`.

For these, AOS or LOS is the edge of the window, not a real rise or set. The highest point is the
highest *within the window*, possibly its edge. A geostationary satellite seen from the station gives a
single pass, the whole window, with both flags.

### The adaptive step

A satellite in low orbit is below the horizon most of the time. Checking it every 10 seconds when it is
on the other side of the Earth is useless: it cannot appear within 10 seconds.

- Elevation between **5° below** and **15° above** the minimum: a check every **10 seconds**.
- Elsewhere: `distance to that band ÷ highest angular speed`, and never less than 10 seconds. The speed
  is the satellite's at its lowest point, where it is fastest, plus the Earth's rotation.

Example, for the ISS and a minimum of 10°: the band starts at 5°. The ISS turns at 0.065° per second,
the Earth at 0.004°. When it is at −45°, there are 50° to go: the next check is 50 / 0.069 ≈ 720
seconds later, instead of 72 checks.

The speed used is the one seen from the Earth's centre. A satellite passing overhead looks much faster
from the station, so above the band the step may jump over the set. It is not lost: the next check finds
the satellite below, sees the change of sign, and refines. Only a set *and* the next rise within a
single step would go unnoticed, and they are more than an hour apart in low orbit.

Measured on 2026-12-19, adaptive against fixed 10-second step, 24 hours from Liège, minimum 10°, on 300
synthetic orbits (55 % sun-synchronous, 13 % like the ISS, the rest of every kind):

| | |
| --- | --- |
| Passes | 1206 with both, the same number for every satellite |
| Largest gap on AOS and LOS | 1 ms (the precision asked for) |
| Largest gap on maximum elevation | 0.00002° |
| Speed | 5.1 times faster |

By kind of orbit: about 7 times faster in low orbit, 3 for navigation satellites, 1.6 for very
elongated orbits. For these the formula takes the speed at the lowest point, while they spend most of
their time far away and slow: safe, but wasteful.

### The prefilter

`VisibilityPrefilter` answers without any propagation: *can this satellite ever be seen from this
latitude?*

1. **How far north does it fly?** An orbit tilted by 51.6° never flies over a latitude above 51.6°. For
   an inclination over 90° (an orbit going against the Earth's rotation), it is 180° minus the
   inclination.
2. **From how far is it seen?** From high up, one is seen from further away. With `R` the Earth's
   radius, `r` the satellite's distance to the Earth's centre and `e` the minimum elevation, the
   distance on the ground, as an angle at the Earth's centre, is `acos(R × cos e / r) − e`. It comes
   from the triangle station, satellite, Earth's centre.
3. **Compare**: the satellite is kept if `station latitude ≤ highest latitude + reach + 2°`, the same
   way in both hemispheres.

For the ISS and a minimum of 10°: 51.6 + 13.0 + 2 = 66.6°. Liège (50.6°) keeps it, Svalbard (78.2°)
drops it.

Every approximation goes the safe way: highest altitude of the orbit, smallest radius of the Earth, 2°
of margin. Elements whose orbit is entirely below the ground are dropped as well.

Measured on 2026-12-19, on 150 synthetic orbits and minimum elevations of 0, 10 and 30°, over 72 hours.
145 of the 450 combinations have a limit between the equator and the pole; the others are visible up to
the pole.

- Station **0.01° beyond** the limit: no pass in any of the 145 cases. The filter loses nothing.
- Station **3° inside** the limit: at least one pass in 110 cases of 145. The filter is therefore not
  far from the real limit. The 35 others are satellites kept for nothing: mostly geostationary ones on
  the wrong side of the Earth, transfer orbits, and intermediate orbits.

### In parallel

Satellites do not depend on each other, so `PassService` uses a parallel stream. It is safe because
nothing mutable is shared: each call to `computePasses` creates its own propagator, detectors and local
frame, and `PassCalculator` only holds the shape of the Earth, which never changes. The only global
state, the Orekit data, is loaded before. Passes are then sorted by AOS and NORAD number, so the answer
does not depend on which core finished first.

## Validation

Two references, for two different questions:

| | Skyfield (`PassCalculatorTest`) | SatNOGS Network (`SatnogsReferenceTest`) |
| --- | --- | --- |
| What | an independent implementation of SGP4 | the passes announced for a real station |
| Question | do we compute correctly? | do we agree with the network we schedule on? |
| Data | 5 ISS passes in one day, over Liège | 66 observations of 46 satellites, station 3106 |
| Largest gap | 0.07 s, 0.002° | 3.0 s, 0.18° |
| Tolerance | 2 s, 0.1° (0.5° on azimuths) | 5 s, 0.3° |

The SatNOGS gaps were measured on 326 observations, from which the 66 were chosen; the median is 0.4 s
and 0.005°. SatNOGS seems to cut its times to the second, which explains up to 1 s. The cause of the few
gaps of 2 to 3 s is not known. Ends that SatNOGS may have cut to separate two overlapping observations
are only checked to lie inside the pass.

**What this does not prove.** All three use SGP4 with the same elements, so they would be wrong
together. Neither reference measures the distance to the real satellite
([accuracy](orbit-propagation.md#accuracy)).

Other tests: adaptive against fixed step on six kinds of orbit, passes cut by each end of the window,
and the prefilter on typical cases.

## Decisions and why

- **Orekit's detectors rather than our own loop**: refining, ordering and edge cases are already solved.
- **10 seconds near the minimum**: a useful pass lasts minutes; one under 10 seconds is worth nothing.
- **The band follows the station's minimum**: Orekit's default is around the horizon (−5° to +15°). With
  a minimum of 30°, the fine step would be in the wrong place.
- **A generous prefilter**: a satellite kept for nothing costs milliseconds, one dropped by mistake is a
  missed pass that nobody notices.
- **The fixed step stays in the code**, package-private, as the reference of the adaptive one.
- **Cut passes are kept and flagged**, so that a pass under way is not hidden.

## Alternatives rejected

- **A longer fixed step**: misses short passes.
- **Sampling the elevation and keeping the highest sample**: up to one step of error on each time,
  instead of 1 ms.
- **Longitude in the prefilter**: only helps with satellites nearly fixed in the sky.
- **One thread per satellite**: the work is pure computation, so more threads than cores brings nothing.

## Known limits

- **A pass shorter than 10 seconds may be missed.**
- **The adaptive step is an estimate, not a proof**: it has been compared with the fixed step, not
  demonstrated for every possible orbit.
- **The horizon is a circle**: one minimum elevation in every direction, no relief or building.
- **Refraction is ignored**: the air bends rays, and a satellite at the horizon appears about 0.5°
  higher. Negligible from 10°.
- **The parallel stream uses the JVM's common pool**: simultaneous requests share the same cores and slow
  each other down. The [request budget](pass-request-budget.md) limits this until the v0.2 batch.
- **A visible pass is not a received signal**: nothing is said about frequency, power or whether the
  satellite is transmitting.
