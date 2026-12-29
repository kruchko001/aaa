#!/usr/bin/env bash
# Looks after the running game and tells somebody when something breaks. docs/ARCHITECTURE.md, "A second database".
#   tools/watch.sh          looks every 30 seconds until it is stopped. Run it on a computer that is neither the server nor a database
#   tools/watch.sh once     looks once and says everything. Ends with 1 if something is wrong
# Settings, from .env or the environment:
#   ASTRA_WATCH_SERVERS   the servers, with blanks between them: http://10.0.0.10:8090 http://10.0.0.11:8090
#   ASTRA_DB_STANDBY      if it is set, tools/standby.sh status is asked as well, with the settings it needs
#   ASTRA_WATCH_DISKS     folders on this computer whose disk must not run full, with blanks between them
#   ASTRA_WATCH_FULL      so many percent are too much (85)
#   ASTRA_ALERT           a command that gets the news as text on its input, for example: mail -s Astra you@example.org
# News come when something is wrong twice in a row, when it is well again, and every hour as long as it stays wrong.
set -uo pipefail
[[ "${1:-}" =~ ^(once)?$ ]] || { sed -n '2,12p' "$0"; exit 2; }
cd "$(dirname "$0")/.."
setting() { # the environment first, then .env, which is read and not run
  local v=${!1:-}
  [ -n "$v" ] || v=$(sed -n "s/^$1=//p" .env 2>/dev/null | tail -1)
  printf '%s' "${v:-${2:-}}"
}
read -ra SERVERS <<<"$(setting ASTRA_WATCH_SERVERS)"; read -ra DISKS <<<"$(setting ASTRA_WATCH_DISKS)"
STANDBY=$(setting ASTRA_DB_STANDBY); FULL=$(setting ASTRA_WATCH_FULL 85); ALERT=$(setting ASTRA_ALERT); EVERY=${ASTRA_WATCH_EVERY:-30}; AGAIN=${ASTRA_WATCH_AGAIN:-3600}
[ $((${#SERVERS[@]} + ${#DISKS[@]})) -gt 0 ] || [ -n "$STANDBY" ] || { echo "nothing to watch: ASTRA_WATCH_SERVERS is not set (.env)" >&2; exit 2; }

# one line for each thing: ok or BAD, a tab, its name, a tab, what was found
look() {
  local s d used said
  for s in "${SERVERS[@]}"; do
    # the server says 503 when it does not reach its database
    said=$(curl -s -m 8 -o /dev/null -w '%{http_code}' "$s/actuator/health") || true
    case "$said" in
      200) printf 'ok\tserver %s\tanswers\n' "$s" ;;
      000) printf 'BAD\tserver %s\tdoes not answer\n' "$s" ;;
      503) printf 'BAD\tserver %s\tdoes not reach its database, or is being stopped\n' "$s" ;;
      *) printf 'BAD\tserver %s\tanswers %s\n' "$s" "$said" ;;
    esac
  done
  if [ -n "$STANDBY" ]; then
    if said=$(timeout 60 tools/standby.sh status 2>&1); then printf 'ok\tstandby\t%s\n' "${said//$'\n'/ }"; else printf 'BAD\tstandby\t%s\n' "${said//$'\n'/ }"; fi
  fi
  for d in "${DISKS[@]}"; do
    used=$(df -P "$d" 2>/dev/null | awk 'NR == 2 {print int($5)}')
    if [ -z "$used" ]; then printf 'BAD\tdisk %s\tis not there\n' "$d"
    elif [ "$used" -ge "$FULL" ]; then printf 'BAD\tdisk %s\t%s %% full\n' "$d" "$used"
    else printf 'ok\tdisk %s\t%s %% full\n' "$d" "$used"; fi
  done
}

if [ "${1:-}" = once ]; then
  all=$(look); printf '%s\n' "$all"
  ! grep -q '^BAD' <<<"$all"; exit
fi

tell() {
  local text; text="$(date -u '+%Y-%m-%d %H:%M:%S') UTC  $1"
  echo "$text"
  [ -z "$ALERT" ] || timeout 60 bash -c "$ALERT" <<<"$text" || echo "the news could not be sent: ASTRA_ALERT ended with $?" >&2
}
declare -A times told
tell "Astra is being watched: ${SERVERS[*]} ${STANDBY:+standby $STANDBY} ${DISKS[*]}"
while :; do
  while IFS=$'\t' read -r how what found; do
    if [ "$how" = BAD ]; then
      times[$what]=$((${times[$what]:-0} + 1))
      if [ "${times[$what]}" -ge 2 ] && [ $((SECONDS - ${told[$what]:--999999})) -ge "$AGAIN" ]; then
        told[$what]=$SECONDS; tell "WRONG  $what: $found"
      fi
    else
      [ -z "${told[$what]:-}" ] || tell "well again  $what: $found"
      unset "times[$what]" "told[$what]"
    fi
  done < <(look)
  sleep "$EVERY"
done
