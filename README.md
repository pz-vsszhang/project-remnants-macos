# Project Remnants MacOS

A private macOS adaptation of Project Remnants for **Project Zomboid on Apple Silicon**.
Create companions, give orders, and assign residents to a safehouse in single-player.
This edition includes the patched Java agent, Simplified Chinese menus, and a fix
that restores the faction window when it becomes detached from the game UI.

| Component | Tested configuration |
| --- | --- |
| Mod ID | `ProjectRemnantsMacOS` |
| Game | Project Zomboid Build 42.22.2, single-player |
| Mac | Apple M1 with 8 GB of unified memory |
| Runtime | Game-bundled ARM64 Java 25 |

Other M-series Macs have not been benchmarked. Multiplayer and dedicated servers
are outside the tested scope.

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
    mkdir "$dest" && rsync -a --exclude='.git' --exclude='README.md' ./ "$dest/"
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
baseline was **v0.3.0**. This repository bundles **NPCFW.jar v0.3.1** from
the separate patch archive. Credit for the original mod, framework, and assets
belongs to Datpat and the Project Remnants contributors.
