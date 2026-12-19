# 0003. Adaptive check interval

Status: Accepted (retroactive)
Decided 2026-12-14 (design of the POC), written down 2026-12-19. The alternatives below are an
analysis made when writing, not a record of a debate at the time.

## Context
Passes are found by checking the elevation at regular steps and looking for a crossing of the
station's minimum. A short step misses nothing but costs a propagation each time: a day at 10 seconds
is 8640 checks per satellite, nearly all of them while the satellite is far below the horizon.

## Decision
- Check every 10 seconds only when the elevation is between 5° below and 15° above the station's
  minimum. Elsewhere, let Orekit's `ElevationDetectionAdaptableIntervalFactory` choose a longer step,
  from the distance to that band and the satellite's fastest angular speed.
- Use the same step for rise and set, and for the culmination.
- Keep the fixed step in the code, as a reference for the tests.

## Alternatives
- **A fixed step of 10 seconds**: simplest, about 5 times slower.
- **A longer fixed step** (one minute, for example): as fast, but misses short, low passes.
- **Solving for the passes by geometry**: no steps at all, but a lot of mathematics to write and check,
  for every kind of orbit.

## Consequences
- On 300 synthetic orbits over 24 hours: the same 1206 passes, rise and set within 1 ms, 5.1 times
  faster (measured 2026-12-19).
- The gain depends on the orbit: about 7 times in low orbit, under 2 for very elongated orbits.
- A pass shorter than 10 seconds may be missed, as with the fixed step.
- The test comparing both steps must keep passing.
