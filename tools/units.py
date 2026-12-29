#!/usr/bin/env python3
"""Writes the configuration of the entrance (nginx) for many units from the list of their servers.

    python3 tools/units.py units.txt > entrance.conf

In the list every line is a unit: its number and the addresses of its servers, the same file that the servers read (ASTRA_UNITS):

    0 http://10.0.0.10:8090 http://10.0.0.11:8090
    1 http://10.0.1.10:8090

Any number of entrances can run side by side with the same configuration. After a change: write it anew and "nginx -s reload"; nobody is cut off by it.
"""
import re
import sys

HEAD = """# Written by tools/units.py. Do not change it by hand. In public the entrance also has to end TLS (docs/SECURITY_HANDOVER.md).
worker_processes auto;
worker_rlimit_nofile 200000;
events { worker_connections 60000; }
http {
    access_log off;
    server_tokens off;
    client_max_body_size 1m;

    # The token says in which unit a town lives: "7.x...". The first unit has none in front. Whoever has no token yet may knock anywhere: that server passes them on.
    map $http_authorization $unit {
        default                       unit0;
        ""                            all;
        "~^Bearer (?<number>[0-9]+)\\\\." unit$number;
    }
"""
UPSTREAM = """
    upstream %s {
        %s
%s
        keepalive %d;
        keepalive_requests 100000;
    }
"""
TAIL = """
    server {
        listen 8090 backlog=8192 reuseport;
        # An app that has no line asks every 10 to 90 seconds and keeps its connection in between.
        keepalive_timeout 110s;
        keepalive_requests 10000;
        location /actuator/ { return 404; }
        location /inside/ { return 404; }    # only between servers
        # The line that stays open (docs/ARCHITECTURE.md, "The line"). The app says something every 90 seconds at least.
        location = /v1/line {
            proxy_pass http://$unit;
            proxy_http_version 1.1;
            proxy_set_header Upgrade $http_upgrade;
            proxy_set_header Connection "upgrade";
            proxy_set_header Host $host;
            proxy_set_header Hops "";
            proxy_set_header Inside-Key "";
            proxy_connect_timeout 1s;
            proxy_read_timeout 220s;
            proxy_send_timeout 30s;
            proxy_buffer_size 4k;
        }
        location / {
            proxy_pass http://$unit;
            proxy_http_version 1.1;
            proxy_set_header Connection "";
            proxy_set_header Host $host;
            # Only servers tell each other this.
            proxy_set_header Hops "";
            proxy_set_header Inside-Key "";
            proxy_connect_timeout 1s;
            proxy_next_upstream error timeout;   # only if nothing has been sent yet: the app itself repeats the rest, and a repeat changes nothing
        }
    }
}
"""


def read(lines):
    units = {}
    for line in lines:
        parts = line.split("#")[0].split()
        if not parts:
            continue
        number, servers = int(parts[0]), parts[1:]
        if number in units or not 0 <= number < 1000 or not servers:
            sys.exit("something is wrong in this line: " + line.strip())
        units[number] = []
        for s in servers:
            address = re.fullmatch(r"http://([A-Za-z0-9.\-]+:\d+)", s)
            if not address:
                sys.exit("not an address like http://10.0.0.10:8090: " + s)
            units[number].append(address.group(1))
    if 0 not in units:
        sys.exit("unit 0 is missing: it always exists")
    return units


def conf(units):
    def servers(all):
        return "\n".join("        server %s;" % a for a in all)
    out = [HEAD.replace("\\\\", "\\")]
    out.append(UPSTREAM % ("all", "least_conn;", servers(a for u in units.values() for a in u), 64))
    for number, own in sorted(units.items()):
        # whoever plays stays with one server of the unit: that one remembers their town and sends only what has changed
        out.append(UPSTREAM % ("unit%d" % number, "hash $http_authorization consistent;", servers(own), max(16, 2000 // len(units))))
    return "".join(out) + TAIL


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    with open(sys.argv[1], encoding="utf-8") as f:
        print(conf(read(f)), end="")
