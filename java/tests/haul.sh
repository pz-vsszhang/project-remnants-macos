#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
root=$PWD
game="${PZ_JAVA_DIR:-$HOME/Library/Application Support/Steam/steamapps/common/ProjectZomboid/Project Zomboid.app/Contents/Java}"
java="${JAVA:-$game/../PlugIns/jre-aarch64/Contents/Home/bin/java}"
ecj="${ECJ_JAR:-$root/java/.tools/ecj.jar}"
pz="$game/projectzomboid.jar"
agent="$root/java/build/NPCFW.jar"
test -f "$agent" && test -f "$pz" || exit 1
echo "29f6d3918ee02db4400c103bc25dd90a22491c3a395867d9393070cb96a7dd29  $ecj" | shasum -a 256 -c -
python3 - <<'PY'
import json, pathlib
base = pathlib.Path('42/media/lua/shared/Translate')
def labels(language):
    data = json.loads((base/language/'IG_UI.json').read_text())
    return {k for k,v in data.items() if k.startswith('IGUI_Haul_') and v.strip()}
assert labels('EN') == labels('CN') and 'IGUI_Haul_title' in labels('EN')
PY
work=$(mktemp -d /private/tmp/npcfw-haul.XXXXXX)
trap 'rm -rf "$work"' EXIT
cd "$work"
"$java" -jar "$ecj" -proc:none -21 -classpath "$agent:$pz" -d . "$root/java/tests/PartyHaulRegression.java"
client="$root/42/media/lua/client"
"$java" -ea:npcfw.core.PartyHaulRegression -Duser.home="$work" -cp ".:$agent:$pz" npcfw.core.PartyHaulRegression \
    "$client/NPCFW_ContextMenu.lua" "$client/NPCFW_SafehouseSelection.lua" "$client/NPCFW_Haul.lua"
