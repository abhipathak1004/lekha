#!/bin/sh
# Development only: time the speech model on the phone's newest recording.
# Unlock the phone first; the screen must stay on. This stops the app first.
# Needs the debug build, the model (tools/push_model.sh) and USB debugging.
#
#   tools/benchmark.sh <name> <threads> [provider] [chunks]
set -eu

name=${1:?usage: tools/benchmark.sh <name> <threads> [provider] [chunks]}
threads=${2:?missing thread count}
provider=${3:-cpu}
chunks=${4:-2}
adb=${ADB:-adb}
package=in.lekha.android
result=files/bench/$name.json

"$adb" shell am force-stop "$package" # an earlier run may still be busy
"$adb" shell run-as "$package" rm -f "$result"
"$adb" shell am start-foreground-service -n "$package/app.lekha.BenchmarkService" \
  --es name "$name" --ei threads "$threads" --es provider "$provider" --ei chunks "$chunks" >/dev/null

# Wait for the result, for at most ten minutes.
tries=0
until "$adb" shell run-as "$package" test -s "$result"; do
  tries=$((tries + 1))
  if [ "$tries" -gt 120 ]; then echo "$name: no result" >&2; exit 1; fi
  if ! "$adb" shell pidof "$package" >/dev/null; then echo "$name: the app stopped" >&2; exit 1; fi
  # A key event that does nothing, to stop the screen timing out: with the
  # screen off Android slows the app so much that the timing is meaningless.
  "$adb" shell input keyevent 0
  sleep 5
done
printf '%s ' "$name"
"$adb" shell run-as "$package" cat "$result"
echo
