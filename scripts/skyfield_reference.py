"""Reference passes for PassCalculatorTest, computed with Skyfield (an independent SGP4 implementation).

    pip install skyfield
    python scripts/skyfield_reference.py

The Java test expects Orekit to agree with these values within 2 seconds and 0.1 degree.
"""
from skyfield.api import EarthSatellite, load, wgs84

ts = load.timescale(builtin=True)
line1 = "1 25544U 98067A   08264.51782528 -.00002182  00000-0 -11606-4 0  2927"
line2 = "2 25544  51.6416 247.4627 0006703 130.5360 325.0288 15.72125391563537"
iss = EarthSatellite(line1, line2, "ISS (ZARYA)", ts)
station = wgs84.latlon(50.6, 5.6, elevation_m=180)

start = ts.utc(2008, 9, 20, 12, 25, 40.104192)
end = ts.utc(2008, 9, 21, 12, 25, 40.104192)
times, events = iss.find_events(station, start, end, altitude_degrees=10.0)
for t, event in zip(times, events):
    altitude, azimuth, _ = (iss - station).at(t).altaz()
    label = ("AOS", "TCA", "LOS")[event]
    print(label, t.utc_iso(places=3), f"el={altitude.degrees:.3f}", f"az={azimuth.degrees:.3f}")
