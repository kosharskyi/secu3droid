## Release tags must pass the reusable Android CI workflow

The release workflow calls `android-ci.yml` before it restores signing material or builds a release APK. Its gate is the reusable workflow's debug build, unit tests, and lint; keep that workflow free of release secrets because debug checks use the tracked `app/src/debug/google-services.json`, and the debug manifest removes `FirebaseInitProvider`.

## Release publishing works with tags on maintenance branches

`gh release create --fail-on-no-commits` compares the latest published tag with the default branch and requires an `ahead` result. A maintenance branch can produce a valid patch tag while the default branch reports `diverged` from the previous release. The workflow verifies the remote tag and its Android version before publishing.

## Release notes must be present in the tagged commit

GitHub Actions uses the workflow and Markdown from the tagged revision, including on maintenance branches. A later change on master cannot update a tagged release. Keep firmware compatibility in the first line only. GitHub receives it as the title and the app reads the remaining Markdown as the release body.

## Compose requires the SDK platform's minor API level

Compose UI 1.13 declares a minimum compile SDK of 37.1 in its AAR metadata. Install `platforms;android-37.1` in both workflows and select minor API level 1 through the Gradle DSL. This requirement only applies to the compile SDK.

## Android SDK setup must explicitly request platform-tools

Keep `packages: 'platform-tools'` explicit on each `android-actions/setup-android` invocation so the SDK package request does not depend on the action's default list. The action also provisions the command-line tools used by the separate compile SDK and build-tools installation step.

## Node-based actions require a sufficiently recent runner independently of the JDK

The checkout, Java, Gradle, and Android SDK actions use Node 24 even though Gradle is launched with JDK 17. Node 24 requires a self-hosted Actions runner at version 2.327.1 or newer; changing the workflow JDK does not affect action runtime compatibility.

## Gradle selects its daemon JVM independently of the workflow launcher JDK

The workflow's JDK 17 launches the wrapper, but `gradle/gradle-daemon-jvm.properties` selects JetBrains JDK 21 for the daemon. A fresh runner may download that toolchain; changing `setup-java` alone does not override the checked-in daemon criteria.

## Local instrumented tests require Bluetooth and relaxed hidden API checks

The instrumented suite includes discovery lifecycle coverage that assumes Bluetooth is enabled, plus a diagnostics integration test that reflects into `BluetoothSocket` internals. When running it locally, enable Bluetooth and set `hidden_api_policy`; preserve animations because the Compose motion test asserts intermediate states. Instrumented tests remain available for local runs but are not part of automated CI.
