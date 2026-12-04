#!/usr/bin/env bash
set -euo pipefail
serial="${1:-emulator-5556}"
mode="${2:-force-stop}"
if [[ "$mode" != force-stop && "$mode" != normal ]]; then
  echo "Usage: $0 [emulator-serial] [force-stop|normal]" >&2
  exit 2
fi
run_phase() {
  output=$(adb -s "$serial" shell am instrument -w -e class com.rodic.site.SyncScenarioTest -e phase "$1" com.rodic.site.test/androidx.test.runner.AndroidJUnitRunner)
  printf '%s\n' "$output"
  [[ "$output" == *"OK (1 test)"* ]]
}
run_phase prepare
adb -s "$serial" shell cmd connectivity airplane-mode enable
adb -s "$serial" shell svc wifi disable
adb -s "$serial" shell svc data disable
run_phase stage
inspection=$(printf '%s\n' "$output" | sed -n 's/.*INSPECTION_ID=\([a-f0-9-]*\).*/\1/p')
if [[ "$mode" == force-stop ]]; then
  adb -s "$serial" shell am force-stop com.rodic.site
else
  adb -s "$serial" shell am kill com.rodic.site
fi
adb -s "$serial" reboot
adb -s "$serial" wait-for-device
for n in $(seq 1 60); do
  if [[ $(adb -s "$serial" shell getprop sys.boot_completed | tr -d '\r') == 1 ]]; then break; fi
  sleep 1
done
adb -s "$serial" shell wm dismiss-keyguard
adb -s "$serial" shell cmd connectivity airplane-mode disable
adb -s "$serial" shell svc wifi enable
adb -s "$serial" shell svc data enable
if [[ "$mode" == normal ]]; then
  # Query the server without starting any Android activity or instrumentation.
  python3 "$(dirname "$0")/verify-background-sync.py" "$inspection"
else
  # Instrumentation reopens the force-stopped package, as required by Android.
  run_phase verify
fi
