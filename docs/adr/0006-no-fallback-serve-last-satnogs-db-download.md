# 0006. No fallback: serve the last SatNOGS DB download

Status: Accepted (2026-12-17)
Supersedes the fallback part of [0005](0005-satellite-source-satnogs-db.md)

## Context
ADR 0005 kept CelesTrak as a fallback when SatNOGS DB is unreachable. Implementing it showed
that the fallback changes the answer depending on the satellite, without the user asking for it:
- CelesTrak does not know SatNOGS temporary numbers. With SatNOGS DB down, `norad=98194`
  failed as an unknown satellite while `norad=25544` worked with CelesTrak elements.
- The default list silently became CelesTrak's `satnogs` group, which differs from SatNOGS DB's
  list (75 satellites missing on a real station, identification differences such as GreenCube).
- Orbital elements a few days old still predict pass times well enough for scheduling, so the
  last SatNOGS DB download is a better substitute than another catalogue.

Pass requests also needed a cost limit: the SatNOGS DB default list is about 1600 satellites
(2.5 times CelesTrak's group), and the former limit of 1500 satellites refused the default request.

## Decision
- No automatic fallback from SatNOGS DB to CelesTrak.
- SatNOGS DB's TLE and transmitter lists are downloaded together, every 4 hours
  (`satmaestro.satnogs-db.cache-ttl`). When a download fails, the last successful one keeps being
  served, beyond 4 hours, and no new call is made for 4 hours.
- The last successful download is written to disk (`satmaestro.satnogs-db.storage-dir`, one file,
  replaced atomically) and read back at startup.
- Beyond a maximum age of the download (`satmaestro.satnogs-db.max-age`, 3 days), the API answers
  503. The same maximum age applies to CelesTrak answers (`satmaestro.celestrak.max-age`).
- Every answer gives the download time and age of the orbital elements; every pass gives the
  epoch of the TLE used, for information.
- CelesTrak is used only when chosen: `satmaestro.source=celestrak`, or a request for a `group`.
- Provisional, until the v0.2 batch precomputes passes: a request may compute at most
  `satmaestro.passes.max-satellite-hours` (40 000) satellites × hours, counting satellites left
  after the visibility prefilter. Beyond, a 400 explains how to shorten the window or narrow the
  selection.

## Consequences
- The same satellites and numbers whether SatNOGS DB is up or down; users see the age of the data.
- During an outage longer than 3 days, the API is unavailable rather than wrong.
- A writable folder is needed (a Docker volume on `/app/data`).
- The budget allows the whole default list over 24 hours at mid latitudes (about 1560 satellites
  over Liège, 37 500 satellite-hours, about 11 s on 8 cores), but not over 72 hours.
