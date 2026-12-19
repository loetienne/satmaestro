# 0001. Orekit and SGP4 to predict satellite positions

Status: Accepted (retroactive)
Decided 2026-12-14 (design of the POC), written down 2026-12-19. The alternatives below are an
analysis made when writing, not a record of a debate at the time.

## Context
SatMaestro must predict when hundreds of satellites rise above a station. Public catalogues publish
orbits as mean elements, made to be used with one model, SGP4. Beyond the model itself, the
prediction needs time scales (leap seconds), reference frames (the Earth turns under the orbit) and a
way to find the instant a satellite crosses an elevation. The backend is in Java.

## Decision
- Propagate with SGP4, through Orekit's `TLEPropagator`, which picks the deep space version (SDP4) for
  periods of 225 minutes or more.
- Use Orekit too for time scales, frames and event detection.
- Keep all Orekit code in the `orbit` package, without any Spring dependency.

## Alternatives
- **SGP4 written by hand, or a small SGP4-only library**: the formulas are public, but frames, time
  scales and event detection would remain to be written and validated.
- **Numerical propagation** (integrating the forces): more accurate with a precise initial state, which
  the catalogues do not give. Slower, and no better from mean elements.
- **A Python service using Skyfield**: a second language and a service to deploy. Skyfield is used
  instead as an independent reference in the tests.

## Consequences
- The results agree with Skyfield within 0.07 s and 0.002°, and with SatNOGS within about 3 s.
- Accuracy is limited by the elements and by SGP4: kilometres, growing with the age of the elements.
- Orekit needs reference data files (`orekit-data`), to be downloaded and refreshed.
- SGP4 raises no error when it is used too far from the epoch: see
  [0007](0007-discard-satellites-with-an-invalid-orbit.md) and
  [0008](0008-flag-passes-computed-from-stale-elements.md).
