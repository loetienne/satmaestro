# SatNOGS DB fixtures

Reduced copies of `https://db.satnogs.org/api/tle/?format=json` and
`https://db.satnogs.org/api/transmitters/?format=json`, taken on 2026-12-17: four satellites
(ISS 25544, temporary number 98194, 6-digit number 101126, 58753 without transmitter) and six
of their transmitters.

`broken-orbits.json` holds two entries of the same TLE list that SGP4 could not extrapolate to that
day: AENEAS (38760, elements of 2023) and SKYKRAFT-1 (55041, about to re-enter).

Source: [SatNOGS DB](https://db.satnogs.org), Libre Space Foundation, licensed under
[CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/).
