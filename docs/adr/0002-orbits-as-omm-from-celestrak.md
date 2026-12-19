# 0002. Orbits in OMM format from CelesTrak

Status: Accepted (retroactive)
Partially superseded by [0005](0005-satellite-source-satnogs-db.md) (CelesTrak is no longer the
default source) and [0006](0006-no-fallback-serve-last-satnogs-db-download.md) (nor a fallback)
Decided 2026-12-14 (design of the POC), written down 2026-12-19. The alternatives below are an
analysis made when writing, not a record of a debate at the time.

## Context
SGP4 needs recent orbital elements for each satellite. They are traditionally published as two-line
text (TLE), whose catalogue number has five characters, while numbers now exceed 99999. The CCSDS
OMM format holds the same values as named fields, without that limit.

## Decision
- Read the elements from CelesTrak, in OMM as JSON, without an account.
- Take CelesTrak's `satnogs` group as the default list of satellites.
- Represent elements inside SatMaestro as `OmmElements`, whatever their source, behind the
  `OrbitalElementsSource` interface. `TleFactory` converts them to Orekit's `TLE` without going
  through the text format.
- Respect CelesTrak's usage policy: 2-hour cache, no more calls after an error, a `User-Agent` that
  names the project.

## Alternatives
- **Two-line text**: Orekit reads it directly, but fixed columns, implied decimal points and the
  Alpha-5 trick for 6-digit numbers are awkward.
- **Space-Track.org**, the origin of most of these elements: requires an account and credentials.

## Consequences
Still true:
- `OmmElements` is the single representation. Adding SatNOGS DB only took a text parser (`TleLines`).
- CelesTrak serves groups, and everything when `satmaestro.source=celestrak`.

No longer true:
- The default list and orbits come from SatNOGS DB (0005), because the `satnogs` group missed
  satellites. They arrive as two-line text, so that format had to be read after all.
