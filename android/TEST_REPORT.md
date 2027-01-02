# Test report

All commands below were executed on 2027-01-02 in the Android Studio environment.

## Results

- gradlew.bat test — PASS; 6 JVM tests completed.
- gradlew.bat lintDebug — PASS; report generated at app/build/reports/lint-results-debug.html. Lint completed with warnings but no errors.
- gradlew.bat connectedAndroidTest — PASS; instrumentation task completed successfully on emulator-5554.
- gradlew.bat assembleDebug — PASS; installable debug APK generated.
- gradlew.bat assembleRelease — PASS; unsigned release APK generated.

## Artifacts

- Debug APK: app/build/outputs/apk/debug/app-debug.apk
- Release artifact: app/build/outputs/apk/release/app-release-unsigned.apk
- Instrumentation APK: app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

## Coverage and boundaries

Existing unit tests cover transfer frame encoding/decoding and receiver checkpoint persistence. Instrumentation covers the Android test harness. The deployed app was launched on emulator-5554.

Android-to-Android, Android-to-browser, TURN relay, large-file, network-switch and process-restart interoperability require two reachable peers and the externally deployed signaling/TURN service; they were not claimed as locally verified.
