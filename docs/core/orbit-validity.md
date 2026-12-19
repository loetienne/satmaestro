# Orbit validity

How SatMaestro discards satellites whose predicted orbit makes no sense, and flags passes computed
from elements that are too old to be trusted.
Decision records: [ADR 0007](../adr/0007-discard-satellites-with-an-invalid-orbit.md) (discard) and
[ADR 0008](../adr/0008-flag-passes-computed-from-stale-elements.md) (flag).

## Concepts in plain words

**Elements expire.** Orbital elements describe an orbit at one moment, the *epoch*. A satellite in
low orbit is slowly braked by the thin air it crosses (drag), so it comes down, and the lower it is,
the faster it comes down. SGP4 estimates this with a polynomial of the time since the epoch, tuned
for days, not years.

**What happens far from the epoch.** A polynomial does not know physics: far from the epoch, its
highest powers win. The computed orbit then shrinks to nothing (a satellite "under the ground"), or
goes through zero and grows again without limit. No error is raised: to the code, these are
positions like any others.

**Why it gave thousands of passes.** AENEAS's elements date from September 2023. Three years later
SGP4 puts it 203 million km away, further than the Sun, jumping across the sky: 8497 "passes" in
24 hours, when a real satellite goes round the Earth about 16 times a day at most.

**Why 120 km.** Around that altitude the air is dense enough that a satellite cannot complete many
more orbits: it re-enters within hours. Working satellites fly well above (the lowest in the default
list, around 225 km). So under 120 km, either the satellite is gone or the elements are unusable.

**Old but plausible.** Between fresh and absurd lies a grey zone: the altitude still looks right, but
the satellite is early or late on its orbit. A small error on its speed adds up at each revolution,
so the pass happens, but minutes or more away from the predicted time. Nothing in the result shows
it; only the age of the elements does. In low orbit drag makes this quick. Higher up there is almost
no air, and elements stay usable for longer.

**Revolutions per day as a measure of altitude.** The lower a satellite, the faster it goes round: the
ISS (about 420 km) makes 15.5 revolutions a day, a GPS satellite (20,200 km) 2, a geostationary one 1.
11 a day is roughly 2,200 km for a circular orbit, near the usual upper limit of low orbit (2,000 km).

## How the code works

`PassService` runs, for each satellite left by `VisibilityPrefilter`, `OrbitCheck.findProblem`
before `PassCalculator`. It computes two SGP4 positions, at the start and at the end of the window,
and returns a reason if at either of them:

| Condition | Meaning | Real example (window from 2026-12-17 23:00 UTC, 24 h) |
| --- | --- | --- |
| altitude < `satmaestro.passes.min-altitude-km` (120) | re-entered, or the model collapsed | SKYKRAFT-1: 136 km at the start, 72 km at the end |
| distance to the Earth's centre > 2 × apogee radius of the elements | the model diverged | AENEAS: 203,646,855 km, apogee at 381 km |
| SGP4 throws, or returns "not a number" | the formulas broke down | VEERY-0E |

The satellite is then skipped, with a warning giving its number, the reason and the epoch. An error
raised later, while searching for passes, has the same effect. The counts of the answer add up:

```
satellitesRequested = never visible from here (prefilter) + satellitesInvalidOrbit + satellitesComputed
```

Last safety net: over 30 passes a day (windows shorter than a day count as a day), `PassService`
logs a warning but **keeps** the passes.

**Stale elements.** For the passes that remain, `ElementsFreshness.isStale` compares the age of the
elements at the start of the pass (AOS minus epoch) with a limit. It removes nothing:

| Orbit | Stale when older than | Setting (`satmaestro.passes.*`) |
| --- | --- | --- |
| low: more than 11 revolutions per day (`low-orbit-min-revs-per-day`) | 30 days | `stale-after-low-orbit` |
| any other | 90 days | `stale-after-other-orbits` |

Each pass carries the result in `staleElements`, and the answer counts them in
`passesWithStaleElements`. Exactly 30 days, or exactly 11 revolutions, is not over the limit.

## Decisions and why

- **Both ends of the window.** A satellite may be fine at the start and re-enter before the end
  (SKYKRAFT-1). Drag only goes one way, so the two ends cover the middle for a re-entry.
- **An upper limit as well.** The altitude minimum alone keeps AENEAS and three other satellites of
  the list (SPHERE-1, NEWSAT 32, 99049). The limit follows each satellite's own apogee, so it fits a
  low orbit as well as a very elongated one.
- **Factor 2, fixed.** Drag only lowers an apogee, and the pull of the Moon and the Sun changes it by
  far less than a factor 2. A real satellite is never near the limit; a diverged one is soon far
  beyond. It is not a setting because there is nothing to tune.
- **The minimum altitude is a setting**, because it is a judgement: 120 km is the usual figure, but
  someone following a re-entry may want less.
- **No cap on passes, only a warning.** A cap would hide the cause and cut a list arbitrarily.
- **The number is in the answer**, so that a missing satellite can be explained without the logs.

- **Old elements are flagged, not discarded.** The satellite is probably still there and the pass may
  still be worth listening to; the user decides.
- **Age at the pass, not at the request.** It is the time SGP4 really extrapolates over, and it stays
  right for a window in the future. A satellite may therefore become stale during the window.
- **Two limits**, because drag depends on altitude: one limit would be too strict for high orbits or
  too lax for low ones. No satellite of the catalogue of 2026-12-17 is between 9.9 and 11.3
  revolutions per day, so the exact boundary matters little.
- **No log for stale elements**: the answer already says it.

## Alternatives rejected

- **A maximum age of the epoch.** Simple, but the right age depends on the orbit: a geostationary
  satellite tolerates months, a satellite at 200 km a few days. It would drop good satellites.
  Age is therefore used only to inform.
- **A fixed maximum altitude** (for example 1,000,000 km): keeps SPHERE-1, found at 318,591 km with
  elements that put it at 537 km.
- **Checking every position during the search**: more precise, but slows down every satellite to
  catch a few.

## Effect

Same request, same data (Liège, 24 hours from 2026-12-17 23:00 UTC, SatNOGS DB download of
2026-12-17), before and after:

| | Before | After |
| --- | --- | --- |
| Satellites computed | 1563 | 1537 (26 invalid) |
| Passes | 15143 | 6605 |

Of the 8538 passes removed, 8497 were AENEAS's and 41 belonged to four other satellites. The other
passes are identical. With both versions running side by side and requests alternated (3 pairs), the
new one took 56 to 73 % of the time of the old one. Only the ratio is given: the laptop was on
battery, and absolute times varied by a factor of two.

On the same 6605 passes, 480 (7 %) are flagged: 459 of 113 satellites in low orbit, and 21 of 7
others.

## Known limits

- **Plausible but wrong orbits are kept.** Some elements two or three years old still give an
  altitude between the limits; pass times may then be far off. `staleElements` flags them.
- **`staleElements: false` is not a guarantee.** The limits are judgements, not measured errors: at
  200 km of altitude, elements 10 days old may already be wrong.
- **An elongated orbit counts as "other"** if it makes few revolutions, even when its lowest point
  crosses the atmosphere and drag matters.
- **A window long before the epoch is not flagged**, although SGP4 is no better at going back in time.
- **Only the two ends are checked.** An orbit that is absurd only in the middle would pass.
- **Satellites dropped by the prefilter are not checked**, so they are not in
  `satellitesInvalidOrbit` even if their elements are bad.
- **The satellite-hours budget is checked before**, so it still counts the discarded satellites.
- **The warnings are repeated at each request** (26 lines for the default list).
