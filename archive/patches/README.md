# MacOS v0.3.2 compatibility patch

This directory documents how the frozen v0.3.2 reference was made. For current
development use the [Java source build](../../java/README.md). The legacy script
uses the historical v0.3.1 JAR and the shared checks in `java/tools/`.
It requires a new output file and refuses to replace existing files.

To reproduce the historical patch separately, run this from the repository
root with the v0.3.1 tag and JDK 25.

```sh
out=$(mktemp -d /private/tmp/remnants-patch.XXXXXX) &&
    OUTPUT="$out/NPCFW.jar" sh archive/patches/build.sh &&
    shasum -a 256 baseline/NPCFW.jar "$out/NPCFW.jar"
```

Alternatively set `ECJ_JAR` to an absolute path to Eclipse Compiler 3.42.0
and use the ARM64 Java 25 runtime bundled with the game. The script uses
ASM from the baseline agent and the installed game JAR. No downloads are made.

- `PZ_JAVA_DIR` overrides the Steam app's Contents/Java directory.
- `BASE_JAR` supplies a local v0.3.1 agent instead of reading the Git tag.
  Patch.java pins its SHA-256 and checks the expected changes.
- `OUTPUT` selects the output file. Use a new path in a temporary
  directory outside the repository. The script never starts the game.

## Scope

The upstream implementation version stays v0.3.1. The separate manifest
attribute Project-Remnants-MacOS-Version records the local adaptation.

| Area | Change for Build 42.23.0 |
| --- | --- |
| Sleep and leisure | Iterate IsoPlayer.getPlayers() through List at all three call sites. |
| Trait and vehicle compatibility | Read file and filename via Prototype.origin at six sites. |
| Remote chunk loading | Remove the obsolete updateBuildings call while retaining doLoadGridsquare and cache setup. |
| CombatManager | Match the NPC test in calculateHitData on IsoLivingCharacter and keep the other check in attackCollisionCheck unchanged. |

Scan.java reads all 982 class files, including their constant pools and direct
instructions. Against 42.23.0 (bda9fe80f6), 16,804 distinct member references
including internal framework calls produced seven caller/member findings in
v0.3.1 and zero in v0.3.2. VerifyHook.java additionally applies the CombatManager
transformer in memory and checks its output. Reflection, arbitrary Lua calls,
other dynamic hooks and gameplay semantics require separate runtime testing.

## Single-player verification on 2026-12-16

The test used two converted copies of a disposable sandbox in a separate
cache with Steam disabled. A temporary Lua probe called the same sleep
eligibility and order functions as the context menu. It did not set sleep
state or move the NPC. The probe is excluded from the mod.

| Test | Observation |
| --- | --- |
| Manual | Assigned the resident to bed 8038,11555,0. Both eligibility and order succeeded. The NPC walked there and isAsleep() became true at frame 574. |
| Save and reload | Same NPC ID, resident status and bed. After furniture recovery, sleep resumed at frame 188 with wakeHour 17.789423 unchanged. |
| Automatic | With self-care enabled and fatigue set to 0.99, the resident stopped watching TV and went to bed without an order. Sleep began at frame 716. |

The final run logged a successful CombatManager transformation. No combat,
remote streaming or third-party mod scenarios were exercised separately.
The game logged font, map metadata and other asset diagnostics during loading.
See the [filtered runtime log](sleep-42.23.log.txt) for the sleep checks.

Tested agent SHA-256: `c8cd5c140b586af0d9e4066de856535f7eae446458885bee245ed65bdb5c3567`.
