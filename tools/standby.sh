#!/usr/bin/env bash
# A second MySQL that holds the same as the first one and can take its place. docs/ARCHITECTURE.md, "A second database".
#   tools/standby.sh begin      copies everything from the main database to the standby and keeps it up to date from then on. The game goes on
#   tools/standby.sh status     says whether the standby is up to date. Ends with 1 if it is not, for a watchdog
#   tools/standby.sh takeover   makes the standby the main database: after a failure, or on purpose while the old one still runs
#   tools/standby.sh backup     writes a whole copy of the standby into a folder of its own on that computer. The game does not notice
# Settings, from .env or the environment:
#   ASTRA_DB_MAIN, ASTRA_DB_STANDBY   address:port of both, as this computer and they themselves reach each other
#   ASTRA_DB_ROOT_PASSWORD            the same for both
#   ASTRA_DB_BACKUPS                  folder for backups as the standby sees it (/var/lib/mysql-files, in docker-compose.yml the volume "backups")
#   ASTRA_DB_COPY_PASSWORD            for the account the standby copies with, 32 letters at most
set -euo pipefail
usage() { sed -n '2,12p' "$0"; exit 2; }
[[ "${1:-}" =~ ^(begin|status|takeover|backup)$ ]] || usage
cd "$(dirname "$0")/.."
setting() { # the environment first, then .env, which is read and not run
  local v=${!1:-}
  [ -n "$v" ] || v=$(sed -n "s/^$1=//p" .env 2>/dev/null | tail -1)
  [ -n "$v" ] || { echo "$1 is not set (.env)" >&2; exit 2; }
  printf '%s' "$v"
}
MAIN=$(setting ASTRA_DB_MAIN); STANDBY=$(setting ASTRA_DB_STANDBY)
ROOT=$(setting ASTRA_DB_ROOT_PASSWORD); COPY=$(setting ASTRA_DB_COPY_PASSWORD)
[[ "$MAIN" =~ ^[A-Za-z0-9.-]+:[0-9]+$ && "$STANDBY" =~ ^[A-Za-z0-9.-]+:[0-9]+$ ]] || { echo "addresses look like 10.0.0.5:3306" >&2; exit 2; }
[[ "$COPY" =~ ^[A-Za-z0-9_-]{12,32}$ ]] || { echo "ASTRA_DB_COPY_PASSWORD: 12 to 32 letters, digits, - and _" >&2; exit 2; }
client() { if command -v mysql >/dev/null; then MYSQL_PWD=$ROOT mysql "$@"; else MYSQL_PWD=$ROOT docker run --rm -i --network host -e MYSQL_PWD mysql:8.4 mysql "$@"; fi; }
sql() { client -h"${1%:*}" -P"${1#*:}" -uroot --protocol=TCP --connect-timeout=5 -N -B <<<"$2"; } # not as an argument: everybody on the computer can read those
answers() { sql "$1" "SELECT 1" >/dev/null 2>&1; }
until_answers() { for _ in $(seq 120); do answers "$1" && return; sleep 1; done; echo "$1 does not answer" >&2; exit 1; }
replica() { client -h"${STANDBY%:*}" -P"${STANDBY#*:}" -uroot --protocol=TCP --connect-timeout=5 -e "SHOW REPLICA STATUS\G" | sed -n "s/^ *$1: //p"; }

