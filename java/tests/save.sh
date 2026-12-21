#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
root=$PWD
game="${PZ_JAVA_DIR:-$HOME/Library/Application Support/Steam/steamapps/common/ProjectZomboid/Project Zomboid.app/Contents/Java}"
java="${JAVA:-$game/../PlugIns/jre-aarch64/Contents/Home/bin/java}"
ecj="${ECJ_JAR:-$root/java/.tools/ecj.jar}"
pz="$game/projectzomboid.jar"
base="$root/baseline/NPCFW.jar"
agent="$root/java/build/NPCFW.jar"
test -f "$agent" && test -f "$pz" || exit 1
echo "29f6d3918ee02db4400c103bc25dd90a22491c3a395867d9393070cb96a7dd29  $ecj" | shasum -a 256 -c -
echo "c8cd5c140b586af0d9e4066de856535f7eae446458885bee245ed65bdb5c3567  $base" | shasum -a 256 -c -
work=$(mktemp -d /private/tmp/npcfw-save.XXXXXX)
trap 'rm -rf "$work"' EXIT
cd "$work"
for test in LegacyFixture SaveRegression npcfw.safehouse.CorpseCleanupRegression; do
    jar=$agent
    if [ "$test" = LegacyFixture ]; then jar=$base; fi
    "$java" -jar "$ecj" -proc:none -21 -classpath "$jar:$pz" -d . "$root/java/tests/${test##*.}.java"
    "$java" -ea:npcfw.safehouse.CorpseCleanupRegression -Duser.home="$work" -cp ".:$jar:$pz" "$test"
done
