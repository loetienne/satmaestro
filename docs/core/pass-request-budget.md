# Pass request budget (provisional)

**Provisional rule, until the v0.2 batch precomputes passes.** Decision record:
[ADR 0006](../adr/0006-no-fallback-serve-last-satnogs-db-download.md).

## The idea in plain words

`GET /api/passes` computes passes on the fly. The work grows with two things: how many
satellites are propagated, and over how many hours. Twice the satellites or twice the hours is
roughly twice the time. So the limit is on their product, the **satellite-hours**:

```
satellites computed × hours of window ≤ satmaestro.passes.max-satellite-hours (default 40 000)
```

"Satellites computed" are those left after the visibility prefilter: satellites that can never
rise above the station's minimum elevation cost nothing and are not counted. Satellites discarded
afterwards for an invalid orbit ([orbit-validity.md](orbit-validity.md)) are still counted here,
although `satellitesComputed` in the answer excludes them.

## How the code works

`PassService.findPasses` selects the satellites, runs `VisibilityPrefilter`, then checks the
budget before any propagation. Beyond it, the request is refused with HTTP 400 and a message
that says what to change, for example:

```
this request would compute 1563 satellites over 72 hours (112,536 satellite-hours), more than the
budget of 40,000 satellite-hours: shorten the window ('hours' at most 25 for these satellites) or
choose fewer satellites with 'norad' or 'group'
```

## Why 40 000

Measured on 2026-12-17 with the real SatNOGS DB default list over Liège (8 cores): 1563 satellites
after the prefilter, about 11 s for 24 hours (37 512 satellite-hours) and 41 s for 72 hours.
40 000 lets the whole default list through over 24 hours at mid latitudes, and keeps the worst
request around 12 s on that machine. A 2-core server is about 4 times slower: lower the budget
there if needed.

These times include AENEAS, whose invalid orbit took a large share of the computation; it is now
discarded ([orbit-validity.md](orbit-validity.md)), so the same request is faster.

## Alternatives rejected

- **A maximum number of satellites** (the former rule, 1500): ignores the window, so it refused
  the default list over 24 hours while letting 1500 satellites over 72 hours through (3 times more
  work).
- **A time limit on the computation**: the user would wait, then get nothing; the budget answers
  at once and says what to change.

## Known limits

- The cost per satellite-hour varies (low orbits have more passes, the adaptive step is slower
  near the horizon); the budget is an approximation.
- It is replaced in v0.2: a batch will compute passes per station every 2 hours into
  `predicted_passes`, and the API will read them instead of computing.
