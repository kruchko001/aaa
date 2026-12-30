#!/usr/bin/env bash
# Compiles the Unity-side code against Unity's own assemblies, without starting (or licensing) the editor.
# UNITY_REF must hold: UnityEngine/*.dll (from Editor/Data/Managed/UnityEngine), and com.unity.ugui (the package source).
set -euo pipefail
cd "$(dirname "$0")/dotnet/Astra.Unity.Check"
ref=${UNITY_REF:-$HOME/.cache/astra-unity-ref}
export MSBUILDDISABLENODEREUSE=1 # otherwise build servers stay behind for a quarter of an hour, with whatever this was started with
[ -d "$ref/UnityEngine" ] && [ -d "$ref/com.unity.ugui" ] || { echo "skipped: no Unity assemblies in $ref"; exit 0; }
dotnet build Editor/Astra.Editor.csproj -p:UnityRef="$ref" -v q -nologo
# once more with what only development builds have: the tour and the phone trial
dotnet build Editor/Astra.Editor.csproj -p:UnityRef="$ref" -p:DefineConstants="UNITY_6000_3_OR_NEWER%3BENABLE_LEGACY_INPUT_MANAGER%3BDEVELOPMENT_BUILD" -v q -nologo
