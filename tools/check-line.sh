#!/usr/bin/env bash
# The line of the app (SocketLine.cs) in Unity's own runtime, in a container without a network. The other tests run in .NET, whose WebSocket behaves differently:
# Unity's never came back from connecting without a network. Needs the image of the editor, no licence.
set -euo pipefail
cd "$(dirname "$0")/.."
image=${UNITY_IMAGE:-unityci/editor:ubuntu-6000.3.31f1-android-4.0.0}
docker image inspect "$image" >/dev/null 2>&1 || { echo "skipped: no image $image"; exit 0; }
net=${ASTRA_NET_CODE:-$PWD/client/Assets/Astra/Core/Net}
docker run --rm --network none -v "$net:/net:ro" -v "$PWD/tools/line:/line:ro" --entrypoint bash "$image" -c '
  m=/opt/unity/Editor/Data/MonoBleedingEdge
  $m/bin/mono $m/lib/mono/4.5/csc.exe -nologo -nowarn:CS1701,CS8632 -langversion:9 -out:/tmp/line.exe /line/*.cs /net/SocketLine.cs /net/Wire.cs /net/Ports.cs && timeout 60 $m/bin/mono /tmp/line.exe'
