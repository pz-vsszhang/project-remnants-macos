# Project Remnants MacOS

A private macOS adaptation of Project Remnants for **Project Zomboid on Apple Silicon**.
Create companions, give orders, and assign residents to a safehouse in single-player.
This edition includes the patched Java agent, Simplified Chinese menus, and a fix
that restores the faction window when it becomes detached from the game UI.

| Component | Tested configuration |
| --- | --- |
| Mod ID | `ProjectRemnantsMacOS` |
| Game | Project Zomboid Build 42.23.0, single-player |
| Mac | Apple M1 with 8 GB of unified memory |
| Runtime | Game-bundled ARM64 Java 25 |

Other M-series Macs have not been benchmarked. Multiplayer and dedicated servers
are outside the tested scope.

**MacOS v0.3.3** targets Build 42.23.0. Use the v0.3.1 tag for 42.22.2.

Building loot orders fill the equipped backpack first, then other worn
containers, hand-held bags and finally the main inventory. Each item goes
to the first suitable destination. A smaller find can still fill a gap.
NPCs account for each bag's weight reduction and may enter the first heavy
load level. They skip items that would bring their load to 125% or more
of their current normal carrying limit. This also applies to specific
building searches. The save format remains 28.

The v0.3.2 Java agent adapted player enumeration, Lua script origins, remote
chunk loading and the CombatManager hook. See the [v0.3.2 compatibility
notes](archive/patches/README.md) for details. **Back up the entire world before upgrading.** The first
successful NPC save upgrades the records to format 28. Older agents cannot
safely read the upgraded world. See [NPC save compatibility](java/README.md#npc-save-compatibility)
for backup names, blocked saves and rollback.

## Development workflow

**[Java source](java/src/npcfw) is the source of truth for NPCFW changes.**
The mod loads the source-built release at the repository root.

| Path | Role |
| --- | --- |
| `NPCFW.jar` | Source-built release included in the Steam installation below |
| `java/build/NPCFW.jar` | Local candidate for isolated testing |
| `baseline/NPCFW.jar` | Frozen MacOS v0.3.2 agent for comparison only |
| `java/tools/` | Build checks, including Scan and VerifyHook |
| `archive/patches/` | Historical binary patch and test records |

1. Edit `java/src/npcfw/` and the corresponding Lua code in `42/media/lua/`
   or `media/lua/`.
2. Run `./java/build.sh --compare` from the repository root. This checks the
   candidate against the frozen baseline, including 17 class transformations.
3. Follow the [isolated test procedure](java/README.md#isolated-game-test).
   Verify the change and save reload. Record the tested candidate SHA-256.
4. Run `./java/build.sh --release` to rebuild, repeat the checks and update
   the root JAR. Confirm the hash matches the tested candidate before
   installing it with the matching Lua files. This command only updates the
   local checkout.

See the [Java development guide](java/README.md) for setup and intentional
hook changes.

## Install and launch with Steam

### 1. Install the local mod

Quit the game. Open Terminal in the root of this repository, alongside
`NPCFW.jar` and `mod.info`. Run the following commands for a fresh install.

```sh
dest="$HOME/Zomboid/mods/ProjectRemnantsMacOS"
mkdir -p "$HOME/Zomboid/mods"
if [ -e "$dest" ]; then
    echo "Existing installation found at $dest. No files copied."
else
    mkdir "$dest" && rsync -a NPCFW.jar 42 common media mod.info ProjectRemnantsIcon.png icon.png preview.png "$dest/"
fi
```

For an update, move the previous installation outside `~/Zomboid/mods` as a
backup before running the commands again. The installed folder should contain
`NPCFW.jar`, `mod.info`, `42/`, `common/`, and `media/` directly.

### 2. Configure the Java agent

Run this command in Terminal to print the launch option for your Mac.

```sh
printf '%s\n' "-javaagent:$HOME/Zomboid/mods/ProjectRemnantsMacOS/NPCFW.jar --"
```

In **Steam → Library → Project Zomboid → Properties → General → Launch Options**,
paste the **printed line**. Keep the trailing `--`. If you already have a
Project Remnants agent entry, replace it so the agent loads only once.
Keep unrelated game arguments after `--`.

## Troubleshooting

| Symptom | What to check |
| --- | --- |
| The mod is missing from the list | Check that `~/Zomboid/mods/ProjectRemnantsMacOS/42/mod.info` exists without an extra nested folder. |
| The framework is unavailable | Check the absolute JAR path in Steam, then fully quit and restart the game. |
| The framework is ready but the menu is missing | Check the selected save's mod list and confirm that only the MacOS edition is enabled. |
| Chinese characters appear as boxes | The included translations use the game's fonts. A compatible Chinese font mod may be needed for missing glyphs. |

## Upstream and credits

This unofficial adaptation is based on [Project Remnants by Datpat on Steam Workshop](https://steamcommunity.com/sharedfiles/filedetails/?id=3738362476)
(Workshop ID `3738362476`, original mod ID `ProjectRemnants`). The Workshop
baseline was **v0.3.0**. The frozen MacOS v0.3.2 reference was made by
patching **NPCFW.jar v0.3.1** from the separate patch archive. The bundled
agent is compiled from the reconstructed Java sources. Credit for the original mod, framework, and assets
belongs to Datpat and the Project Remnants contributors.
