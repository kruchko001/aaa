#!/usr/bin/env bash
# Every check there is, side by side. Needs JDK 21, Maven, .NET SDK 8, Python 3 and Docker. With 18 GB of free memory twelve run at once:
# each part of the server's tests has a process and a database of its own.
set -uo pipefail
cd "$(dirname "$0")/.."
export PYTHONDONTWRITEBYTECODE=1
logs=$(mktemp -d)
trap 'rm -rf "$logs"' EXIT
declare -A jobs
# As many at once as there is memory for, about 1.5 GB each, and 12 at most. ASTRA_AT_ONCE sets another number.
free=$(awk '/^MemAvailable/ {print int($2 / 1572864)}' /proc/meminfo 2>/dev/null); free=${free:-8}
at_once=${ASTRA_AT_ONCE:-$((free < 1 ? 1 : free > 12 ? 12 : free))}
start() {
  local name=$1; shift
  while (( $(jobs -rp | wc -l) >= at_once )); do sleep 0.5; done
  "$@" >"$logs/$name" 2>&1 & jobs[$name]=$!
}
failed=0
finish() {
  if wait "${jobs[$1]}"; then echo "ok      $1"; else echo "FAILED  $1"; tail -60 "$logs/$1"; failed=1; fi
}
# The server is built and tested in a copy: an editor with Java support writes its own classes into server/*/target, errors included.
mkdir "$logs/astra" && tar -cf - --exclude=target server golden | tar -xf - -C "$logs/astra"
# everything is built by then. Maven's own look for changes reads a list that the others write at the same time, and then builds again under their feet
# each with a folder for its temporary files: two that start in the same millisecond would give them the same name
server() { (cd "$logs/astra/server" && mvn -q -B -pl "$1" -am test -Dtest="$2" -DtempDir="surefire-$BASHPID" -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.compiler.useIncrementalCompilation=false); }

# building first, so that nothing below writes what another check reads
start build bash -c 'set -e; (cd '"$logs"'/astra/server && mvn -q -B -DskipTests package)
  for p in Astra.Core.Tests Astra.E2E; do dotnet build tools/dotnet/$p -nologo -v q; done; tools/check-unity.sh'
finish build
[ $failed = 0 ] || exit 1

start content python3 content/build_content.py --check
start units   bash -c 'python3 tools/units.py server/units/units.txt | diff - server/units/entrance.conf'
start twins   python3 tools/twin.py --check
start languages python3 content/languages.py
start line    tools/check-line.sh
start client  dotnet test tools/dotnet/Astra.Core.Tests --no-build -nologo -v q
start e2e     env ASTRA_JAR="$logs/astra/server/app/target/astra-server.jar" tools/e2e.sh --no-build
start rules   server core '!BattleTest'
start battles server core 'BattleTest,!BattleTest#noNation*'
start balance server core 'BattleTest#noNation*'
parts=()
for file in server/app/src/test/java/com/astra/server/*Test.java; do
  part=$(basename "$file" .java)
  parts+=("$part")
  start "$part" server app "$part"
done
for name in content units twins languages line client rules battles balance "${parts[@]}" e2e; do finish "$name"; done
exit $failed
