# 0007. Discard satellites whose orbit is invalid over the window

Status: Accepted (2026-12-19)

## Context
SatNOGS DB keeps elements that nobody updates any more (years old), and lists satellites that are
re-entering. SGP4 does not refuse them: it returns positions that make no sense. On 2026-12-17, over
Liège and 24 hours, AENEAS (elements of September 2023) alone gave 8497 of the 15143 passes: SGP4
put it 203 million km away. Other satellites ended thousands of kilometres under the ground.

## Decision
- Before computing passes, the position is checked at the start **and** at the end of the window.
  The satellite is discarded, with a warning in the log, if at either end:
  - its altitude is under `satmaestro.passes.min-altitude-km` (120 km by default);
  - or its distance to the Earth's centre is over twice the apogee radius of its elements (fixed);
  - or SGP4 fails (an error, or a position that is not a number).
- The answer counts them in `satellitesInvalidOrbit`; `satellitesComputed` excludes them.
- There is no cap on the number of passes. Over 30 passes a day, a warning is logged and the passes
  are kept.

## Consequences
- The altitude minimum alone would have kept AENEAS: old elements can diverge upwards as well as
  downwards, hence the second condition.
- 26 of the 1585 satellites of the default list are discarded on the data of 2026-12-17. The passes
  of all the others are unchanged.
- A satellite whose elements are old but still give a plausible altitude is kept, even though its
  pass times may be wrong. The epoch given with each pass shows it.
- Two more SGP4 positions per satellite, which is negligible next to the search for passes.
