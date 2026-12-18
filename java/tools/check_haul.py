"""Check a single-hauler game log with a freshly assigned drop zone."""
import math
import re
import sys
from pathlib import Path

zone = None
destination = None
deliveries = 0
for number, line in enumerate(Path(sys.argv[1]).read_text(errors="replace").splitlines(), 1):
    if "[NPCFW] Cleared corpse zone" in line:
        zone = None
    assigned = re.search(r"\[NPCFW\] Set corpse zone at (\d+),(\d+),", line)
    if assigned:
        zone = tuple(map(int, assigned.groups()))
    if zone is None:
        continue
    if "[NPCFW] Corpse drag from" in line:
        destination = zone
    drop = re.search(r"\[NPCFW\] Corpse delivered at ([\d.]+),([\d.]+)", line)
    if drop:
        tile = tuple(math.floor(float(value)) for value in drop.groups())
        assert tile == zone == destination, (number, tile, zone, destination)
        destination = None
        deliveries += 1
    if "Hauler corpse plan abandoned" in line and ("phase=MOVE_ZONE" in line or "phase=DROP" in line):
        if destination and destination != zone and "corpse state changed" in line:
            destination = None
            continue
        raise AssertionError(f"Interrupted drag at line {number}: {line}")
assert destination is None, "Unfinished drag"
assert deliveries, "No confirmed deliveries after zone assignment"
print(f"{deliveries} verified corpse deliveries")
