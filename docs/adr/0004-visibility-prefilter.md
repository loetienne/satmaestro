# 0004. Visibility prefilter

Status: Accepted (retroactive)
Decided 2026-12-14 (design of the POC), written down 2026-12-19. The alternatives below are an
analysis made when writing, not a record of a debate at the time.

## Context
Some satellites can never be seen from a given station: one that stays near the equator never rises
over Svalbard. Searching for their passes costs as much as for the others, and finds nothing.

## Decision
- Before any propagation, `VisibilityPrefilter` compares the station's latitude with the highest
  latitude the satellite flies over, plus the distance from which it can be seen.
- Be generous on purpose: apogee altitude, the Earth's smallest radius, 2° of margin. Keeping a
  satellite for nothing costs a little time; dropping one by mistake loses passes.
- Ignore longitude.

## Alternatives
- **No prefilter**: simpler, the result is the same, only slower.
- **A tighter filter**: drops a few more satellites, at the risk of losing real passes.
- **Taking longitude into account**: only useful for satellites almost fixed in the sky
  (geostationary). The others pass over every longitude.

## Consequences
- No pass lost in the trials: 145 stations placed 0.01° beyond the limit saw nothing in 72 hours
  (measured 2026-12-19).
- The gain depends on the latitude: 22 satellites of 1585 over Liège, 167 over Svalbard (data of
  2026-12-17).
- It must never drop a satellite that can be seen: any change must keep the margins.
