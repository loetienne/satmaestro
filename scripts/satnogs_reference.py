"""Reference observations for SatnogsReferenceTest, from the SatNOGS Network API.

    python scripts/satnogs_reference.py                    # download the last 14 pages (about 10 days)
    python scripts/satnogs_reference.py observations.json  # or reuse a saved API answer

Writes src/test/resources/satnogs-network/station-3106.json. Kept, among finished observations:
the latest of each satellite, every observation next to an overlap, and those listed in ALWAYS_KEEP.

When two passes overlap, SatNOGS shortens one so that 30 seconds separate the two recordings.
The gap does not tell which of the two was shortened, so both are marked: start_next_to / end_next_to
name the other observation, and that end may not be a real rise or set.
"""
import json
import re
import sys
import time
import urllib.request
from datetime import datetime
from pathlib import Path

STATION = 3106
PAGES = 14
CUT_GAP_SECONDS = 30
# The largest time gaps with SatMaestro among the 326 observations of 2026-12-09 to 2026-12-19.
ALWAYS_KEEP = {15638188, 15638191, 15665602}
FIELDS = ("id", "norad_cat_id", "start", "end", "rise_azimuth", "set_azimuth", "max_altitude",
          "tle0", "tle1", "tle2", "tle_source")
OUTPUT = Path(__file__).parent.parent / "src/test/resources/satnogs-network/station-3106.json"


def download():
    url = f"https://network.satnogs.org/api/observations/?ground_station={STATION}&format=json"
    observations = []
    for _ in range(PAGES):
        request = urllib.request.Request(url, headers={"User-Agent": "SatMaestro/0.1"})
        # Any HTTP error (429 = too many requests) stops the script: do not insist.
        with urllib.request.urlopen(request, timeout=20) as response:
            observations += json.load(response)
            following = re.search(r'<([^>]+)>; rel="next"', response.headers.get("Link") or "")
        if not following:
            break
        url = following[1]
        time.sleep(1)
    return observations


def seconds(text):
    return datetime.fromisoformat(text.replace("Z", "+00:00")).timestamp()


observations = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8")) if len(sys.argv) > 1 else download()
started_after = {seconds(o["start"]) - CUT_GAP_SECONDS: o["id"] for o in observations}
ended_before = {seconds(o["end"]) + CUT_GAP_SECONDS: o["id"] for o in observations}

kept, seen = [], set()
for o in sorted(observations, key=lambda o: (o["start"], o["id"]), reverse=True):
    if o["status"] == "future":  # may still be rescheduled
        continue
    entry = {field: o[field] for field in FIELDS}
    entry["start_next_to"] = ended_before.get(seconds(o["start"]))
    entry["end_next_to"] = started_after.get(seconds(o["end"]))
    adjacent = entry["start_next_to"] or entry["end_next_to"]
    if o["norad_cat_id"] not in seen or adjacent or o["id"] in ALWAYS_KEEP:
        kept.append(entry)
    seen.add(o["norad_cat_id"])

OUTPUT.parent.mkdir(parents=True, exist_ok=True)
lines = ",\n".join(json.dumps(entry) for entry in kept)
OUTPUT.write_text(f"[\n{lines}\n]\n", encoding="utf-8", newline="\n")
print(len(kept), "observations,", len(seen), "satellites,",
      sum(1 for e in kept if e["start_next_to"] or e["end_next_to"]), "next to an overlap")
