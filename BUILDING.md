# Building the Android app

The GitHub Actions workflow builds the debug APK on every push to `main` and can also be started manually from the Actions tab.

The workflow installs Android SDK platform 35, build-tools 35.0.0, JDK 17, and Gradle 8.9, then runs `gradle assembleDebug`.

The APK is uploaded as the `FastPairBatteryWidget-debug-apk` workflow artifact.
