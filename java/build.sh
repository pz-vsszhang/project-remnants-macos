#!/bin/sh
set -eu
cd "$(dirname "$0")"
root=$PWD
case "$#:${1:-}" in
    0:|1:--compare|1:--release) ;;
    *) echo "Usage: $0 [--compare|--release]" >&2; exit 2 ;;
esac
reference="$root/../baseline/NPCFW.jar"
base="${BASE_JAR:-$reference}"
if [ "${1:-}" = --release ] && [ "$base" != "$reference" ]; then
    echo "Unset BASE_JAR to release against the frozen reference" >&2
    exit 2
fi
echo "c8cd5c140b586af0d9e4066de856535f7eae446458885bee245ed65bdb5c3567  $reference" | shasum -a 256 -c -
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
compile -21 -classpath "$candidate:$pz" -d "$work/check" tools/*.java
"$java" -cp "$work/check" Scan "$candidate" "$pz"
"$java" -cp "$work/check:$candidate:$pz" VerifyHook "$pz"
"$java" -Xverify:all -cp "$work/check:$candidate:$pz" Check "$base" "$candidate"
if [ "$#" -gt 0 ]; then
    (cd "$work" && "$java" -cp "$work/check:$pz" Compare "$base" "$candidate" "$pz")
fi
# Publish only after all checks pass. Stage the copy before replacing the root JAR.
if [ "${1:-}" = --release ]; then
    cp "$candidate" "$work/release.jar"
    mv "$work/release.jar" ../NPCFW.jar
fi
mv "$candidate" build/NPCFW.jar
shasum -a 256 build/NPCFW.jar
if [ "${1:-}" = --release ]; then
    cmp build/NPCFW.jar ../NPCFW.jar
    shasum -a 256 ../NPCFW.jar
fi
