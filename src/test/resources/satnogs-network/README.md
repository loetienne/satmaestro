# SatNOGS Network fixture

`station-3106.json`: finished observations of station 3106 (DEX-ONE: 50.469° N, 5.718° E, 162 m,
minimum horizon 15°) from 2026-12-09 to 2026-12-19, reduced from
`https://network.satnogs.org/api/observations/?ground_station=3106&format=json`. Each one carries
the TLE SatNOGS stored with it and the pass SatNOGS announced.

`start_next_to` and `end_next_to` are added by us: another observation exactly 30 seconds away. SatNOGS
leaves that gap when it shortens one of two overlapping observations, so that end may not be a real
rise or set. Made by `scripts/satnogs_reference.py`, which gives the selection rule.

Source: [SatNOGS Network](https://network.satnogs.org), Libre Space Foundation and contributors,
licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/).
