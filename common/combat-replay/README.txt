PROJECT REMNANTS - COMBAT REPLAY

Record an actual fight

1. Start the game with the updated Project Remnants Java agent and mod.
2. Prepare NPCs, factions and equipment with the existing creator or debug
   spawn tools. Choose a fight location with cover and space to move.
3. Right-click near the middle of that location. Open Project Remnants >
   Combat replay > Record here. Debug mode is not required for recording.
4. The chosen area stays fixed. Let the encounter run, then use Combat replay
   > Stop and save recording. Wait for the saved notification.
5. Use Open replay viewer and Recordings folder from the same menu. Open or
   drop the saved combat-YYYY-MM-DD_HH-mm-ss-SSS.jsonl file into the viewer.

Default recording folder: C:\Users\<user>\Zomboid\CombatReplays.
If you use a custom game cache directory, CombatReplays is inside it.
Viewer location in an installed mod: common\combat-replay\index.html.
It opens locally in a modern browser. No server, account or upload is needed.
New recordings can be opened in the same viewer without restarting it.

Use the viewer

- Play, pause, change speed, drag the timeline or step through frames/events.
- Click a character or choose it from the actor list to inspect its decisions.
- Drag the map to pan. Use the mouse wheel to zoom and Fit area to reset.
- With the map focused, Space pauses/plays and arrow keys step through frames.
- Choose a floor; the capture includes the chosen floor and one above/below.
- Green path: the selected actor's recorded movement during the last 8 seconds.
  Dashed green path: recorded cover/search route waypoints, when available.
- Amber lines: native shot tracer endpoints. Red rings: confirmed character
  hit resolution. A confirmed hit can cause zero damage, for example armour.
- Amber contact: observed enemy. Violet contact: last remembered position;
  the uncertainty circle comes from the NPC's existing contact state.
- Selected actor's observations only hides other bodies unless that actor
  recorded them as visible. Remembered contacts stay at the recorded memory
  position. Switching this off restores the recorder's overall view.
- Cover overlay: chosen cover and peek points, viable (green) and rejected
  (red) evaluations. Raw action/reason codes are preserved for debugging.
- Weapon range is the equipped weapon's native effective range, with the
  preferred far distance as an inner ring. It does not guarantee a clear shot.

What this captures

The game and existing combat code run the encounter. This viewer does not
run a replacement AI or generate a new fight. It records native firearm
resolution, native visual tracer endpoints, and actual character Hit calls.
Native damage returns and health before/after are recorded separately.
Shots without a recorded character hit are not labeled as misses: a shot may
hit terrain, a vehicle, or an object outside the captured character path.

Positions and combat state are sampled every 100 ms. Playback interpolates
nearby positions only; it does not interpolate teleports, floor changes,
deaths, or long recording gaps. Decisions change at their recorded sample.
Intermediate decisions shorter than a sample can be absent. Immediate shot,
hit and cover evaluation events keep their own monotonic timestamps.

Map objects use the existing cover geometry's bounding boxes and protection
values. These are an inspection aid, not game art or a new collision model.
The map is scanned incrementally (at most 96 squares per tick, with a 1.5 ms
soft budget), then refreshed after each sweep plus a 2 second pause. Map
changes can therefore appear later than shot events. The replay never uses
a future map sample when you scrub backwards. Vehicles use frame snapshots.

Capture limits and performance

- Fixed area: 64 x 64 or 96 x 96 tile coordinate span, centred on the clicked
  location. Only physically loaded actors/geometry are available.
- Up to 128 actors per position frame, with full persistent IDs for NPCs.
  More actors produce an explicit warning in the viewer.
- Maximum 15 minutes or 128 MB per recording. Limit stops are labeled.
- Capture is off by default. While off, native hooks only check recorder state
  and delegate the original call. No world scans or recording files run.
- An asynchronous writer receives serialized values, never world objects.
  Its queue is bounded to 64 records, each at most 1 MB. If it falls behind,
  recording stops with an error rather than silently dropping events.
- Files flush once per second. Incomplete recordings can be opened; complete
  JSON lines are recovered and a visible warning explains missing data.
- Live encounter frame-time profiling is still required. Recording adds
  work, especially with many actors; this is an optional diagnostic tool.

Testing

Native compatibility, writer, hit delegation and Lua menu controls are covered
by npcfw.debug.CombatReplayTest in the normal build. It writes a synthetic
fixture into build/replay-test and explicitly labels it as test data.
The viewer parser tests run with node tests/combat_replay_test.cjs.
The optional browser test runs with node tests/combat_replay_browser.cjs.
Set REPLAY_BROWSER to a Chromium executable if Microsoft Edge is elsewhere.
The viewer itself does not require Node.js.

First installed-game checks

Record a short 2-vs-2 fight near a wall, window and furniture. Check that:
1. All four NPCs appear with the correct names and factions.
2. A shot and its confirmed hit have the same shot number in the JSONL.
3. Changing weapon updates range and ammunition in the next sample.
4. Losing sight leaves a remembered contact; hidden movement does not move it.
5. Timeline scrubbing restores old positions, decisions and map samples.
6. Starting a second recording creates a separate clearly named file.
7. Turning recording off leaves combat behaviour unchanged.

Only installed-game testing can validate complete encounters with your
current mod list. Automated fixtures do not establish engine equivalence.
