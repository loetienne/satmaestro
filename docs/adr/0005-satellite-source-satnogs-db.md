# 00001. Satellite list and orbits come from SatNOGS DB

Status: Accepted (2026-12-17)
Partially superseded by [0006](0006-no-fallback-serve-last-satnogs-db-download.md) (the fallback part)

## Context
The POC reads satellites and orbital elements from CelesTrak's `satnogs` group.
A comparison with the Future Passes of SatNOGS station 3106 (DEX-ONE) showed:
- for the 74 passes present on both sides, maximum elevation matches within 0.05°;
- 95 SatNOGS passes (75 satellites) are missing from SatMaestro because these satellites
  are not in the CelesTrak group: SatNOGS temporary IDs (98xxx, 99xxx) for satellites not yet
  identified, recent launches, new 6-digit catalog numbers, older satellites with amateur
  transmitters, and identification differences (GreenCube is 53106 in SatNOGS, 53109 in CelesTrak).

SatMaestro schedules observations on SatNOGS Network, which identifies satellites by
SatNOGS DB IDs and uses SatNOGS DB orbits.

## Decision
- Satellites and orbital elements come from SatNOGS DB (TLE API), behind the existing
  `OrbitalElementsSource` interface.
- CelesTrak stays available as a second source, for pass prediction outside SatNOGS
  and as a fallback when SatNOGS DB is unreachable.
- Scheduling SatNOGS observations always uses SatNOGS DB IDs, whatever the user's choice.

## Consequences
- Same satellites, IDs and orbits as the network: no mismatch when sending observations.
- New dependency on the SatNOGS DB API: cache, back-off and fair use as for CelesTrak.
- SatNOGS DB serves TLEs (not OMM): add a TLE-lines parser next to `TleFactory`.
- The reference tests must cover a temporary-ID satellite and a 6-digit catalog number.