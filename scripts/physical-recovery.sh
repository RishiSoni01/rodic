#!/usr/bin/env bash
# Server-outage recovery on a physical phone, preserving wireless ADB connectivity.
set -euo pipefail
serial="${1:?Usage: physical-recovery.sh PHONE_SERIAL API_ORIGIN [normal|force-stop|reboot]}"
origin="${2:?Provide the API origin reachable from the phone}"
mode="${3:-force-stop}"
[[ "$mode" == normal || "$mode" == force-stop || "$mode" == reboot ]] || exit 2
run_phase() {
  output=$(adb -s "$serial" shell am instrument -w \
    -e class com.rodic.site.SyncScenarioTest -e phase "$1" \
    -e apiOrigin "$origin" -e deviceLabel 'Physical-camera-recovery' -e cameraPhotos true \
    com.rodic.site.test/androidx.test.runner.AndroidJUnitRunner)
  printf '%s\n' "$output"
  [[ "$output" == *"OK (1 test)"* ]]
}
run_phase prepare
paused=false
cleanup() { if [[ "$paused" == true ]]; then docker compose unpause backend; fi; }
trap cleanup EXIT
docker compose pause backend
paused=true
run_phase stage
inspection=$(printf '%s\n' "$output" | sed -n 's/.*INSPECTION_ID=\([a-f0-9-]*\).*/\1/p')
if [[ "$mode" == force-stop ]]; then
  adb -s "$serial" shell am force-stop com.rodic.site
elif [[ "$mode" == reboot ]]; then
  adb -s "$serial" reboot
else
  adb -s "$serial" shell am kill com.rodic.site
fi
docker compose unpause backend
paused=false
if [[ "$mode" == force-stop ]]; then run_phase verify; fi
python3 "$(dirname "$0")/verify-background-sync.py" "$inspection"
