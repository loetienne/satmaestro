# 0008. Flag passes computed from stale elements

Status: Accepted (2026-12-19)

## Context
[ADR 0007](0007-discard-satellites-with-an-invalid-orbit.md) discards satellites whose orbit is
absurd, but keeps those whose elements are old and still give a plausible altitude, although their
pass times may be wrong. `elementsEpoch` shows it, but every client had to know how old is too old,
and that depends on the orbit. Many of these satellites are still listed by SatNOGS DB.

## Decision
- Each pass has a boolean `staleElements`, true when the elements are older, at the start of the pass
  (AOS), than:
  - 30 days for a low orbit, meaning more than 11 revolutions per day;
  - 90 days for any other orbit.
- The three values are settings: `satmaestro.passes.stale-after-low-orbit`,
  `stale-after-other-orbits` and `low-orbit-min-revs-per-day`.
- The answer counts the flagged passes in `passesWithStaleElements`.
- This only informs: no satellite and no pass is removed.

## Consequences
- Clients, and later the planner, can prefer reliable passes without knowing orbital mechanics.
- On the data of 2026-12-17 over Liège and 24 hours, 480 of 6605 passes are flagged.
- The age is taken at the pass, not at the request, so a satellite may become stale during the window.
- The limits are judgements, not measured errors: an unflagged pass is not guaranteed to be accurate.
