# Opens the QR scanner on a virtual phone and reports any crash where it can be read.
set -x
adb install -r app/build/outputs/apk/standard/debug/app-standard-debug.apk || { echo "::error::install failed"; exit 1; }
adb root; sleep 3
try() {
  adb logcat -c
  adb shell am start -W -n app.breezy.test/com.journeyapps.barcodescanner.CaptureActivity
  sleep 12
  if adb logcat -d | grep -q "FATAL EXCEPTION"; then
    trace=$(adb logcat -d -s AndroidRuntime:E | sed 's/.*AndroidRuntime: //' | grep -E "Exception|Error|Caused by|zxing|journeyapps|breezy" | head -12 | tr '\n' '|')
    echo "::error::$1: $trace"
    exit 1
  fi
  echo "::notice::$1: scanner opened without crashing"
}
try "first open"
adb shell pm grant app.breezy.test android.permission.CAMERA
adb shell am force-stop app.breezy.test
try "with camera allowed"
