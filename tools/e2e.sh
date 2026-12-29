#!/usr/bin/env bash
# Starts a throwaway MySQL and the built server, plays the first minutes, cleans up.
set -euo pipefail
cd "$(dirname "$0")/.."
jar=${ASTRA_JAR:-server/app/target/astra-server.jar}
[ -f "$jar" ] || { echo "build first: (cd server && mvn package)"; exit 1; }
port=${ASTRA_PORT:-18090}
work=$(mktemp -d)
db=$(docker run -d --rm -e MYSQL_ROOT_PASSWORD=e2e -e MYSQL_DATABASE=astra -e MYSQL_USER=astra -e MYSQL_PASSWORD=e2e \
     -p 127.0.0.1::3306 --tmpfs /var/lib/mysql mysql:8.4)
server=
cleanup() { [ -n "$server" ] && kill "$server" 2>/dev/null; docker stop -t 1 "$db" >/dev/null; rm -rf "$work"; }
trap cleanup EXIT
dbport=$(docker port "$db" 3306/tcp | sed 's/.*://')
for _ in $(seq 240); do
  docker exec "$db" mysql -h127.0.0.1 -uastra -pe2e -e 'SELECT 1' astra >/dev/null 2>&1 && break; sleep 0.5
done
ASTRA_DB_URL="jdbc:mysql://127.0.0.1:$dbport/astra" ASTRA_DB_USER=astra ASTRA_DB_PASSWORD=e2e \
  ASTRA_PORT=$port ASTRA_PACE_CHECK=false java -jar "$jar" >"$work/server.log" 2>&1 &
server=$!
up=
for _ in $(seq 240); do curl -sf "http://127.0.0.1:$port/actuator/health" >/dev/null && up=1 && break; sleep 0.5; done # beside all other tests it takes its time
[ -n "$up" ] || { tail -30 "$work/server.log"; echo "the server did not start"; exit 1; }
dotnet run "$@" --project tools/dotnet/Astra.E2E -- "http://127.0.0.1:$port" >"$work/play.log" 2>&1 \
  || { grep -vE ' INFO ' "$work/server.log" | tail -30; cat "$work/play.log"; exit 1; }
cat "$work/play.log"
if grep -E ' (ERROR|WARN) .*com\.astra|differs|device reached' "$work/server.log"; then echo "server log is not clean"; exit 1; fi
