#!/bin/sh
set -eu
cd "$(dirname "$0")"
root=$PWD
game="${PZ_JAVA_DIR:-$HOME/Library/Application Support/Steam/steamapps/common/ProjectZomboid/Project Zomboid.app/Contents/Java}"
java="${JAVA:-$game/../PlugIns/jre-aarch64/Contents/Home/bin/java}"
pz="$game/projectzomboid.jar"
ecj="${ECJ_JAR:-$root/.tools/ecj.jar}"
test -f "$pz" && test -x "$java" || { echo 'Check PZ_JAVA_DIR and JAVA' >&2; exit 1; }
test -f "$ecj" || { echo 'Missing ECJ 3.42.0. See java/README.md.' >&2; exit 1; }
echo "29f6d3918ee02db4400c103bc25dd90a22491c3a395867d9393070cb96a7dd29  $ecj" | shasum -a 256 -c -
mkdir -p build
work=$(mktemp -d "$root/build/work.XXXXXX")
trap 'rm -rf "$work"' EXIT
candidate="$work/NPCFW.jar"
compile() {
    "$java" -Xmx1200m -jar "$ecj" -proc:none -warn:none -encoding UTF-8 "$@"
}
# Compile all framework and ASM sources from scratch, with only the game as a dependency.
compile -11 -classpath "$pz" -d "$work/classes" src
python3 tools/package.py "$work/classes" "$candidate"
compile -21 -classpath "$candidate:$pz" -d "$work/check" tools/*.java ../patches/Scan.java ../patches/VerifyHook.java
"$java" -cp "$work/check" Scan "$candidate" "$pz"
"$java" -cp "$work/check:$candidate:$pz" VerifyHook "$pz"
base="${BASE_JAR:-$root/../NPCFW.jar}"
"$java" -Xverify:all -cp "$work/check:$candidate:$pz" Check "$base" "$candidate"
if [ "${1:-}" = "--compare" ]; then
    (cd "$work" && "$java" -cp "$work/check:$pz" Compare "$base" "$candidate" "$pz")
fi
mv "$candidate" build/NPCFW.jar
shasum -a 256 build/NPCFW.jar
