#!/bin/sh
set -eu
root=$(cd "$(dirname "$0")/.." && pwd)
game="${PZ_JAVA_DIR:-$HOME/Library/Application Support/Steam/steamapps/common/ProjectZomboid/Project Zomboid.app/Contents/Java}"
java="${JAVA:-$game/../PlugIns/jre-aarch64/Contents/Home/bin/java}"
pz="$game/projectzomboid.jar"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
if [ -n "${BASE_JAR:-}" ]; then
    cp "$BASE_JAR" "$work/base.jar"
else
    git -C "$root" show v0.3.1:NPCFW.jar > "$work/base.jar"
fi
set -- -proc:none -classpath "$work/base.jar:$pz" -d "$work" "$root"/patches/*.java
if [ -n "${ECJ_JAR:-}" ]; then
    "$java" -jar "$ECJ_JAR" -21 "$@"
else
    javac --release 25 "$@"
fi
"$java" -cp "$work:$work/base.jar" Patch "$work/base.jar" "$work/new.jar"
"$java" -cp "$work" Scan "$work/new.jar" "$pz"
"$java" -cp "$work:$work/new.jar:$pz" VerifyHook "$pz"
cp "$work/new.jar" "${OUTPUT:-$root/NPCFW.jar}"