begin() {
  answers "$MAIN" || { echo "the main database $MAIN does not answer" >&2; exit 1; }
  answers "$STANDBY" || { echo "the standby $STANDBY does not answer" >&2; exit 1; }
  [ "$(sql "$MAIN" 'SELECT @@server_uuid')" != "$(sql "$STANDBY" 'SELECT @@server_uuid')" ] || { echo "both addresses are the same database" >&2; exit 1; }
  [ "$(sql "$MAIN" 'SELECT @@server_id')" != "$(sql "$STANDBY" 'SELECT @@server_id')" ] || { echo "both have the same ASTRA_DB_ID" >&2; exit 1; }
  [ "$(sql "$MAIN" 'SELECT @@gtid_mode')$(sql "$STANDBY" 'SELECT @@gtid_mode')" = ONON ] || { echo "both need the options in docker-compose.yml (gtid-mode)" >&2; exit 1; }
  [ "$(sql "$MAIN" 'SELECT @@super_read_only')" = 0 ] || { echo "$MAIN only reads: it is not the main database" >&2; exit 1; }
  # what is on the standby will be gone. If somebody could have played on it, that has to be said
  local towns=0
  [ "$(sql "$STANDBY" "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='astra' AND table_name='account'")" = 0 ] || towns=$(sql "$STANDBY" 'SELECT COUNT(*) FROM astra.account')
  if [ "$towns" != 0 ] && [ "$(sql "$STANDBY" 'SELECT @@super_read_only')" = 0 ] && [ "${1:-}" != --replace ]; then
    echo "$STANDBY is no standby yet and holds $towns towns. They would be deleted. If that is right: tools/standby.sh begin --replace" >&2; exit 1
  fi
  sql "$MAIN" "CREATE USER IF NOT EXISTS astra_copy@'%' REQUIRE SSL; ALTER USER astra_copy@'%' IDENTIFIED BY '$COPY'; GRANT REPLICATION SLAVE, BACKUP_ADMIN ON *.* TO astra_copy@'%'"
  echo "copying from $MAIN to $STANDBY ..."
  sql "$STANDBY" "STOP REPLICA; RESET REPLICA ALL; SET GLOBAL super_read_only=OFF; SET GLOBAL read_only=OFF; SET GLOBAL clone_valid_donor_list='$MAIN'"
  # the standby starts itself again at the end. Where nothing starts it, this says so, and everything is copied all the same
  sql "$STANDBY" "CLONE INSTANCE FROM astra_copy@'${MAIN%:*}':${MAIN#*:} IDENTIFIED BY '$COPY' REQUIRE SSL" 2>&1 | grep -v "Restart server failed\|Lost connection\|Server shutdown" || true
  sleep 2; until_answers "$STANDBY"
  local done; done=$(sql "$STANDBY" "SELECT CONCAT(STATE, ' ', ERROR_NO, ' ', ERROR_MESSAGE) FROM performance_schema.clone_status")
  [[ "$done" == "Completed 0 "* ]] || { echo "not copied: $done" >&2; exit 1; }
  sql "$STANDBY" "SET PERSIST super_read_only=ON;
    CHANGE REPLICATION SOURCE TO SOURCE_HOST='${MAIN%:*}', SOURCE_PORT=${MAIN#*:}, SOURCE_USER='astra_copy', SOURCE_PASSWORD='$COPY', SOURCE_SSL=1, SOURCE_AUTO_POSITION=1,
      SOURCE_CONNECT_RETRY=5, SOURCE_RETRY_COUNT=1000000, SOURCE_HEARTBEAT_PERIOD=2;
    SET PERSIST rpl_semi_sync_source_enabled=OFF; SET PERSIST rpl_semi_sync_replica_enabled=ON; START REPLICA" 2>/dev/null
  # from now on nothing counts before the standby has it too. If it is away for a second, the game goes on without it
  sql "$MAIN" "SET PERSIST rpl_semi_sync_source_timeout=1000; SET PERSIST rpl_semi_sync_source_enabled=ON"
  for _ in $(seq 60); do status >/dev/null 2>&1 && break; sleep 1; done
  status
}

status() {
  local io applied behind error waits=""
  answers "$STANDBY" || { echo "the standby $STANDBY does not answer"; return 1; }
  io=$(replica Replica_IO_Running); applied=$(replica Replica_SQL_Running); behind=$(replica Seconds_Behind_Source); error="$(replica Last_IO_Error)$(replica Last_SQL_Error)"
  answers "$MAIN" && waits=$(sql "$MAIN" "SELECT VARIABLE_VALUE FROM performance_schema.global_status WHERE VARIABLE_NAME='Rpl_semi_sync_source_status'")
  echo "main $MAIN: $([ -n "$waits" ] && echo answers || echo "does not answer"); standby $STANDBY: receives ${io:-No}, applies ${applied:-No}, ${behind:-?} seconds behind; nothing counts before both have it: ${waits:-OFF}${error:+; $error}"
  [ "$io$applied$waits" = YesYesON ] && [[ "$behind" =~ ^[0-9]$ ]]
}

takeover() {
  answers "$STANDBY" || { echo "the standby $STANDBY does not answer" >&2; exit 1; }
  [ "$(sql "$STANDBY" 'SELECT @@super_read_only')" = 1 ] && [ -n "$(replica Source_Host)" ] || { echo "$STANDBY is not a standby" >&2; exit 1; }
  if answers "$MAIN"; then
    # on purpose: the old one writes nothing any more, and the standby catches up with the last of it
    sql "$MAIN" "SET PERSIST super_read_only=ON; SET PERSIST rpl_semi_sync_source_enabled=OFF"
    local last; last=$(sql "$MAIN" "SELECT REPLACE(@@gtid_executed, '\n', '')")
    if [ "$(sql "$STANDBY" "SELECT WAIT_FOR_EXECUTED_GTID_SET('$last', ${ASTRA_DB_WAIT:-120})")" != 0 ]; then
      sql "$MAIN" "SET PERSIST super_read_only=OFF; SET PERSIST read_only=OFF; SET PERSIST rpl_semi_sync_source_enabled=ON"
      echo "the standby does not catch up. Nothing has changed: $MAIN is the main database" >&2; exit 1
    fi
  else
    echo "$MAIN does not answer. Make sure that it stays off, or that no server of Astra still asks it."
    local got; sql "$STANDBY" "STOP REPLICA IO_THREAD" 2>/dev/null; got=$(sql "$STANDBY" "SELECT REPLACE(RECEIVED_TRANSACTION_SET, '\n', '') FROM performance_schema.replication_connection_status")
    [ "$(sql "$STANDBY" "SELECT WAIT_FOR_EXECUTED_GTID_SET('$got', ${ASTRA_DB_WAIT:-600})")" = 0 ] || { echo "the standby could not apply everything it has received: tools/standby.sh status" >&2; exit 1; }
  fi
  sql "$STANDBY" "STOP REPLICA; RESET REPLICA ALL; SET PERSIST rpl_semi_sync_replica_enabled=OFF; SET PERSIST super_read_only=OFF; SET PERSIST read_only=OFF" 2>/dev/null
  echo "$STANDBY is the main database now. Two things are left:
1. Start every server of Astra anew with ASTRA_DB_URL=jdbc:mysql://$STANDBY/astra. Players stay signed in.
   With Docker: write it into .env, then docker compose up -d --no-deps server
2. In .env, exchange ASTRA_DB_MAIN and ASTRA_DB_STANDBY. When the old one is well again: tools/standby.sh begin --replace"
}

backup() {
  status || { echo "no backup of a standby that is not up to date" >&2; exit 1; }
  [ "$(sql "$STANDBY" 'SELECT @@super_read_only')" = 1 ] || { echo "$STANDBY is not a standby" >&2; exit 1; }
  local folder; folder=${ASTRA_DB_BACKUPS:-/var/lib/mysql-files}/astra-$(date -u +%Y%m%d-%H%M%S)
  [[ "$folder" =~ ^/[A-Za-z0-9/._-]+$ ]] || { echo "ASTRA_DB_BACKUPS: a path without blanks" >&2; exit 2; }
  sql "$STANDBY" "CLONE LOCAL DATA DIRECTORY='$folder'"
  echo "written: $folder, on the computer of $STANDBY. Take it to another place, and delete old ones by hand"
}

case "${1:-}" in
  begin) shift; begin "$@" ;;
  status) status ;;
  takeover) takeover ;;
  backup) backup ;;
esac
